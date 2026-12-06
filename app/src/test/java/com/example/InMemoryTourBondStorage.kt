package com.example

import com.example.data.local.TransactionRunner
import com.example.data.local.dao.PendingSyncDao
import com.example.data.local.dao.TourBondDao
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.ContributionEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.JoinRequestEntity
import com.example.data.local.entity.MemberEntity
import com.example.data.local.entity.PendingSyncOperationEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.TourEntity
import com.example.data.remote.InviteLookupResult
import com.example.data.remote.RemoteExecutionResult
import com.example.data.remote.TourRemoteDataSource
import com.example.data.sync.RemoteTourBundle
import com.example.data.sync.RemoteTourMeta
import com.example.data.sync.SyncAction
import com.example.data.sync.SyncErrorKind
import com.example.data.sync.SyncOpStatus
import com.example.data.sync.TourSnapshotStreamSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class InMemoryRoomBackingStore {
    val tours = LinkedHashMap<Pair<String, String>, TourEntity>()
    val members = LinkedHashMap<Pair<String, String>, MemberEntity>()
    val joinRequests = LinkedHashMap<Pair<String, String>, JoinRequestEntity>()
    val contributions = LinkedHashMap<Pair<String, String>, ContributionEntity>()
    val expenses = LinkedHashMap<Pair<String, String>, ExpenseEntity>()
    val settlements = LinkedHashMap<Pair<String, String>, SettlementEntity>()
    val auditLogs = LinkedHashMap<Pair<String, String>, AuditLogEntity>()
    val pendingOps = LinkedHashMap<String, PendingSyncOperationEntity>()

    private val changeTick = MutableStateFlow(0L)
    val updates: Flow<Long> = changeTick

    fun notifyChanged() {
        changeTick.value++
    }

    data class Snapshot(
        val tours: Map<Pair<String, String>, TourEntity>,
        val members: Map<Pair<String, String>, MemberEntity>,
        val joinRequests: Map<Pair<String, String>, JoinRequestEntity>,
        val contributions: Map<Pair<String, String>, ContributionEntity>,
        val expenses: Map<Pair<String, String>, ExpenseEntity>,
        val settlements: Map<Pair<String, String>, SettlementEntity>,
        val auditLogs: Map<Pair<String, String>, AuditLogEntity>,
        val pendingOps: Map<String, PendingSyncOperationEntity>,
    )

    fun capture(): Snapshot = Snapshot(
        tours = tours.toMap(),
        members = members.toMap(),
        joinRequests = joinRequests.toMap(),
        contributions = contributions.toMap(),
        expenses = expenses.toMap(),
        settlements = settlements.toMap(),
        auditLogs = auditLogs.toMap(),
        pendingOps = pendingOps.toMap(),
    )

    fun restore(snapshot: Snapshot) {
        tours.clear(); tours.putAll(snapshot.tours)
        members.clear(); members.putAll(snapshot.members)
        joinRequests.clear(); joinRequests.putAll(snapshot.joinRequests)
        contributions.clear(); contributions.putAll(snapshot.contributions)
        expenses.clear(); expenses.putAll(snapshot.expenses)
        settlements.clear(); settlements.putAll(snapshot.settlements)
        auditLogs.clear(); auditLogs.putAll(snapshot.auditLogs)
        pendingOps.clear(); pendingOps.putAll(snapshot.pendingOps)
        notifyChanged()
    }
}

class InMemoryTransactionRunner(
    private val store: InMemoryRoomBackingStore,
) : TransactionRunner {
    var throwBeforeCommit: Throwable? = null

    override suspend fun <T> runInTransaction(block: suspend () -> T): T {
        val snap = store.capture()
        return try {
            val result = block()
            throwBeforeCommit?.let { throw it }
            result
        } catch (t: Throwable) {
            store.restore(snap)
            throw t
        }
    }
}

