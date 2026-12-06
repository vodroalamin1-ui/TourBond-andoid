package com.example.data.sync

import com.example.data.local.TransactionRunner
import com.example.data.local.dao.PendingSyncDao
import com.example.data.local.dao.TourBondDao
import com.example.data.local.entity.PendingSyncOperationEntity
import com.example.data.remote.RemoteExecutionResult
import com.example.data.remote.TourRemoteDataSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TourSyncCoordinator(
    private val sessionUid: String,
    private val tourBondDao: TourBondDao,
    private val pendingSyncDao: PendingSyncDao,
    private val transactionRunner: TransactionRunner,
    private val remoteDataSource: TourRemoteDataSource,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val flushMutex = Mutex()

    suspend fun recoverInterruptedQueue() {
        pendingSyncDao.recoverInterruptedOrAuthBlockedOperations(sessionUid)
    }

    suspend fun flushPendingOperations(): SyncBatchOutcome = flushMutex.withLock {
        val currentUid = remoteDataSource.currentAuthenticatedUid()
        if (currentUid == null || currentUid != sessionUid) {
            val runnable = pendingSyncDao.getRunnableOperations(sessionUid, clock())
            runnable.forEach { op ->
                pendingSyncDao.updateOperationState(
                    operationId = op.operationId,
                    status = SyncOpStatus.FAILED_AUTH.name,
                    retryCount = op.retryCount,
                    nextRetryAtMillis = 0L,
                    lastError = "Authentication required or session mismatch.",
                )
            }
            return SyncBatchOutcome(
                authBlocked = true,
                errors = if (runnable.isEmpty()) emptyList() else listOf("Authentication required."),
            )
        }

        val now = clock()
        val runnableOps = pendingSyncDao.getRunnableOperations(sessionUid, now)
        if (runnableOps.isEmpty()) {
            return SyncBatchOutcome()
        }

        val blockedTours = mutableSetOf<String>()
        var syncedCount = 0
        var alreadyAppliedCount = 0
        var failedCount = 0
        var authBlocked = false
        var stoppedByDependency = false
        val errors = mutableListOf<String>()

        for (op in runnableOps) {
            if (op.tourId in blockedTours) {
                stoppedByDependency = true
                continue
            }

            pendingSyncDao.updateOperationState(
                operationId = op.operationId,
                status = SyncOpStatus.IN_PROGRESS.name,
                retryCount = op.retryCount,
                nextRetryAtMillis = op.nextRetryAtMillis,
                lastError = op.lastError,
            )

            when (val result = remoteDataSource.executeOperation(sessionUid, op)) {
                RemoteExecutionResult.Applied -> {
                    markOperationSyncedAndClearEntityFlag(op)
                    syncedCount++
                }

                RemoteExecutionResult.AlreadyApplied -> {
                    markOperationSyncedAndClearEntityFlag(op)
                    alreadyAppliedCount++
                }

                is RemoteExecutionResult.Failed -> {
                    failedCount++
                    errors += result.message
                    val attemptCount = op.retryCount + 1
                    when (result.errorKind) {
                        SyncErrorKind.AUTH_EXPIRED -> {
                            authBlocked = true
                            pendingSyncDao.updateOperationState(
                                operationId = op.operationId,
                                status = SyncOpStatus.FAILED_AUTH.name,
                                retryCount = op.retryCount,
                                nextRetryAtMillis = 0L,
                                lastError = result.message,
                            )
                            // Stop further uploads until user re-authenticates.
                            return SyncBatchOutcome(
                                syncedCount = syncedCount,
                                alreadyAppliedCount = alreadyAppliedCount,
                                failedCount = failedCount,
                                authBlocked = true,
                                stoppedByDependency = true,
                                errors = errors,
                            )
                        }

                        SyncErrorKind.PERMISSION_DENIED -> {
                            blockedTours += op.tourId
                            pendingSyncDao.updateOperationState(
                                operationId = op.operationId,
                                status = SyncOpStatus.FAILED_PERMISSION.name,
                                retryCount = attemptCount,
                                nextRetryAtMillis = Long.MAX_VALUE,
                                lastError = result.message,
                            )
                        }

                        SyncErrorKind.CONFLICT -> {
                            blockedTours += op.tourId
                            pendingSyncDao.updateOperationState(
                                operationId = op.operationId,
                                status = SyncOpStatus.FAILED_CONFLICT.name,
                                retryCount = attemptCount,
                                nextRetryAtMillis = Long.MAX_VALUE,
                                lastError = result.message,
                            )
                        }

                        SyncErrorKind.VALIDATION_FATAL -> {
                            blockedTours += op.tourId
                            pendingSyncDao.updateOperationState(
                                operationId = op.operationId,
                                status = SyncOpStatus.FAILED_VALIDATION.name,
                                retryCount = attemptCount,
                                nextRetryAtMillis = Long.MAX_VALUE,
                                lastError = result.message,
                            )
                        }

                        SyncErrorKind.NETWORK_RETRYABLE -> {
                            blockedTours += op.tourId
                            val nextRetry = if (SyncBackoffPolicy.shouldAutoRetry(attemptCount)) {
                                SyncBackoffPolicy.computeNextRetryAtMillis(clock(), attemptCount)
                            } else {
                                Long.MAX_VALUE
                            }
                            pendingSyncDao.updateOperationState(
                                operationId = op.operationId,
                                status = SyncOpStatus.FAILED_RETRYABLE.name,
                                retryCount = attemptCount,
                                nextRetryAtMillis = nextRetry,
                                lastError = result.message,
                            )
                        }
                    }
                }
            }
        }

        return SyncBatchOutcome(
            syncedCount = syncedCount,
            alreadyAppliedCount = alreadyAppliedCount,
            failedCount = failedCount,
            authBlocked = authBlocked,
            stoppedByDependency = stoppedByDependency,
            errors = errors,
        )
    }

    private suspend fun markOperationSyncedAndClearEntityFlag(op: PendingSyncOperationEntity) {
        transactionRunner.runInTransaction {
            pendingSyncDao.updateOperationState(
                operationId = op.operationId,
                status = SyncOpStatus.SYNCED.name,
                retryCount = op.retryCount,
                nextRetryAtMillis = 0L,
                lastError = null,
            )
            val remainingForEntity = pendingSyncDao.countUnsyncedForEntity(
                sessionUid = sessionUid,
                tourId = op.tourId,
                entityType = op.entityType,
                entityId = op.entityId,
            )
            if (remainingForEntity == 0) {
                clearEntityPendingFlag(op.entityType, op.entityId)
            }
            if (op.action == SyncAction.CREATE_TOUR.name) {
                val organizerMemberId = com.example.data.local.json.TourJsonCodec
                    .decodePayload<com.example.data.local.json.CreateTourSyncPayload>(op.payloadJson)
                    ?.organizerMemberId
                if (!organizerMemberId.isNullOrBlank() &&
                    pendingSyncDao.countUnsyncedForEntity(
                        sessionUid = sessionUid,
                        tourId = op.tourId,
                        entityType = SyncEntityType.MEMBER.name,
                        entityId = organizerMemberId,
                    ) == 0
                ) {
                    tourBondDao.markMemberPendingFlag(sessionUid, organizerMemberId, pending = false)
                }
            }
            // Approve/Link mutations also touch TourEntity & JoinRequestEntity
            if (op.action == SyncAction.LINK_MEMBER_UID.name || op.action == SyncAction.APPROVE_NEW_MEMBER.name) {
                if (pendingSyncDao.countUnsyncedTourLevelOps(sessionUid, op.tourId) == 0) {
                    tourBondDao.markTourPendingFlag(sessionUid, op.tourId, pending = false)
                }
                val requestId = when (op.action) {
                    SyncAction.LINK_MEMBER_UID.name -> com.example.data.local.json.TourJsonCodec
                        .decodePayload<com.example.data.local.json.LinkMemberUidSyncPayload>(op.payloadJson)
                        ?.requestId
                    else -> com.example.data.local.json.TourJsonCodec
                        .decodePayload<com.example.data.local.json.ApproveNewMemberSyncPayload>(op.payloadJson)
                        ?.requestId
                }
                if (!requestId.isNullOrBlank() &&
                    pendingSyncDao.countUnsyncedForEntity(
                        sessionUid = sessionUid,
                        tourId = op.tourId,
                        entityType = SyncEntityType.JOIN_REQUEST.name,
                        entityId = requestId,
                    ) == 0
                ) {
                    tourBondDao.markJoinRequestPendingFlag(sessionUid, requestId, pending = false)
                }
            }
        }
    }

    private suspend fun clearEntityPendingFlag(entityType: String, entityId: String) {
        when (runCatching { SyncEntityType.valueOf(entityType) }.getOrNull()) {
            SyncEntityType.TOUR -> tourBondDao.markTourPendingFlag(sessionUid, entityId, pending = false)
            SyncEntityType.MEMBER -> tourBondDao.markMemberPendingFlag(sessionUid, entityId, pending = false)
            SyncEntityType.JOIN_REQUEST -> tourBondDao.markJoinRequestPendingFlag(sessionUid, entityId, pending = false)
            SyncEntityType.CONTRIBUTION -> tourBondDao.markContributionPendingFlag(sessionUid, entityId, pending = false)
            SyncEntityType.EXPENSE -> tourBondDao.markExpensePendingFlag(sessionUid, entityId, pending = false)
            SyncEntityType.SETTLEMENT -> tourBondDao.markSettlementPendingFlag(sessionUid, entityId, pending = false)
            null -> Unit
        }
    }
}
