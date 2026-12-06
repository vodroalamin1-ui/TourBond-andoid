package com.example.data.repository

import com.example.data.local.TourEntityMappers
import com.example.data.local.TourEntityMappers.toDomain
import com.example.data.local.TransactionRunner
import com.example.data.local.dao.PendingSyncDao
import com.example.data.local.dao.TourBondDao
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.ContributionEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.MemberEntity
import com.example.data.local.entity.PendingSyncOperationEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.TourEntity
import com.example.data.local.json.AddContributionSyncPayload
import com.example.data.local.json.AddExpenseSyncPayload
import com.example.data.local.json.AddManualMemberSyncPayload
import com.example.data.local.json.ApproveNewMemberSyncPayload
import com.example.data.local.json.AuditLogPayloadDto
import com.example.data.local.json.ConfirmSettlementSyncPayload
import com.example.data.local.json.CreateTourSyncPayload
import com.example.data.local.json.DeactivateMemberSyncPayload
import com.example.data.local.json.EditExpenseSyncPayload
import com.example.data.local.json.LinkMemberUidSyncPayload
import com.example.data.local.json.PersistedShareDto
import com.example.data.local.json.RejectJoinRequestSyncPayload
import com.example.data.local.json.SoftDeleteExpenseSyncPayload
import com.example.data.local.json.ToggleCompletedSyncPayload
import com.example.data.local.json.ToggleLockSyncPayload
import com.example.data.local.json.TourJsonCodec
import com.example.data.sync.PendingSyncSummary
import com.example.data.sync.SyncAction
import com.example.data.sync.SyncEntityType
import com.example.data.sync.SyncOpStatus
import com.example.domain.AuditActionType
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseType
import com.example.domain.FundContribution
import com.example.domain.MemberStatus
import com.example.domain.MoneyFormatter
import com.example.domain.SettlementDirection
import com.example.domain.SettlementRecord
import com.example.domain.Tour
import com.example.domain.TourCalculator
import com.example.domain.TourExpense
import com.example.domain.TourMember
import com.example.domain.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class TourBondRepository(
    private val sessionUid: String,
    private val tourBondDao: TourBondDao,
    private val pendingSyncDao: PendingSyncDao,
    private val transactionRunner: TransactionRunner,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: (String) -> String = { prefix -> InviteCodeGenerator.generateId(prefix) },
    private val inviteCodeGenerator: () -> String = { InviteCodeGenerator.generateInviteCode() },
) {

    init {
        require(InviteCodeGenerator.isValidId(sessionUid)) {
            "sessionUid must be a valid non-empty Firebase UID."
        }
    }

    private data class CoreTourSlice(
        val tours: List<TourEntity>,
        val members: List<MemberEntity>,
        val requests: List<com.example.data.local.entity.JoinRequestEntity>,
    )

    private data class LedgerTourSlice(
        val contributions: List<ContributionEntity>,
        val expenses: List<ExpenseEntity>,
        val settlements: List<SettlementEntity>,
        val auditLogs: List<AuditLogEntity>,
    )

    val tours: Flow<List<Tour>> = combine(
        combine(
            tourBondDao.observeTours(sessionUid),
            tourBondDao.observeAllMembersForSession(sessionUid),
            tourBondDao.observeAllJoinRequestsForSession(sessionUid),
            ::CoreTourSlice,
        ),
        combine(
            tourBondDao.observeAllContributionsForSession(sessionUid),
            tourBondDao.observeAllExpensesForSession(sessionUid),
            tourBondDao.observeAllSettlementsForSession(sessionUid),
            tourBondDao.observeAllAuditLogsForSession(sessionUid),
            ::LedgerTourSlice,
        ),
    ) { core, ledger ->
        TourEntityMappers.assembleTours(
            tourEntities = core.tours,
            memberEntities = core.members,
            joinRequestEntities = core.requests,
            contributionEntities = ledger.contributions,
            expenseEntities = ledger.expenses,
            settlementEntities = ledger.settlements,
            auditLogEntities = ledger.auditLogs,
        )
    }

    val pendingOperations: Flow<List<PendingSyncOperationEntity>> =
        pendingSyncDao.observePendingOperations(sessionUid)

    val syncSummary: Flow<PendingSyncSummary> = pendingOperations.map { ops ->
        PendingSyncSummary(
            pendingCount = ops.count {
                it.status == SyncOpStatus.PENDING.name || it.status == SyncOpStatus.IN_PROGRESS.name
            },
            failedRetryableCount = ops.count { it.status == SyncOpStatus.FAILED_RETRYABLE.name },
            conflictCount = ops.count { it.status == SyncOpStatus.FAILED_CONFLICT.name },
            authBlockedCount = ops.count { it.status == SyncOpStatus.FAILED_AUTH.name },
            permissionDeniedCount = ops.count { it.status == SyncOpStatus.FAILED_PERMISSION.name },
            lastErrorMessage = ops.lastOrNull { !it.lastError.isNullOrBlank() }?.lastError,
        )
    }

    suspend fun recoverPendingQueueOnStartup() {
        pendingSyncDao.recoverInterruptedOrAuthBlockedOperations(sessionUid)
    }

    suspend fun retryOperation(operationId: String) {
        pendingSyncDao.resetOperationForManualRetry(operationId)
    }

    suspend fun retryAllFailed() {
        pendingSyncDao.retryAllFailedOperations(sessionUid)
    }

    suspend fun clearSyncedCacheOnSignOut() {
        tourBondDao.clearSyncedToursForSession(sessionUid)
    }

    suspend fun createTour(
        name: String,
        destination: String,
        dateRangeLabel: String,
        organizerName: String,
    ): Tour {
        val cleanName = name.trim()
        val cleanDest = destination.trim()
        val cleanRange = dateRangeLabel.trim()
        val cleanOrgName = organizerName.trim()
        require(cleanName.length in 1..100) { "Tour name must be 1..100 chars." }
        require(cleanDest.length in 1..100) { "Destination must be 1..100 chars." }
        require(cleanRange.length in 1..60) { "Date range must be 1..60 chars." }
        require(cleanOrgName.length in 1..80) { "Organizer name must be 1..80 chars." }

        val inviteCode = inviteCodeGenerator()
        require(InviteCodeGenerator.isValidInviteCode(inviteCode)) { "Generated invite code invalid." }

        val now = clock()
        val tourId = idGenerator("tour")
        val memberId = idGenerator("mem")
        val opId = idGenerator("op")

        val tourEntity = TourEntity(
            sessionUid = sessionUid,
            id = tourId,
            name = cleanName,
            destination = cleanDest,
            dateRangeLabel = cleanRange,
            inviteCode = inviteCode,
            organizerUid = sessionUid,
            organizerName = cleanOrgName,
            memberUidsJson = TourJsonCodec.encodeStringList(listOf(sessionUid)),
            uidToMemberIdJson = TourJsonCodec.encodeStringMap(mapOf(sessionUid to memberId)),
            isCompleted = false,
            isMembersLocked = false,
            currentUserMemberId = memberId,
            lastOperationId = opId,
            hasPendingLocalChanges = true,
            updatedAtMillis = now,
        )
        val organizerMember = MemberEntity(
            sessionUid = sessionUid,
            id = memberId,
            tourId = tourId,
            uid = sessionUid,
            name = cleanOrgName,
            role = UserRole.ORGANIZER.name,
            status = MemberStatus.ACTIVE.name,
            joinedAtMillis = now,
            deactivatedAtMillis = null,
            joinOrder = 1,
            linkedAtMillis = now,
            linkedRequestId = null,
            operationId = opId,
            hasPendingLocalChanges = true,
        )
        val audit = buildAuditLog(
            tourId = tourId,
            opId = opId,
            timestampMillis = now,
            actorName = cleanOrgName,
            actionType = AuditActionType.TOUR_CREATED,
            targetId = tourId,
            summaryBn = "$cleanOrgName নতুন ট্যুর \"$cleanName\" তৈরি করেছেন",
        )
        val payload = CreateTourSyncPayload(
            tourId = tourId,
            name = cleanName,
            destination = cleanDest,
            dateRangeLabel = cleanRange,
            inviteCode = inviteCode,
            organizerUid = sessionUid,
            organizerName = cleanOrgName,
            organizerMemberId = memberId,
            joinedAtMillis = now,
            auditLog = audit.toDto(),
        )

        transactionRunner.runInTransaction {
            tourBondDao.upsertTour(tourEntity)
            tourBondDao.upsertMember(organizerMember)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.TOUR,
                entityId = tourId,
                action = SyncAction.CREATE_TOUR,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
        }

        return TourEntityMappers.assembleTours(
            tourEntities = listOf(tourEntity),
            memberEntities = listOf(organizerMember),
            joinRequestEntities = emptyList(),
            contributionEntities = emptyList(),
            expenseEntities = emptyList(),
            settlementEntities = emptyList(),
            auditLogEntities = listOf(audit),
        ).first()
    }

    suspend fun addManualMember(
        tourId: String,
        name: String,
        joinedAtMillis: Long = clock(),
    ): TourMember {
        val cleanName = name.trim()
        require(cleanName.length in 1..80) { "Member name must be 1..80 chars." }
        require(joinedAtMillis > 0L) { "joinedAtMillis must be positive." }

        val opId = idGenerator("op")
        val memberId = idGenerator("mem")
        val now = clock()

        return transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val existingMembers = tourBondDao.getMembersForTour(sessionUid, tourId)
            val nextJoinOrder = (existingMembers.maxOfOrNull { it.joinOrder } ?: 0) + 1

            val member = MemberEntity(
                sessionUid = sessionUid,
                id = memberId,
                tourId = tourId,
                uid = null, // Nullable uid for offline/manual member (never empty string)
                name = cleanName,
                role = UserRole.MEMBER.name,
                status = MemberStatus.ACTIVE.name,
                joinedAtMillis = joinedAtMillis,
                deactivatedAtMillis = null,
                joinOrder = nextJoinOrder,
                linkedAtMillis = null,
                linkedRequestId = null,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = AuditActionType.MEMBER_ADDED,
                targetId = memberId,
                summaryBn = "$cleanName-কে ম্যানুয়াল সদস্য হিসেবে যোগ করা হয়েছে",
            )
            val payload = AddManualMemberSyncPayload(
                tourId = tourId,
                memberId = memberId,
                name = cleanName,
                joinedAtMillis = joinedAtMillis,
                joinOrder = nextJoinOrder,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertMember(member)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.MEMBER,
                entityId = memberId,
                action = SyncAction.ADD_MANUAL_MEMBER,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
            member.toDomain()
        }
    }

    suspend fun linkManualMemberToJoinRequest(
        tourId: String,
        memberId: String,
        requestId: String,
    ): TourMember {
        val now = clock()
        val opId = idGenerator("op")

        return transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val member = tourBondDao.getMember(sessionUid, memberId)
                ?: error("Member not found: $memberId")
            require(member.tourId == tourId) { "Member does not belong to tour." }
            check(member.uid.isNullOrBlank()) { "Member is already linked to a Firebase UID." }

            val request = tourBondDao.getJoinRequest(sessionUid, requestId)
                ?: error("Join request not found: $requestId")
            require(request.tourId == tourId) { "Request does not belong to tour." }
            check(request.status == "PENDING") { "Join request is no longer pending." }
            val targetUid = request.uid
            require(InviteCodeGenerator.isValidId(targetUid)) { "Join request uid invalid." }

            val currentUids = TourJsonCodec.decodeStringList(tour.memberUidsJson)
            val currentMap = TourJsonCodec.decodeStringMap(tour.uidToMemberIdJson)
            check(targetUid !in currentUids && targetUid !in currentMap) {
                "UID $targetUid is already linked to another member in this tour."
            }

            val updatedUids = currentUids + targetUid
            val updatedMap = currentMap + (targetUid to memberId)

            val updatedMember = member.copy(
                uid = targetUid,
                linkedAtMillis = now,
                linkedRequestId = requestId,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val updatedRequest = request.copy(
                status = "APPROVED",
                approvedMemberId = memberId,
                resolvedByUid = sessionUid,
                resolvedAtMillis = now,
                hasPendingLocalChanges = true,
            )
            val updatedTour = tour.copy(
                memberUidsJson = TourJsonCodec.encodeStringList(updatedUids),
                uidToMemberIdJson = TourJsonCodec.encodeStringMap(updatedMap),
                lastOperationId = opId,
                hasPendingLocalChanges = true,
                updatedAtMillis = now,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = AuditActionType.MEMBER_LINKED,
                targetId = memberId,
                summaryBn = "${request.name}-এর অ্যাকাউন্ট বিদ্যমান সদস্য ${member.name}-এর সাথে যুক্ত করা হয়েছে",
            )
            val payload = LinkMemberUidSyncPayload(
                tourId = tourId,
                memberId = memberId,
                targetUid = targetUid,
                requestId = requestId,
                linkedAtMillis = now,
                resolvedByUid = sessionUid,
                updatedMemberUids = updatedUids,
                updatedUidToMemberId = updatedMap,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertTour(updatedTour)
            tourBondDao.upsertMember(updatedMember)
            tourBondDao.upsertJoinRequest(updatedRequest)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.MEMBER,
                entityId = memberId,
                action = SyncAction.LINK_MEMBER_UID,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
            updatedMember.toDomain()
        }
    }

    suspend fun approveNewMemberFromJoinRequest(
        tourId: String,
        requestId: String,
        joinedAtMillis: Long = clock(),
    ): TourMember {
        require(joinedAtMillis > 0L) { "joinedAtMillis must be positive." }
        val now = clock()
        val opId = idGenerator("op")
        val memberId = idGenerator("mem")

        return transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val request = tourBondDao.getJoinRequest(sessionUid, requestId)
                ?: error("Join request not found: $requestId")
            require(request.tourId == tourId) { "Request does not belong to tour." }
            check(request.status == "PENDING") { "Join request is no longer pending." }

            val targetUid = request.uid
            val currentUids = TourJsonCodec.decodeStringList(tour.memberUidsJson)
            val currentMap = TourJsonCodec.decodeStringMap(tour.uidToMemberIdJson)
            check(targetUid !in currentUids && targetUid !in currentMap) {
                "User $targetUid is already a member of this tour."
            }

            val existingMembers = tourBondDao.getMembersForTour(sessionUid, tourId)
            val nextJoinOrder = (existingMembers.maxOfOrNull { it.joinOrder } ?: 0) + 1
            val updatedUids = currentUids + targetUid
            val updatedMap = currentMap + (targetUid to memberId)

            val newMember = MemberEntity(
                sessionUid = sessionUid,
                id = memberId,
                tourId = tourId,
                uid = targetUid,
                name = request.name,
                role = UserRole.MEMBER.name,
                status = MemberStatus.ACTIVE.name,
                joinedAtMillis = joinedAtMillis,
                deactivatedAtMillis = null,
                joinOrder = nextJoinOrder,
                linkedAtMillis = now,
                linkedRequestId = requestId,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val updatedRequest = request.copy(
                status = "APPROVED",
                approvedMemberId = memberId,
                resolvedByUid = sessionUid,
                resolvedAtMillis = now,
                hasPendingLocalChanges = true,
            )
            val updatedTour = tour.copy(
                memberUidsJson = TourJsonCodec.encodeStringList(updatedUids),
                uidToMemberIdJson = TourJsonCodec.encodeStringMap(updatedMap),
                lastOperationId = opId,
                hasPendingLocalChanges = true,
                updatedAtMillis = now,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = AuditActionType.MEMBER_APPROVED,
                targetId = memberId,
                summaryBn = "${request.name}-এর যোগদানের অনুরোধ অনুমোদন করা হয়েছে",
            )
            val payload = ApproveNewMemberSyncPayload(
                tourId = tourId,
                memberId = memberId,
                targetUid = targetUid,
                name = request.name,
                requestId = requestId,
                joinedAtMillis = joinedAtMillis,
                joinOrder = nextJoinOrder,
                linkedAtMillis = now,
                resolvedByUid = sessionUid,
                updatedMemberUids = updatedUids,
                updatedUidToMemberId = updatedMap,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertTour(updatedTour)
            tourBondDao.upsertMember(newMember)
            tourBondDao.upsertJoinRequest(updatedRequest)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.MEMBER,
                entityId = memberId,
                action = SyncAction.APPROVE_NEW_MEMBER,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
            newMember.toDomain()
        }
    }

    suspend fun rejectJoinRequest(tourId: String, requestId: String) {
        val now = clock()
        val opId = idGenerator("op")

        transactionRunner.runInTransaction {
            requireOrganizerTour(tourId)
            val request = tourBondDao.getJoinRequest(sessionUid, requestId)
                ?: error("Join request not found: $requestId")
            require(request.tourId == tourId) { "Request does not belong to tour." }
            check(request.status == "PENDING") { "Join request is no longer pending." }

            val updatedRequest = request.copy(
                status = "REJECTED",
                resolvedByUid = sessionUid,
                resolvedAtMillis = now,
                hasPendingLocalChanges = true,
            )
            val payload = RejectJoinRequestSyncPayload(
                tourId = tourId,
                requestId = requestId,
                resolvedByUid = sessionUid,
                resolvedAtMillis = now,
            )
            tourBondDao.upsertJoinRequest(updatedRequest)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.JOIN_REQUEST,
                entityId = requestId,
                action = SyncAction.REJECT_JOIN_REQUEST,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
        }
    }

    suspend fun deactivateMember(
        tourId: String,
        memberId: String,
        deactivatedAtMillis: Long = clock(),
        reason: String = "",
    ) {
        val cleanReason = reason.trim().take(300).ifBlank { null }
        val now = clock()
        val opId = idGenerator("op")

        transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val member = tourBondDao.getMember(sessionUid, memberId)
                ?: error("Member not found: $memberId")
            require(member.tourId == tourId) { "Member does not belong to tour." }
            check(member.role != UserRole.ORGANIZER.name) { "Organizer cannot be deactivated." }
            check(member.status == MemberStatus.ACTIVE.name) { "Member is already inactive." }
            require(deactivatedAtMillis >= member.joinedAtMillis) {
                "Deactivation timestamp cannot precede member join time."
            }

            val updated = member.copy(
                status = MemberStatus.INACTIVE.name,
                deactivatedAtMillis = deactivatedAtMillis,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = AuditActionType.MEMBER_DEACTIVATED,
                targetId = memberId,
                summaryBn = "${member.name}-কে নিষ্ক্রিয় করা হয়েছে (পূর্বের হিসাব অপরিবর্তিত)",
                beforeValue = MemberStatus.ACTIVE.labelEn,
                afterValue = MemberStatus.INACTIVE.labelEn,
                reason = cleanReason,
            )
            val payload = DeactivateMemberSyncPayload(
                tourId = tourId,
                memberId = memberId,
                deactivatedAtMillis = deactivatedAtMillis,
                auditLog = audit.toDto(),
            )
            tourBondDao.upsertMember(updated)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.MEMBER,
                entityId = memberId,
                action = SyncAction.DEACTIVATE_MEMBER,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
        }
    }

    /**
     * Safely reactivates an INACTIVE member by creating a new ACTIVE manual membership period
     * starting at [effectiveJoinedAtMillis] (>= previous deactivation timestamp).
     * This preserves the original INACTIVE document, historical contributions, and past
     * participantShares without violating Firestore's immutable deactivation rules.
     */
    suspend fun reactivateMemberAsNewPeriod(
        tourId: String,
        previousMemberId: String,
        newDisplayName: String,
        effectiveJoinedAtMillis: Long = clock(),
        reason: String = "",
    ): TourMember {
        val cleanName = newDisplayName.trim()
        val cleanReason = reason.trim().take(300).ifBlank { null }
        require(cleanName.length in 1..80) { "Member name must be 1..80 chars." }
        require(effectiveJoinedAtMillis > 0L) { "effectiveJoinedAtMillis must be positive." }

        val opId = idGenerator("op")
        val newMemberId = idGenerator("mem")
        val now = clock()

        return transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val previous = tourBondDao.getMember(sessionUid, previousMemberId)
                ?: error("Member not found: $previousMemberId")
            require(previous.tourId == tourId) { "Member does not belong to tour." }
            check(previous.status == MemberStatus.INACTIVE.name) {
                "Only inactive members can be reactivated."
            }
            val minEffectiveTime = previous.deactivatedAtMillis ?: previous.joinedAtMillis
            require(effectiveJoinedAtMillis >= minEffectiveTime) {
                "Reactivation timestamp cannot precede previous deactivation time."
            }

            val existingMembers = tourBondDao.getMembersForTour(sessionUid, tourId)
            val nextJoinOrder = (existingMembers.maxOfOrNull { it.joinOrder } ?: 0) + 1

            val newMember = MemberEntity(
                sessionUid = sessionUid,
                id = newMemberId,
                tourId = tourId,
                uid = null, // Complies with firestore.rules manualMemberCreateMap while keeping historical uid/member doc immutable
                name = cleanName,
                role = UserRole.MEMBER.name,
                status = MemberStatus.ACTIVE.name,
                joinedAtMillis = effectiveJoinedAtMillis,
                deactivatedAtMillis = null,
                joinOrder = nextJoinOrder,
                linkedAtMillis = null,
                linkedRequestId = null,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = AuditActionType.MEMBER_ADDED,
                targetId = newMemberId,
                summaryBn = "${previous.name}-কে নতুন সক্রিয় সদস্যপদে ($cleanName) পুনরায় যুক্ত করা হয়েছে (পূর্বের হিসাব অপরিবর্তিত)",
                beforeValue = "${previous.name} (${MemberStatus.INACTIVE.labelEn})",
                afterValue = "$cleanName (${MemberStatus.ACTIVE.labelEn})",
                reason = cleanReason,
            )
            val payload = AddManualMemberSyncPayload(
                tourId = tourId,
                memberId = newMemberId,
                name = cleanName,
                joinedAtMillis = effectiveJoinedAtMillis,
                joinOrder = nextJoinOrder,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertMember(newMember)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.MEMBER,
                entityId = newMemberId,
                action = SyncAction.ADD_MANUAL_MEMBER,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
            newMember.toDomain()
        }
    }

    suspend fun toggleMembersLock(tourId: String, locked: Boolean) {
        val now = clock()
        val opId = idGenerator("op")

        transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val updated = tour.copy(
                isMembersLocked = locked,
                lastOperationId = opId,
                hasPendingLocalChanges = true,
                updatedAtMillis = now,
            )
            val actionType = if (locked) AuditActionType.MEMBERS_LOCKED else AuditActionType.MEMBERS_UNLOCKED
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = actionType,
                targetId = tourId,
                summaryBn = if (locked) "নতুন সদস্য যোগ করা লক করা হয়েছে" else "নতুন সদস্য যোগ করা আনলক করা হয়েছে",
            )
            val payload = ToggleLockSyncPayload(
                tourId = tourId,
                membersLocked = locked,
                auditLog = audit.toDto(),
            )
            tourBondDao.upsertTour(updated)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.TOUR,
                entityId = tourId,
                action = SyncAction.TOGGLE_MEMBERS_LOCK,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
        }
    }

    suspend fun toggleTourCompleted(tourId: String, completed: Boolean) {
        val now = clock()
        val opId = idGenerator("op")

        transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val updated = tour.copy(
                isCompleted = completed,
                lastOperationId = opId,
                hasPendingLocalChanges = true,
                updatedAtMillis = now,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = AuditActionType.TOUR_CREATED,
                targetId = tourId,
                summaryBn = if (completed) "ট্যুর সম্পন্ন হিসেবে চিহ্নিত করা হয়েছে" else "ট্যুর পুনরায় চালু করা হয়েছে",
            )
            val payload = ToggleCompletedSyncPayload(
                tourId = tourId,
                completed = completed,
                auditLog = audit.toDto(),
            )
            tourBondDao.upsertTour(updated)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.TOUR,
                entityId = tourId,
                action = SyncAction.TOGGLE_TOUR_COMPLETED,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
        }
    }

    suspend fun addContribution(
        tourId: String,
        memberId: String,
        amountPaisa: Long,
        timestampMillis: Long = clock(),
        note: String = "",
        recordedByName: String? = null,
    ): FundContribution {
        require(amountPaisa in 1L..10_000_000_000L) { "Contribution must be > 0 paisa." }
        require(timestampMillis > 0L) { "Timestamp must be positive." }
        val cleanNote = note.trim().take(300)

        val now = clock()
        val opId = idGenerator("op")
        val contributionId = idGenerator("contrib")

        return transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val member = tourBondDao.getMember(sessionUid, memberId)
                ?: error("Member not found: $memberId")
            require(member.tourId == tourId) { "Member does not belong to tour." }
            val actorName = recordedByName?.trim()?.takeIf { it.isNotEmpty() } ?: tour.organizerName

            val entity = ContributionEntity(
                sessionUid = sessionUid,
                id = contributionId,
                tourId = tourId,
                memberId = memberId,
                amountPaisa = amountPaisa,
                timestampMillis = timestampMillis,
                note = cleanNote,
                recordedByUid = sessionUid,
                recordedByName = actorName,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = actorName,
                actionType = AuditActionType.CONTRIBUTION_ADDED,
                targetId = contributionId,
                summaryBn = "${member.name} ফান্ডে ${MoneyFormatter.formatTaka(amountPaisa)} জমা দিয়েছেন",
            )
            val payload = AddContributionSyncPayload(
                tourId = tourId,
                contributionId = contributionId,
                memberId = memberId,
                amountPaisa = amountPaisa,
                timestampMillis = timestampMillis,
                note = cleanNote,
                recordedByUid = sessionUid,
                recordedByName = actorName,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertContribution(entity)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.CONTRIBUTION,
                entityId = contributionId,
                action = SyncAction.ADD_CONTRIBUTION,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
            entity.toDomain()
        }
    }

    suspend fun addExpense(
        tourId: String,
        title: String,
        expenseType: ExpenseType,
        beneficiaryMemberId: String?,
        category: ExpenseCategory,
        amountPaisa: Long,
        timestampMillis: Long = clock(),
        note: String = "",
        createdByName: String? = null,
    ): TourExpense {
        val cleanTitle = title.trim()
        require(cleanTitle.length in 1..120) { "Expense title must be 1..120 chars." }
        require(amountPaisa in 1L..10_000_000_000L) { "Expense amount must be > 0 paisa." }
        require(timestampMillis > 0L) { "Timestamp must be positive." }
        val cleanNote = note.trim().take(300)

        val now = clock()
        val opId = idGenerator("op")
        val expenseId = idGenerator("exp")

        return transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val members = tourBondDao.getMembersForTour(sessionUid, tourId).map { it.toDomain() }
            val normalizedBeneficiary = resolveBeneficiaryOrNull(expenseType, beneficiaryMemberId, members)
            val shares = computeShares(expenseType, normalizedBeneficiary, amountPaisa, timestampMillis, members)
            val actorName = createdByName?.trim()?.takeIf { it.isNotEmpty() } ?: tour.organizerName

            val entity = ExpenseEntity(
                sessionUid = sessionUid,
                id = expenseId,
                tourId = tourId,
                title = cleanTitle,
                expenseType = expenseType.name,
                beneficiaryMemberId = normalizedBeneficiary,
                category = category.name,
                amountPaisa = amountPaisa,
                timestampMillis = timestampMillis,
                note = cleanNote,
                participantSharesJson = TourJsonCodec.encodeShares(shares),
                isEdited = false,
                isDeleted = false,
                createdByUid = sessionUid,
                createdByName = actorName,
                updatedAtMillis = null,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val auditSummary = if (expenseType == ExpenseType.PERSONAL) {
                val targetName = members.first { it.id == normalizedBeneficiary }.name
                "$cleanTitle (${MoneyFormatter.formatTaka(amountPaisa)}) — $targetName-এর ব্যক্তিগত খরচ"
            } else {
                "$cleanTitle (${MoneyFormatter.formatTaka(amountPaisa)}) — ${shares.size} জনে সমান ভাগ"
            }
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = actorName,
                actionType = AuditActionType.EXPENSE_ADDED,
                targetId = expenseId,
                summaryBn = auditSummary,
            )
            val payload = AddExpenseSyncPayload(
                tourId = tourId,
                expenseId = expenseId,
                title = cleanTitle,
                expenseType = expenseType.name,
                beneficiaryMemberId = normalizedBeneficiary,
                category = category.name,
                amountPaisa = amountPaisa,
                timestampMillis = timestampMillis,
                note = cleanNote,
                participantShares = shares.map { PersistedShareDto(it.memberId, it.sharePaisa) },
                createdByUid = sessionUid,
                createdByName = actorName,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertExpense(entity)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.EXPENSE,
                entityId = expenseId,
                action = SyncAction.ADD_EXPENSE,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
            entity.toDomain()
        }
    }

    suspend fun editExpense(
        tourId: String,
        expenseId: String,
        title: String,
        expenseType: ExpenseType,
        beneficiaryMemberId: String?,
        category: ExpenseCategory,
        amountPaisa: Long,
        timestampMillis: Long,
        note: String,
        reason: String,
    ): TourExpense {
        val cleanTitle = title.trim()
        val cleanReason = reason.trim().take(300)
        require(cleanTitle.length in 1..120) { "Expense title must be 1..120 chars." }
        require(amountPaisa in 1L..10_000_000_000L) { "Expense amount must be > 0 paisa." }
        require(timestampMillis > 0L) { "Timestamp must be positive." }
        val cleanNote = note.trim().take(300)

        val now = clock()
        val opId = idGenerator("op")

        return transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val existing = tourBondDao.getExpense(sessionUid, expenseId)
                ?: error("Expense not found: $expenseId")
            require(existing.tourId == tourId) { "Expense does not belong to tour." }
            check(!existing.isDeleted) { "Deleted expenses cannot be edited." }

            val members = tourBondDao.getMembersForTour(sessionUid, tourId).map { it.toDomain() }
            val normalizedBeneficiary = resolveBeneficiaryOrNull(expenseType, beneficiaryMemberId, members)
            val shares = computeShares(expenseType, normalizedBeneficiary, amountPaisa, timestampMillis, members)

            val beforeDesc = "${existing.title} (${MoneyFormatter.formatTaka(existing.amountPaisa)})"
            val afterDesc = "$cleanTitle (${MoneyFormatter.formatTaka(amountPaisa)})"

            val updated = existing.copy(
                title = cleanTitle,
                expenseType = expenseType.name,
                beneficiaryMemberId = normalizedBeneficiary,
                category = category.name,
                amountPaisa = amountPaisa,
                timestampMillis = timestampMillis,
                note = cleanNote,
                participantSharesJson = TourJsonCodec.encodeShares(shares),
                isEdited = true,
                updatedAtMillis = now,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = AuditActionType.EXPENSE_EDITED,
                targetId = expenseId,
                summaryBn = "${existing.title} সম্পাদনা করা হয়েছে",
                beforeValue = beforeDesc,
                afterValue = afterDesc,
                reason = cleanReason.ifBlank { null },
            )
            val payload = EditExpenseSyncPayload(
                tourId = tourId,
                expenseId = expenseId,
                title = cleanTitle,
                expenseType = expenseType.name,
                beneficiaryMemberId = normalizedBeneficiary,
                category = category.name,
                amountPaisa = amountPaisa,
                timestampMillis = timestampMillis,
                note = cleanNote,
                participantShares = shares.map { PersistedShareDto(it.memberId, it.sharePaisa) },
                updatedAtMillis = now,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertExpense(updated)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.EXPENSE,
                entityId = expenseId,
                action = SyncAction.EDIT_EXPENSE,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
            updated.toDomain()
        }
    }

    suspend fun softDeleteExpense(
        tourId: String,
        expenseId: String,
        reason: String,
    ) {
        val cleanReason = reason.trim().take(300)
        val now = clock()
        val opId = idGenerator("op")

        transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val existing = tourBondDao.getExpense(sessionUid, expenseId)
                ?: error("Expense not found: $expenseId")
            require(existing.tourId == tourId) { "Expense does not belong to tour." }
            check(!existing.isDeleted) { "Expense is already deleted." }

            val updated = existing.copy(
                isDeleted = true,
                updatedAtMillis = now,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = tour.organizerName,
                actionType = AuditActionType.EXPENSE_DELETED,
                targetId = expenseId,
                summaryBn = "${existing.title} মুছে ফেলা হয়েছে",
                beforeValue = "${existing.title} (${MoneyFormatter.formatTaka(existing.amountPaisa)})",
                afterValue = "Deleted",
                reason = cleanReason.ifBlank { null },
            )
            val payload = SoftDeleteExpenseSyncPayload(
                tourId = tourId,
                expenseId = expenseId,
                updatedAtMillis = now,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertExpense(updated)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.EXPENSE,
                entityId = expenseId,
                action = SyncAction.SOFT_DELETE_EXPENSE,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
        }
    }

    suspend fun confirmSettlement(
        tourId: String,
        memberId: String,
        direction: SettlementDirection,
        amountPaisa: Long,
        note: String = "",
        confirmedByName: String? = null,
    ): SettlementRecord {
        require(amountPaisa in 1L..10_000_000_000L) { "Settlement amount must be > 0 paisa." }
        val cleanNote = note.trim().take(300)
        val now = clock()
        val opId = idGenerator("op")
        val settlementId = idGenerator("settle")

        return transactionRunner.runInTransaction {
            val tour = requireOrganizerTour(tourId)
            val member = tourBondDao.getMember(sessionUid, memberId)
                ?: error("Member not found: $memberId")
            require(member.tourId == tourId) { "Member does not belong to tour." }

            val domainTour = TourEntityMappers.assembleTours(
                tourEntities = listOf(tour),
                memberEntities = tourBondDao.getMembersForTour(sessionUid, tourId),
                joinRequestEntities = tourBondDao.getJoinRequestsForTour(sessionUid, tourId),
                contributionEntities = tourBondDao.getContributionsForTour(sessionUid, tourId),
                expenseEntities = tourBondDao.getExpensesForTour(sessionUid, tourId),
                settlementEntities = tourBondDao.getSettlementsForTour(sessionUid, tourId),
                auditLogEntities = emptyList(),
            ).first()
            val financials = TourCalculator.calculateTourFinancials(domainTour)
            check(financials.reconcilesExactly) {
                "হিসাবে অসঙ্গতি থাকায় Settlement নিশ্চিত করা যাবে না।"
            }
            val memberSummary = financials.memberSummaries.firstOrNull { it.member.id == memberId }
                ?: error("Member financial summary not found: $memberId")
            val remaining = memberSummary.remainingToSettlePaisa
            check(remaining != 0L) {
                "${member.name}-এর পাওনা/দেনা ইতিমধ্যেই সম্পূর্ণ নিষ্পত্তি হয়ে গেছে।"
            }
            val expectedDirection = if (remaining > 0L) {
                SettlementDirection.REFUND_FROM_FUND
            } else {
                SettlementDirection.COLLECT_TO_FUND
            }
            require(direction == expectedDirection) {
                "Settlement-এর দিক (${direction.name}) সদস্যের অবশিষ্ট ব্যালেন্সের সাথে মিলছে না।"
            }
            val maxSettleable = kotlin.math.abs(remaining)
            require(amountPaisa <= maxSettleable) {
                "পরিশোধের পরিমাণ অবশিষ্ট ${MoneyFormatter.formatTaka(maxSettleable)}-এর বেশি হতে পারবে না।"
            }

            val actorName = confirmedByName?.trim()?.takeIf { it.isNotEmpty() } ?: tour.organizerName

            val entity = SettlementEntity(
                sessionUid = sessionUid,
                id = settlementId,
                tourId = tourId,
                memberId = memberId,
                direction = direction.name,
                amountPaisa = amountPaisa,
                settledAtMillis = now,
                confirmedByUid = sessionUid,
                confirmedByName = actorName,
                note = cleanNote,
                operationId = opId,
                hasPendingLocalChanges = true,
            )
            val verb = if (direction == SettlementDirection.REFUND_FROM_FUND) "ফেরত দেওয়া" else "আদায়"
            val audit = buildAuditLog(
                tourId = tourId,
                opId = opId,
                timestampMillis = now,
                actorName = actorName,
                actionType = AuditActionType.SETTLEMENT_RECORDED,
                targetId = settlementId,
                summaryBn = "${member.name}-এর সাথে ${MoneyFormatter.formatTaka(amountPaisa)} $verb সম্পন্ন হয়েছে",
            )
            val payload = ConfirmSettlementSyncPayload(
                tourId = tourId,
                settlementId = settlementId,
                memberId = memberId,
                direction = direction.name,
                amountPaisa = amountPaisa,
                settledAtMillis = now,
                confirmedByUid = sessionUid,
                confirmedByName = actorName,
                note = cleanNote,
                auditLog = audit.toDto(),
            )

            tourBondDao.upsertSettlement(entity)
            tourBondDao.upsertAuditLog(audit)
            enqueueOp(
                tourId = tourId,
                entityType = SyncEntityType.SETTLEMENT,
                entityId = settlementId,
                action = SyncAction.CONFIRM_SETTLEMENT,
                opId = opId,
                createdAtMillis = now,
                payloadJson = TourJsonCodec.encodePayload(payload),
            )
            entity.toDomain()
        }
    }

    private suspend fun requireOrganizerTour(tourId: String): TourEntity {
        val tour = tourBondDao.getTour(sessionUid, tourId)
            ?: error("Tour not found: $tourId")
        check(tour.organizerUid == sessionUid) {
            "Only the tour organizer can perform this action."
        }
        return tour
    }

    private fun resolveBeneficiaryOrNull(
        expenseType: ExpenseType,
        beneficiaryMemberId: String?,
        members: List<TourMember>,
    ): String? {
        return when (expenseType) {
            ExpenseType.TOUR -> null
            ExpenseType.PERSONAL -> {
                val targetId = beneficiaryMemberId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw IllegalArgumentException("Personal expense requires a beneficiary member.")
                require(members.any { it.id == targetId }) {
                    "Beneficiary member $targetId does not exist in tour."
                }
                targetId
            }
        }
    }

    private fun computeShares(
        expenseType: ExpenseType,
        beneficiaryMemberId: String?,
        amountPaisa: Long,
        timestampMillis: Long,
        members: List<TourMember>,
    ) = when (expenseType) {
        ExpenseType.TOUR -> {
            val activeIds = TourCalculator.activeMembersAt(members, timestampMillis).map { it.id }
            require(activeIds.isNotEmpty()) {
                "No active members exist at expense timestamp $timestampMillis."
            }
            TourCalculator.splitAmountEqually(amountPaisa, activeIds)
        }
        ExpenseType.PERSONAL -> {
            TourCalculator.allocatePersonalExpense(
                amountPaisa = amountPaisa,
                beneficiaryMemberId = requireNotNull(beneficiaryMemberId),
            )
        }
    }.also { computed ->
        check(computed.sumOf { it.sharePaisa } == amountPaisa) {
            "Computed expense shares (${computed.sumOf { it.sharePaisa }}) do not equal expense amount ($amountPaisa)."
        }
    }

    private suspend fun enqueueOp(
        tourId: String,
        entityType: SyncEntityType,
        entityId: String,
        action: SyncAction,
        opId: String,
        createdAtMillis: Long,
        payloadJson: String,
    ) {
        val nextSeq = pendingSyncDao.getMaxSequenceNumber() + 1L
        pendingSyncDao.insertOperation(
            PendingSyncOperationEntity(
                operationId = opId,
                sessionUid = sessionUid,
                tourId = tourId,
                entityType = entityType.name,
                entityId = entityId,
                action = action.name,
                payloadJson = payloadJson,
                createdAtMillis = createdAtMillis,
                sequenceNumber = nextSeq,
                status = SyncOpStatus.PENDING.name,
                retryCount = 0,
                nextRetryAtMillis = 0L,
                lastError = null,
            ),
        )
    }

    private fun buildAuditLog(
        tourId: String,
        opId: String,
        timestampMillis: Long,
        actorName: String,
        actionType: AuditActionType,
        targetId: String?,
        summaryBn: String,
        beforeValue: String? = null,
        afterValue: String? = null,
        reason: String? = null,
    ): AuditLogEntity {
        return AuditLogEntity(
            sessionUid = sessionUid,
            id = opId,
            tourId = tourId,
            timestampMillis = timestampMillis,
            actorUid = sessionUid,
            actorName = actorName,
            actionType = actionType.name,
            targetId = targetId,
            summaryBn = summaryBn.take(500),
            beforeValue = beforeValue?.take(300),
            afterValue = afterValue?.take(300),
            reason = reason?.take(300),
            operationId = opId,
        )
    }

    private fun AuditLogEntity.toDto(): AuditLogPayloadDto {
        return AuditLogPayloadDto(
            logId = id,
            timestampMillis = timestampMillis,
            actorUid = actorUid,
            actorName = actorName,
            actionType = actionType,
            targetId = targetId,
            summaryBn = summaryBn,
            beforeValue = beforeValue,
            afterValue = afterValue,
            reason = reason,
        )
    }
}