class InMemoryTourBondDao(
    private val store: InMemoryRoomBackingStore,
) : TourBondDao {

    override fun observeTours(sessionUid: String): Flow<List<TourEntity>> =
        store.updates.map {
            store.tours.values
                .filter { it.sessionUid == sessionUid }
                .sortedWith(compareBy<TourEntity> { it.isCompleted }.thenByDescending { it.updatedAtMillis })
        }

    override suspend fun getTour(sessionUid: String, tourId: String): TourEntity? =
        store.tours[sessionUid to tourId]

    override suspend fun getToursForSession(sessionUid: String): List<TourEntity> =
        store.tours.values.filter { it.sessionUid == sessionUid }

    override suspend fun upsertTour(tour: TourEntity) {
        store.tours[tour.sessionUid to tour.id] = tour
        store.notifyChanged()
    }

    override suspend fun upsertTours(tours: List<TourEntity>) {
        tours.forEach { store.tours[it.sessionUid to it.id] = it }
        store.notifyChanged()
    }

    override fun observeAllMembersForSession(sessionUid: String): Flow<List<MemberEntity>> =
        store.updates.map {
            store.members.values.filter { it.sessionUid == sessionUid }.sortedBy { it.joinOrder }
        }

    override suspend fun getMembersForTour(sessionUid: String, tourId: String): List<MemberEntity> =
        store.members.values.filter { it.sessionUid == sessionUid && it.tourId == tourId }.sortedBy { it.joinOrder }

    override suspend fun getMember(sessionUid: String, memberId: String): MemberEntity? =
        store.members[sessionUid to memberId]

    override suspend fun upsertMember(member: MemberEntity) {
        require(store.tours.containsKey(member.sessionUid to member.tourId)) { "FK missing tour" }
        store.members[member.sessionUid to member.id] = member
        store.notifyChanged()
    }

    override suspend fun upsertMembers(members: List<MemberEntity>) {
        members.forEach { upsertMember(it) }
    }

    override fun observeAllJoinRequestsForSession(sessionUid: String): Flow<List<JoinRequestEntity>> =
        store.updates.map {
            store.joinRequests.values.filter { it.sessionUid == sessionUid }.sortedByDescending { it.requestedAtMillis }
        }

    override suspend fun getJoinRequestsForTour(sessionUid: String, tourId: String): List<JoinRequestEntity> =
        store.joinRequests.values.filter { it.sessionUid == sessionUid && it.tourId == tourId }
            .sortedByDescending { it.requestedAtMillis }

    override suspend fun getJoinRequest(sessionUid: String, requestId: String): JoinRequestEntity? =
        store.joinRequests[sessionUid to requestId]

    override suspend fun upsertJoinRequest(request: JoinRequestEntity) {
        require(store.tours.containsKey(request.sessionUid to request.tourId)) { "FK missing tour" }
        store.joinRequests[request.sessionUid to request.id] = request
        store.notifyChanged()
    }

    override suspend fun upsertJoinRequests(requests: List<JoinRequestEntity>) {
        requests.forEach { upsertJoinRequest(it) }
    }

    override fun observeAllContributionsForSession(sessionUid: String): Flow<List<ContributionEntity>> =
        store.updates.map {
            store.contributions.values.filter { it.sessionUid == sessionUid }.sortedByDescending { it.timestampMillis }
        }

    override suspend fun getContributionsForTour(sessionUid: String, tourId: String): List<ContributionEntity> =
        store.contributions.values.filter { it.sessionUid == sessionUid && it.tourId == tourId }
            .sortedByDescending { it.timestampMillis }

    override suspend fun upsertContribution(contribution: ContributionEntity) {
        require(store.tours.containsKey(contribution.sessionUid to contribution.tourId)) { "FK missing tour" }
        require(store.members.containsKey(contribution.sessionUid to contribution.memberId)) { "FK missing member" }
        store.contributions[contribution.sessionUid to contribution.id] = contribution
        store.notifyChanged()
    }

    override suspend fun upsertContributions(contributions: List<ContributionEntity>) {
        contributions.forEach { upsertContribution(it) }
    }

    override fun observeAllExpensesForSession(sessionUid: String): Flow<List<ExpenseEntity>> =
        store.updates.map {
            store.expenses.values.filter { it.sessionUid == sessionUid }.sortedByDescending { it.timestampMillis }
        }

    override suspend fun getExpensesForTour(sessionUid: String, tourId: String): List<ExpenseEntity> =
        store.expenses.values.filter { it.sessionUid == sessionUid && it.tourId == tourId }
            .sortedByDescending { it.timestampMillis }

    override suspend fun getExpense(sessionUid: String, expenseId: String): ExpenseEntity? =
        store.expenses[sessionUid to expenseId]

    override suspend fun upsertExpense(expense: ExpenseEntity) {
        require(store.tours.containsKey(expense.sessionUid to expense.tourId)) { "FK missing tour" }
        if (expense.beneficiaryMemberId != null) {
            require(store.members.containsKey(expense.sessionUid to expense.beneficiaryMemberId)) {
                "FK missing beneficiary member"
            }
        }
        store.expenses[expense.sessionUid to expense.id] = expense
        store.notifyChanged()
    }

    override suspend fun upsertExpenses(expenses: List<ExpenseEntity>) {
        expenses.forEach { upsertExpense(it) }
    }

    override fun observeAllSettlementsForSession(sessionUid: String): Flow<List<SettlementEntity>> =
        store.updates.map {
            store.settlements.values.filter { it.sessionUid == sessionUid }.sortedByDescending { it.settledAtMillis }
        }

    override suspend fun getSettlementsForTour(sessionUid: String, tourId: String): List<SettlementEntity> =
        store.settlements.values.filter { it.sessionUid == sessionUid && it.tourId == tourId }
            .sortedByDescending { it.settledAtMillis }

    override suspend fun upsertSettlement(settlement: SettlementEntity) {
        require(store.tours.containsKey(settlement.sessionUid to settlement.tourId)) { "FK missing tour" }
        require(store.members.containsKey(settlement.sessionUid to settlement.memberId)) { "FK missing member" }
        store.settlements[settlement.sessionUid to settlement.id] = settlement
        store.notifyChanged()
    }

    override suspend fun upsertSettlements(settlements: List<SettlementEntity>) {
        settlements.forEach { upsertSettlement(it) }
    }

    override fun observeAllAuditLogsForSession(sessionUid: String): Flow<List<AuditLogEntity>> =
        store.updates.map {
            store.auditLogs.values.filter { it.sessionUid == sessionUid }.sortedByDescending { it.timestampMillis }
        }

    override suspend fun getAuditLogsForTour(sessionUid: String, tourId: String): List<AuditLogEntity> =
        store.auditLogs.values.filter { it.sessionUid == sessionUid && it.tourId == tourId }
            .sortedByDescending { it.timestampMillis }

    override suspend fun upsertAuditLog(log: AuditLogEntity) {
        require(store.tours.containsKey(log.sessionUid to log.tourId)) { "FK missing tour" }
        store.auditLogs[log.sessionUid to log.id] = log
        store.notifyChanged()
    }

    override suspend fun upsertAuditLogs(logs: List<AuditLogEntity>) {
        logs.forEach { upsertAuditLog(it) }
    }

    override suspend fun clearSyncedToursForSession(sessionUid: String) {
        val protectedTourIds = store.pendingOps.values
            .filter { it.sessionUid == sessionUid && it.status != SyncOpStatus.SYNCED.name }
            .map { it.tourId }
            .toSet()
        val toDelete = store.tours.keys
            .filter { (uid, tourId) -> uid == sessionUid && tourId !in protectedTourIds }
        toDelete.forEach { (_, tourId) -> deleteTourForSession(sessionUid, tourId) }
    }

    override suspend fun deleteTourForSession(sessionUid: String, tourId: String) {
        store.tours.remove(sessionUid to tourId)
        store.contributions.keys.removeAll { (uid, id) -> uid == sessionUid && store.contributions[uid to id]?.tourId == tourId }
        store.expenses.keys.removeAll { (uid, id) -> uid == sessionUid && store.expenses[uid to id]?.tourId == tourId }
        store.settlements.keys.removeAll { (uid, id) -> uid == sessionUid && store.settlements[uid to id]?.tourId == tourId }
        store.joinRequests.keys.removeAll { (uid, id) -> uid == sessionUid && store.joinRequests[uid to id]?.tourId == tourId }
        store.members.keys.removeAll { (uid, id) -> uid == sessionUid && store.members[uid to id]?.tourId == tourId }
        store.auditLogs.keys.removeAll { (uid, id) -> uid == sessionUid && store.auditLogs[uid to id]?.tourId == tourId }
        store.notifyChanged()
    }

    override suspend fun markTourPendingFlag(sessionUid: String, tourId: String, pending: Boolean) {
        store.tours[sessionUid to tourId]?.let { store.tours[sessionUid to tourId] = it.copy(hasPendingLocalChanges = pending) }
        store.notifyChanged()
    }

    override suspend fun markMemberPendingFlag(sessionUid: String, memberId: String, pending: Boolean) {
        store.members[sessionUid to memberId]?.let { store.members[sessionUid to memberId] = it.copy(hasPendingLocalChanges = pending) }
        store.notifyChanged()
    }

    override suspend fun markJoinRequestPendingFlag(sessionUid: String, requestId: String, pending: Boolean) {
        store.joinRequests[sessionUid to requestId]?.let { store.joinRequests[sessionUid to requestId] = it.copy(hasPendingLocalChanges = pending) }
        store.notifyChanged()
    }

    override suspend fun markContributionPendingFlag(sessionUid: String, contributionId: String, pending: Boolean) {
        store.contributions[sessionUid to contributionId]?.let { store.contributions[sessionUid to contributionId] = it.copy(hasPendingLocalChanges = pending) }
        store.notifyChanged()
    }

    override suspend fun markExpensePendingFlag(sessionUid: String, expenseId: String, pending: Boolean) {
        store.expenses[sessionUid to expenseId]?.let { store.expenses[sessionUid to expenseId] = it.copy(hasPendingLocalChanges = pending) }
        store.notifyChanged()
    }

    override suspend fun markSettlementPendingFlag(sessionUid: String, settlementId: String, pending: Boolean) {
        store.settlements[sessionUid to settlementId]?.let { store.settlements[sessionUid to settlementId] = it.copy(hasPendingLocalChanges = pending) }
        store.notifyChanged()
    }
}

