package com.example.data.sync

import com.example.data.local.json.PersistedShareDto
import com.example.data.remote.FirestoreErrorHandler
import com.example.data.remote.OperationType
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

interface TourSnapshotStreamSource {
    fun observeUserTours(sessionUid: String): Flow<List<RemoteTourMeta>>
    fun observeTourBundle(sessionUid: String, tour: RemoteTourMeta): Flow<RemoteTourBundle>
}

class FirestoreTourSnapshotStreamSource(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : TourSnapshotStreamSource {

    override fun observeUserTours(sessionUid: String): Flow<List<RemoteTourMeta>> = callbackFlow {
        val currentUser = auth.currentUser
        if (currentUser == null || currentUser.uid != sessionUid) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }

        val registration = firestore.collection("tours")
            .whereArrayContains("memberUids", sessionUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    FirestoreErrorHandler.handleFirestoreError(
                        error = error,
                        operationType = OperationType.LIST,
                        path = "tours?memberUids=$sessionUid",
                        authUid = currentUser.uid,
                        providerId = currentUser.providerId,
                    )
                    close(error)
                    return@addSnapshotListener
                }
                val docs = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    mapTourDoc(doc)
                }
                trySend(docs)
            }

        awaitClose {
            registration.remove()
        }
    }

    override fun observeTourBundle(
        sessionUid: String,
        tour: RemoteTourMeta,
    ): Flow<RemoteTourBundle> {
        val currentUser = auth.currentUser
        if (currentUser == null || currentUser.uid != sessionUid || sessionUid !in tour.memberUids) {
            return flowOf(RemoteTourBundle(tour = tour))
        }
        val tourRef = firestore.collection("tours").document(tour.id)

        // Match firestore.rules list constraints on joinRequests statically:
        val joinRequestsQuery: Query = if (tour.organizerUid == sessionUid) {
            tourRef.collection("joinRequests").whereEqualTo("organizerUid", sessionUid)
        } else {
            tourRef.collection("joinRequests").whereEqualTo("uid", sessionUid)
        }

        val membersFlow = querySnapshotFlow(tourRef.collection("members"), "tours/${tour.id}/members", sessionUid) { doc ->
            mapMemberDoc(tour.id, doc)
        }
        val requestsFlow = querySnapshotFlow(joinRequestsQuery, "tours/${tour.id}/joinRequests", sessionUid) { doc ->
            mapJoinRequestDoc(tour.id, doc)
        }
        val contribsFlow = querySnapshotFlow(tourRef.collection("contributions"), "tours/${tour.id}/contributions", sessionUid) { doc ->
            mapContributionDoc(tour.id, doc)
        }
        val expensesFlow = querySnapshotFlow(tourRef.collection("expenses"), "tours/${tour.id}/expenses", sessionUid) { doc ->
            mapExpenseDoc(tour.id, doc)
        }
        val settlementsFlow = querySnapshotFlow(tourRef.collection("settlements"), "tours/${tour.id}/settlements", sessionUid) { doc ->
            mapSettlementDoc(tour.id, doc)
        }
        val auditFlow = querySnapshotFlow(tourRef.collection("auditLogs"), "tours/${tour.id}/auditLogs", sessionUid) { doc ->
            mapAuditLogDoc(tour.id, doc)
        }

        val firstGroup = combine(membersFlow, requestsFlow, contribsFlow) { m, r, c -> Triple(m, r, c) }
        val secondGroup = combine(expensesFlow, settlementsFlow, auditFlow) { e, s, a -> Triple(e, s, a) }

        return combine(firstGroup, secondGroup) { first, second ->
            RemoteTourBundle(
                tour = tour,
                members = first.first,
                joinRequests = first.second,
                contributions = first.third,
                expenses = second.first,
                settlements = second.second,
                auditLogs = second.third,
            )
        }
    }

    private fun <T> querySnapshotFlow(
        query: Query,
        path: String,
        sessionUid: String,
        mapper: (DocumentSnapshot) -> T?,
    ): Flow<List<T>> = callbackFlow {
        val reg: ListenerRegistration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                FirestoreErrorHandler.handleFirestoreError(
                    error = error,
                    operationType = OperationType.LIST,
                    path = path,
                    authUid = sessionUid,
                    providerId = auth.currentUser?.providerId,
                )
                close(error)
                return@addSnapshotListener
            }
            val mapped = snapshot?.documents.orEmpty().mapNotNull(mapper)
            trySend(mapped)
        }
        awaitClose {
            reg.remove()
        }
    }

    private fun mapTourDoc(doc: DocumentSnapshot): RemoteTourMeta? {
        if (!doc.exists()) return null
        @Suppress("UNCHECKED_CAST")
        val memberUids = (doc.get("memberUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        @Suppress("UNCHECKED_CAST")
        val uidToMemberId = (doc.get("uidToMemberId") as? Map<*, *>)
            ?.mapNotNull { (k, v) ->
                val key = k as? String
                val value = v as? String
                if (key != null && value != null) key to value else null
            }?.toMap().orEmpty()
        val updatedAtMillis = doc.getTimestamp("updatedAt", ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: 0L
        return RemoteTourMeta(
            id = doc.id,
            name = doc.getString("name").orEmpty(),
            destination = doc.getString("destination").orEmpty(),
            dateRangeLabel = doc.getString("dateRangeLabel").orEmpty(),
            inviteCode = doc.getString("inviteCode").orEmpty(),
            organizerUid = doc.getString("organizerUid").orEmpty(),
            organizerName = doc.getString("organizerName").orEmpty(),
            memberUids = memberUids,
            uidToMemberId = uidToMemberId,
            completed = doc.getBoolean("completed") == true,
            membersLocked = doc.getBoolean("membersLocked") == true,
            lastOperationId = doc.getString("lastOperationId").orEmpty(),
            updatedAtMillis = updatedAtMillis,
        )
    }

    private fun mapMemberDoc(tourId: String, doc: DocumentSnapshot): RemoteMember? {
        if (!doc.exists()) return null
        return RemoteMember(
            id = doc.id,
            tourId = tourId,
            uid = doc.getString("uid")?.takeIf { it.isNotBlank() },
            name = doc.getString("name").orEmpty(),
            role = doc.getString("role") ?: "MEMBER",
            status = doc.getString("status") ?: "ACTIVE",
            joinedAtMillis = doc.getLong("joinedAtMillis") ?: 0L,
            deactivatedAtMillis = doc.getLong("deactivatedAtMillis"),
            joinOrder = (doc.getLong("joinOrder") ?: 1L).toInt(),
            linkedAtMillis = doc.getLong("linkedAtMillis"),
            linkedRequestId = doc.getString("linkedRequestId"),
            operationId = doc.getString("operationId").orEmpty(),
        )
    }

    private fun mapJoinRequestDoc(tourId: String, doc: DocumentSnapshot): RemoteJoinRequest? {
        if (!doc.exists()) return null
        return RemoteJoinRequest(
            id = doc.id,
            tourId = tourId,
            uid = doc.getString("uid").orEmpty(),
            name = doc.getString("name").orEmpty(),
            email = doc.getString("email"),
            inviteCode = doc.getString("inviteCode").orEmpty(),
            organizerUid = doc.getString("organizerUid").orEmpty(),
            requestedAtMillis = doc.getLong("requestedAtMillis") ?: 0L,
            status = doc.getString("status") ?: "PENDING",
            approvedMemberId = doc.getString("approvedMemberId"),
            resolvedByUid = doc.getString("resolvedByUid"),
            resolvedAtMillis = doc.getLong("resolvedAtMillis"),
        )
    }

    private fun mapContributionDoc(tourId: String, doc: DocumentSnapshot): RemoteContribution? {
        if (!doc.exists()) return null
        return RemoteContribution(
            id = doc.id,
            tourId = tourId,
            memberId = doc.getString("memberId").orEmpty(),
            amountPaisa = doc.getLong("amountPaisa") ?: 0L,
            timestampMillis = doc.getLong("timestampMillis") ?: 0L,
            note = doc.getString("note").orEmpty(),
            recordedByUid = doc.getString("recordedByUid").orEmpty(),
            recordedByName = doc.getString("recordedByName").orEmpty(),
            operationId = doc.getString("operationId").orEmpty(),
        )
    }

    private fun mapExpenseDoc(tourId: String, doc: DocumentSnapshot): RemoteExpense? {
        if (!doc.exists()) return null
        @Suppress("UNCHECKED_CAST")
        val rawShares = doc.get("participantShares") as? List<*>
        val shares = rawShares.orEmpty().mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val memberId = map["memberId"] as? String ?: return@mapNotNull null
            val sharePaisa = (map["sharePaisa"] as? Number)?.toLong() ?: return@mapNotNull null
            PersistedShareDto(memberId = memberId, sharePaisa = sharePaisa)
        }
        return RemoteExpense(
            id = doc.id,
            tourId = tourId,
            title = doc.getString("title").orEmpty(),
            expenseType = doc.getString("expenseType") ?: "TOUR",
            beneficiaryMemberId = doc.getString("beneficiaryMemberId")?.takeIf { it.isNotBlank() },
            category = doc.getString("category") ?: "OTHER",
            amountPaisa = doc.getLong("amountPaisa") ?: 0L,
            timestampMillis = doc.getLong("timestampMillis") ?: 0L,
            note = doc.getString("note").orEmpty(),
            participantShares = shares,
            edited = doc.getBoolean("edited") == true,
            deleted = doc.getBoolean("deleted") == true,
            createdByUid = doc.getString("createdByUid").orEmpty(),
            createdByName = doc.getString("createdByName").orEmpty(),
            updatedAtMillis = doc.getLong("updatedAtMillis"),
            operationId = doc.getString("operationId").orEmpty(),
        )
    }

    private fun mapSettlementDoc(tourId: String, doc: DocumentSnapshot): RemoteSettlement? {
        if (!doc.exists()) return null
        return RemoteSettlement(
            id = doc.id,
            tourId = tourId,
            memberId = doc.getString("memberId").orEmpty(),
            direction = doc.getString("direction") ?: "REFUND_FROM_FUND",
            amountPaisa = doc.getLong("amountPaisa") ?: 0L,
            settledAtMillis = doc.getLong("settledAtMillis") ?: 0L,
            confirmedByUid = doc.getString("confirmedByUid").orEmpty(),
            confirmedByName = doc.getString("confirmedByName").orEmpty(),
            note = doc.getString("note").orEmpty(),
            operationId = doc.getString("operationId").orEmpty(),
        )
    }

    private fun mapAuditLogDoc(tourId: String, doc: DocumentSnapshot): RemoteAuditLog? {
        if (!doc.exists()) return null
        return RemoteAuditLog(
            id = doc.id,
            tourId = tourId,
            timestampMillis = doc.getLong("timestampMillis") ?: 0L,
            actorUid = doc.getString("actorUid").orEmpty(),
            actorName = doc.getString("actorName").orEmpty(),
            actionType = doc.getString("actionType").orEmpty(),
            targetId = doc.getString("targetId"),
            summaryBn = doc.getString("summaryBn").orEmpty(),
            beforeValue = doc.getString("beforeValue"),
            afterValue = doc.getString("afterValue"),
            reason = doc.getString("reason"),
            operationId = doc.getString("operationId").orEmpty(),
        )
    }
}

/**
 * Coordinates live user-scoped Firestore snapshot collection into [TourSnapshotMerger]
 * and cleanly surfaces conflicts or listener errors without ever breaking cancellation or sign-out.
 */
class TourRemoteSnapshotSyncer(
    private val sessionUid: String,
    private val streamSource: TourSnapshotStreamSource,
    private val snapshotMerger: TourSnapshotMerger,
) {
    private val _recentConflicts = MutableStateFlow<List<SnapshotConflictDetail>>(emptyList())
    val recentConflicts: StateFlow<List<SnapshotConflictDetail>> = _recentConflicts.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _isInitialSyncComplete = MutableStateFlow(false)
    val isInitialSyncComplete: StateFlow<Boolean> = _isInitialSyncComplete.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun collectUntilCancelled() {
        streamSource.observeUserTours(sessionUid)
            .flatMapLatest { tours ->
                if (tours.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(tours.map { tour -> streamSource.observeTourBundle(sessionUid, tour) }) { bundles ->
                        bundles.toList()
                    }
                }
            }
            .catch { throwable ->
                if (throwable is CancellationException) throw throwable
                _lastSyncError.value = throwable.message ?: "Snapshot sync failed."
                _isInitialSyncComplete.value = true
                if (throwable is FirebaseFirestoreException) {
                    FirestoreErrorHandler.handleFirestoreError(
                        error = throwable,
                        operationType = OperationType.LIST,
                        path = "tours",
                        authUid = sessionUid,
                    )
                }
            }
            .collect { bundles ->
                val collectedConflicts = mutableListOf<SnapshotConflictDetail>()
                for (bundle in bundles) {
                    val outcome = snapshotMerger.mergeTourBundle(bundle)
                    collectedConflicts += outcome.conflicts
                }
                _recentConflicts.value = collectedConflicts
                _lastSyncError.value = null
                _isInitialSyncComplete.value = true
            }
    }
}
