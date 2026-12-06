package com.example.data.sync

import com.example.data.local.TransactionRunner
import com.example.data.local.dao.PendingSyncDao
import com.example.data.local.dao.TourBondDao
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.ContributionEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.JoinRequestEntity
import com.example.data.local.entity.MemberEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.TourEntity
import com.example.data.local.json.TourJsonCodec
import com.example.domain.ExpenseShare

/**
 * Merges remote Firestore snapshots into Room atomically while strictly protecting
 * any entities that have unsynced local mutations in [PendingSyncDao].
 *
 * Never creates PendingSyncOperationEntity entries (zero snapshot echoes).
 */
class TourSnapshotMerger(
    private val sessionUid: String,
    private val tourBondDao: TourBondDao,
    private val pendingSyncDao: PendingSyncDao,
    private val transactionRunner: TransactionRunner,
) {

    suspend fun mergeTourBundle(bundle: RemoteTourBundle): SnapshotMergeOutcome {
        val remoteTour = bundle.tour
        if (sessionUid !in remoteTour.memberUids) {
            return SnapshotMergeOutcome()
        }

        return transactionRunner.runInTransaction {
            val unsyncedForTour = pendingSyncDao.getAllUnsyncedOperations(sessionUid)
                .filter { it.tourId == remoteTour.id }

            val lockTour = unsyncedForTour.any {
                it.entityType == SyncEntityType.TOUR.name ||
                    it.action == SyncAction.LINK_MEMBER_UID.name ||
                    it.action == SyncAction.APPROVE_NEW_MEMBER.name
            }
            val lockedMemberIds = unsyncedForTour
                .filter { it.entityType == SyncEntityType.MEMBER.name }
                .map { it.entityId }
                .toSet()
            val lockedRequestIds = buildSet {
                unsyncedForTour.filter { it.entityType == SyncEntityType.JOIN_REQUEST.name }
                    .forEach { add(it.entityId) }
                unsyncedForTour.forEach { op ->
                    when (op.action) {
                        SyncAction.LINK_MEMBER_UID.name -> TourJsonCodec
                            .decodePayload<com.example.data.local.json.LinkMemberUidSyncPayload>(op.payloadJson)
                            ?.requestId
                            ?.let(::add)
                        SyncAction.APPROVE_NEW_MEMBER.name -> TourJsonCodec
                            .decodePayload<com.example.data.local.json.ApproveNewMemberSyncPayload>(op.payloadJson)
                            ?.requestId
                            ?.let(::add)
                    }
                }
            }
            val lockedContributionIds = unsyncedForTour
                .filter { it.entityType == SyncEntityType.CONTRIBUTION.name }
                .map { it.entityId }
                .toSet()
            val lockedExpenseIds = unsyncedForTour
                .filter { it.entityType == SyncEntityType.EXPENSE.name }
                .map { it.entityId }
                .toSet()
            val lockedSettlementIds = unsyncedForTour
                .filter { it.entityType == SyncEntityType.SETTLEMENT.name }
                .map { it.entityId }
                .toSet()

            var appliedCount = 0
            var preservedCount = 0
            val conflicts = mutableListOf<SnapshotConflictDetail>()

            // 1. Parent TourEntity first (FK parent)
            val existingTour = tourBondDao.getTour(sessionUid, remoteTour.id)
            if (lockTour && existingTour != null) {
                preservedCount++
                if (existingTour.lastOperationId != remoteTour.lastOperationId) {
                    conflicts += SnapshotConflictDetail(
                        tourId = remoteTour.id,
                        entityType = SyncEntityType.TOUR,
                        entityId = remoteTour.id,
                        remoteOperationId = remoteTour.lastOperationId,
                        message = "Preserved pending local tour changes while newer remote update (${remoteTour.lastOperationId}) arrived.",
                    )
                }
            } else {
                val mappedTour = TourEntity(
                    sessionUid = sessionUid,
                    id = remoteTour.id,
                    name = remoteTour.name,
                    destination = remoteTour.destination,
                    dateRangeLabel = remoteTour.dateRangeLabel,
                    inviteCode = remoteTour.inviteCode,
                    organizerUid = remoteTour.organizerUid,
                    organizerName = remoteTour.organizerName,
                    memberUidsJson = TourJsonCodec.encodeStringList(remoteTour.memberUids),
                    uidToMemberIdJson = TourJsonCodec.encodeStringMap(remoteTour.uidToMemberId),
                    isCompleted = remoteTour.completed,
                    isMembersLocked = remoteTour.membersLocked,
                    currentUserMemberId = remoteTour.uidToMemberId[sessionUid].orEmpty(),
                    lastOperationId = remoteTour.lastOperationId,
                    hasPendingLocalChanges = false,
                    updatedAtMillis = remoteTour.updatedAtMillis,
                )
                tourBondDao.upsertTour(mappedTour)
                appliedCount++
            }

            // 2. Members before financial records (FK RESTRICT parent)
            val existingMembers = tourBondDao.getMembersForTour(sessionUid, remoteTour.id).associateBy { it.id }
            val knownMemberIds = existingMembers.keys.toMutableSet()
            val membersToUpsert = mutableListOf<MemberEntity>()

            for (rm in bundle.members) {
                knownMemberIds += rm.id
                val existing = existingMembers[rm.id]
                if (rm.id in lockedMemberIds && existing != null) {
                    preservedCount++
                    if (existing.operationId != rm.operationId) {
                        conflicts += SnapshotConflictDetail(
                            tourId = remoteTour.id,
                            entityType = SyncEntityType.MEMBER,
                            entityId = rm.id,
                            remoteOperationId = rm.operationId,
                            message = "Preserved pending local member changes for ${existing.name}.",
                        )
                    }
                } else {
                    membersToUpsert += MemberEntity(
                        sessionUid = sessionUid,
                        id = rm.id,
                        tourId = rm.tourId,
                        uid = rm.uid?.takeIf { it.isNotBlank() },
                        name = rm.name,
                        role = rm.role,
                        status = rm.status,
                        joinedAtMillis = rm.joinedAtMillis,
                        deactivatedAtMillis = rm.deactivatedAtMillis,
                        joinOrder = rm.joinOrder,
                        linkedAtMillis = rm.linkedAtMillis,
                        linkedRequestId = rm.linkedRequestId,
                        operationId = rm.operationId,
                        hasPendingLocalChanges = false,
                    )
                }
            }
            if (membersToUpsert.isNotEmpty()) {
                tourBondDao.upsertMembers(membersToUpsert)
                appliedCount += membersToUpsert.size
            }

            // 3. Join requests
            val existingRequests = tourBondDao.getJoinRequestsForTour(sessionUid, remoteTour.id).associateBy { it.id }
            val requestsToUpsert = mutableListOf<JoinRequestEntity>()
            for (rr in bundle.joinRequests) {
                val existing = existingRequests[rr.id]
                if (rr.id in lockedRequestIds && existing != null) {
                    preservedCount++
                    if (existing.status != rr.status) {
                        conflicts += SnapshotConflictDetail(
                            tourId = remoteTour.id,
                            entityType = SyncEntityType.JOIN_REQUEST,
                            entityId = rr.id,
                            remoteOperationId = rr.status,
                            message = "Preserved pending local join request resolution for ${existing.name}.",
                        )
                    }
                } else {
                    requestsToUpsert += JoinRequestEntity(
                        sessionUid = sessionUid,
                        id = rr.id,
                        tourId = rr.tourId,
                        uid = rr.uid,
                        name = rr.name,
                        email = rr.email,
                        inviteCode = rr.inviteCode,
                        organizerUid = rr.organizerUid,
                        requestedAtMillis = rr.requestedAtMillis,
                        status = rr.status,
                        approvedMemberId = rr.approvedMemberId,
                        resolvedByUid = rr.resolvedByUid,
                        resolvedAtMillis = rr.resolvedAtMillis,
                        hasPendingLocalChanges = false,
                    )
                }
            }
            if (requestsToUpsert.isNotEmpty()) {
                tourBondDao.upsertJoinRequests(requestsToUpsert)
                appliedCount += requestsToUpsert.size
            }

            // 4. Contributions
            val existingContribs = tourBondDao.getContributionsForTour(sessionUid, remoteTour.id).associateBy { it.id }
            val contribsToUpsert = mutableListOf<ContributionEntity>()
            for (rc in bundle.contributions) {
                if (rc.memberId !in knownMemberIds) continue
                val existing = existingContribs[rc.id]
                if (rc.id in lockedContributionIds && existing != null) {
                    preservedCount++
                    if (existing.operationId != rc.operationId) {
                        conflicts += SnapshotConflictDetail(
                            tourId = remoteTour.id,
                            entityType = SyncEntityType.CONTRIBUTION,
                            entityId = rc.id,
                            remoteOperationId = rc.operationId,
                            message = "Preserved pending local contribution ${rc.id}.",
                        )
                    }
                } else {
                    contribsToUpsert += ContributionEntity(
                        sessionUid = sessionUid,
                        id = rc.id,
                        tourId = rc.tourId,
                        memberId = rc.memberId,
                        amountPaisa = rc.amountPaisa,
                        timestampMillis = rc.timestampMillis,
                        note = rc.note,
                        recordedByUid = rc.recordedByUid,
                        recordedByName = rc.recordedByName,
                        operationId = rc.operationId,
                        hasPendingLocalChanges = false,
                    )
                }
            }
            if (contribsToUpsert.isNotEmpty()) {
                tourBondDao.upsertContributions(contribsToUpsert)
                appliedCount += contribsToUpsert.size
            }

            // 5. Expenses
            val existingExpenses = tourBondDao.getExpensesForTour(sessionUid, remoteTour.id).associateBy { it.id }
            val expensesToUpsert = mutableListOf<ExpenseEntity>()
            for (re in bundle.expenses) {
                if (re.beneficiaryMemberId != null && re.beneficiaryMemberId !in knownMemberIds) continue
                val existing = existingExpenses[re.id]
                if (re.id in lockedExpenseIds && existing != null) {
                    preservedCount++
                    if (existing.operationId != re.operationId) {
                        conflicts += SnapshotConflictDetail(
                            tourId = remoteTour.id,
                            entityType = SyncEntityType.EXPENSE,
                            entityId = re.id,
                            remoteOperationId = re.operationId,
                            message = "Preserved pending local expense changes for '${existing.title}' instead of overwriting with remote op ${re.operationId}.",
                        )
                    }
                } else {
                    val domainShares = re.participantShares.map { ExpenseShare(it.memberId, it.sharePaisa) }
                    expensesToUpsert += ExpenseEntity(
                        sessionUid = sessionUid,
                        id = re.id,
                        tourId = re.tourId,
                        title = re.title,
                        expenseType = re.expenseType,
                        beneficiaryMemberId = re.beneficiaryMemberId?.takeIf { it.isNotBlank() },
                        category = re.category,
                        amountPaisa = re.amountPaisa,
                        timestampMillis = re.timestampMillis,
                        note = re.note,
                        participantSharesJson = TourJsonCodec.encodeShares(domainShares),
                        isEdited = re.edited,
                        isDeleted = re.deleted,
                        createdByUid = re.createdByUid,
                        createdByName = re.createdByName,
                        updatedAtMillis = re.updatedAtMillis,
                        operationId = re.operationId,
                        hasPendingLocalChanges = false,
                    )
                }
            }
            if (expensesToUpsert.isNotEmpty()) {
                tourBondDao.upsertExpenses(expensesToUpsert)
                appliedCount += expensesToUpsert.size
            }

            // 6. Settlements
            val existingSettlements = tourBondDao.getSettlementsForTour(sessionUid, remoteTour.id).associateBy { it.id }
            val settlementsToUpsert = mutableListOf<SettlementEntity>()
            for (rs in bundle.settlements) {
                if (rs.memberId !in knownMemberIds) continue
                val existing = existingSettlements[rs.id]
                if (rs.id in lockedSettlementIds && existing != null) {
                    preservedCount++
                    if (existing.operationId != rs.operationId) {
                        conflicts += SnapshotConflictDetail(
                            tourId = remoteTour.id,
                            entityType = SyncEntityType.SETTLEMENT,
                            entityId = rs.id,
                            remoteOperationId = rs.operationId,
                            message = "Preserved pending local settlement ${rs.id}.",
                        )
                    }
                } else {
                    settlementsToUpsert += SettlementEntity(
                        sessionUid = sessionUid,
                        id = rs.id,
                        tourId = rs.tourId,
                        memberId = rs.memberId,
                        direction = rs.direction,
                        amountPaisa = rs.amountPaisa,
                        settledAtMillis = rs.settledAtMillis,
                        confirmedByUid = rs.confirmedByUid,
                        confirmedByName = rs.confirmedByName,
                        note = rs.note,
                        operationId = rs.operationId,
                        hasPendingLocalChanges = false,
                    )
                }
            }
            if (settlementsToUpsert.isNotEmpty()) {
                tourBondDao.upsertSettlements(settlementsToUpsert)
                appliedCount += settlementsToUpsert.size
            }

            // 7. Immutable Audit Logs (append-only)
            if (bundle.auditLogs.isNotEmpty()) {
                val auditEntities = bundle.auditLogs.map { ral ->
                    AuditLogEntity(
                        sessionUid = sessionUid,
                        id = ral.id,
                        tourId = ral.tourId,
                        timestampMillis = ral.timestampMillis,
                        actorUid = ral.actorUid,
                        actorName = ral.actorName,
                        actionType = ral.actionType,
                        targetId = ral.targetId,
                        summaryBn = ral.summaryBn,
                        beforeValue = ral.beforeValue,
                        afterValue = ral.afterValue,
                        reason = ral.reason,
                        operationId = ral.operationId,
                    )
                }
                tourBondDao.upsertAuditLogs(auditEntities)
                appliedCount += auditEntities.size
            }

            SnapshotMergeOutcome(
                appliedEntitiesCount = appliedCount,
                preservedLocalPendingCount = preservedCount,
                conflicts = conflicts,
            )
        }
    }
}