class InMemoryPendingSyncDao(
    private val store: InMemoryRoomBackingStore,
) : PendingSyncDao {

    override fun observePendingOperations(sessionUid: String): Flow<List<PendingSyncOperationEntity>> =
        store.updates.map {
            store.pendingOps.values
                .filter { it.sessionUid == sessionUid && it.status != SyncOpStatus.SYNCED.name }
                .sortedBy { it.sequenceNumber }
        }

    override suspend fun getRunnableOperations(sessionUid: String, nowMillis: Long): List<PendingSyncOperationEntity> =
        store.pendingOps.values
            .filter {
                it.sessionUid == sessionUid &&
                    it.status in setOf("PENDING", "FAILED_RETRYABLE", "IN_PROGRESS") &&
                    it.nextRetryAtMillis <= nowMillis
            }
            .sortedBy { it.sequenceNumber }

    override suspend fun getAllUnsyncedOperations(sessionUid: String): List<PendingSyncOperationEntity> =
        store.pendingOps.values
            .filter { it.sessionUid == sessionUid && it.status != SyncOpStatus.SYNCED.name }
            .sortedBy { it.sequenceNumber }

    override suspend fun countUnsyncedForEntity(
        sessionUid: String,
        tourId: String,
        entityType: String,
        entityId: String,
    ): Int = store.pendingOps.values.count {
        it.sessionUid == sessionUid &&
            it.tourId == tourId &&
            it.entityType == entityType &&
            it.entityId == entityId &&
            it.status != SyncOpStatus.SYNCED.name
    }

    override suspend fun countUnsyncedTourLevelOps(sessionUid: String, tourId: String): Int =
        store.pendingOps.values.count {
            it.sessionUid == sessionUid &&
                it.tourId == tourId &&
                it.entityType == "TOUR" &&
                it.status != SyncOpStatus.SYNCED.name
        }

    override suspend fun getMaxSequenceNumber(): Long =
        store.pendingOps.values.maxOfOrNull { it.sequenceNumber } ?: 0L

    override suspend fun insertOperation(operation: PendingSyncOperationEntity) {
        require(!store.pendingOps.containsKey(operation.operationId)) { "Duplicate operationId" }
        store.pendingOps[operation.operationId] = operation
        store.notifyChanged()
    }

    override suspend fun updateOperationState(
        operationId: String,
        status: String,
        retryCount: Int,
        nextRetryAtMillis: Long,
        lastError: String?,
    ) {
        val current = store.pendingOps[operationId] ?: return
        store.pendingOps[operationId] = current.copy(
            status = status,
            retryCount = retryCount,
            nextRetryAtMillis = nextRetryAtMillis,
            lastError = lastError,
        )
        store.notifyChanged()
    }

    override suspend fun getOperation(operationId: String): PendingSyncOperationEntity? =
        store.pendingOps[operationId]

    override suspend fun resetOperationForManualRetry(operationId: String) {
        val current = store.pendingOps[operationId] ?: return
        if (current.status in setOf("FAILED_RETRYABLE", "FAILED_PERMISSION", "FAILED_AUTH", "FAILED_CONFLICT")) {
            store.pendingOps[operationId] = current.copy(
                status = "PENDING",
                nextRetryAtMillis = 0L,
                lastError = null,
            )
            store.notifyChanged()
        }
    }

    override suspend fun retryAllFailedOperations(sessionUid: String) {
        store.pendingOps.values
            .filter {
                it.sessionUid == sessionUid &&
                    it.status in setOf("FAILED_RETRYABLE", "FAILED_PERMISSION", "FAILED_AUTH", "FAILED_CONFLICT")
            }
            .forEach { op ->
                store.pendingOps[op.operationId] = op.copy(
                    status = "PENDING",
                    nextRetryAtMillis = 0L,
                    lastError = null,
                )
            }
        store.notifyChanged()
    }

    override suspend fun recoverInterruptedOrAuthBlockedOperations(sessionUid: String) {
        store.pendingOps.values
            .filter { it.sessionUid == sessionUid && it.status in setOf("IN_PROGRESS", "FAILED_AUTH") }
            .forEach { op ->
                store.pendingOps[op.operationId] = op.copy(
                    status = "PENDING",
                    nextRetryAtMillis = 0L,
                )
            }
        store.notifyChanged()
    }
}

class FakeTourRemoteDataSource : TourRemoteDataSource {
    var authenticatedUid: String? = null
    val appliedOperationIds = linkedSetOf<String>()
    val appliedActionLog = mutableListOf<String>()
    val actionOverrides = mutableMapOf<String, RemoteExecutionResult>()
    var nextOperationResult: RemoteExecutionResult? = null

    override fun currentAuthenticatedUid(): String? = authenticatedUid

    override suspend fun executeOperation(
        sessionUid: String,
        operation: PendingSyncOperationEntity,
    ): RemoteExecutionResult {
        val uid = authenticatedUid
        if (uid == null || uid != sessionUid) {
            return RemoteExecutionResult.Failed(SyncErrorKind.AUTH_EXPIRED, "Session unauthenticated")
        }
        if (operation.operationId in appliedOperationIds) {
            return RemoteExecutionResult.AlreadyApplied
        }
        actionOverrides[operation.action]?.let { override ->
            return override
        }
        nextOperationResult?.let {
            nextOperationResult = null
            return it
        }
        appliedOperationIds += operation.operationId
        appliedActionLog += "${operation.operationId}:${operation.action}"
        return RemoteExecutionResult.Applied
    }

    override suspend fun lookupInvite(inviteCode: String): Result<InviteLookupResult?> = Result.success(null)

    override suspend fun submitJoinRequest(
        tourId: String,
        inviteCode: String,
        organizerUid: String,
        requesterName: String,
        requesterEmail: String?,
        requestedAtMillis: Long,
    ): Result<String> = Result.success("req_test")
}

class FakeTourSnapshotStreamSource : TourSnapshotStreamSource {
    val bundles = MutableStateFlow<List<RemoteTourBundle>>(emptyList())

    override fun observeUserTours(sessionUid: String): Flow<List<RemoteTourMeta>> =
        bundles.map { list -> list.filter { sessionUid in it.tour.memberUids }.map { it.tour } }

    override fun observeTourBundle(sessionUid: String, tour: RemoteTourMeta): Flow<RemoteTourBundle> =
        bundles.map { list -> list.first { it.tour.id == tour.id } }
}
