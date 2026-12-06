package com.example.data.remote

import com.example.data.local.entity.PendingSyncOperationEntity
import com.example.data.local.json.AddContributionSyncPayload
import com.example.data.local.json.AddExpenseSyncPayload
import com.example.data.local.json.AddManualMemberSyncPayload
import com.example.data.local.json.ApproveNewMemberSyncPayload
import com.example.data.local.json.ConfirmSettlementSyncPayload
import com.example.data.local.json.CreateTourSyncPayload
import com.example.data.local.json.DeactivateMemberSyncPayload
import com.example.data.local.json.EditExpenseSyncPayload
import com.example.data.local.json.LinkMemberUidSyncPayload
import com.example.data.local.json.RejectJoinRequestSyncPayload
import com.example.data.local.json.SoftDeleteExpenseSyncPayload
import com.example.data.local.json.ToggleCompletedSyncPayload
import com.example.data.local.json.ToggleLockSyncPayload
import com.example.data.local.json.TourJsonCodec
import com.example.data.repository.InviteCodeGenerator
import com.example.data.sync.SyncAction
import com.example.data.sync.SyncErrorKind
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.WriteBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

sealed interface RemoteExecutionResult {
    data object Applied : RemoteExecutionResult
    data object AlreadyApplied : RemoteExecutionResult
    data class Failed(
        val errorKind: SyncErrorKind,
        val message: String,
    ) : RemoteExecutionResult
}

data class InviteLookupResult(
    val tourId: String,
    val organizerUid: String,
    val active: Boolean,
)

interface TourRemoteDataSource {
    fun currentAuthenticatedUid(): String?
    suspend fun executeOperation(
        sessionUid: String,
        operation: PendingSyncOperationEntity,
    ): RemoteExecutionResult

    suspend fun lookupInvite(inviteCode: String): Result<InviteLookupResult?>

    suspend fun submitJoinRequest(
        tourId: String,
        inviteCode: String,
        organizerUid: String,
        requesterName: String,
        requesterEmail: String?,
        requestedAtMillis: Long,
    ): Result<String>
}

class FirestoreTourRemoteDataSource(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : TourRemoteDataSource {

    override fun currentAuthenticatedUid(): String? = auth.currentUser?.uid

    override suspend fun executeOperation(
        sessionUid: String,
        operation: PendingSyncOperationEntity,
    ): RemoteExecutionResult {
        val currentUser = auth.currentUser
        val currentUid = currentUser?.uid
        if (currentUid == null || currentUid != sessionUid) {
            return RemoteExecutionResult.Failed(
                errorKind = SyncErrorKind.AUTH_EXPIRED,
                message = "Signed-in session mismatch or expired.",
            )
        }

        val tourId = operation.tourId
        val opId = operation.operationId
        val tourRef = firestore.collection("tours").document(tourId)
        val appliedOpRef = tourRef.collection("appliedOperations").document(opId)

        return try {
            // Idempotency guard: if operationId already exists on server, treat as AlreadyApplied.
            val appliedSnap = appliedOpRef.get().await()
            if (appliedSnap.exists()) {
                return RemoteExecutionResult.AlreadyApplied
            }

            val action = SyncAction.valueOf(operation.action)
            val batch = firestore.batch()
            prepareBatch(batch, action, operation, sessionUid)
            batch.commit().await()
            RemoteExecutionResult.Applied
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val info = FirestoreErrorHandler.handleFirestoreError(
                error = e,
                operationType = OperationType.WRITE,
                path = "tours/$tourId/${operation.entityType}/${operation.entityId}",
                authUid = currentUid,
                providerId = currentUser.providerId,
            )
            RemoteExecutionResult.Failed(
                errorKind = info.errorKind,
                message = info.error,
            )
        }
    }

    private suspend fun prepareBatch(
        batch: WriteBatch,
        action: SyncAction,
        op: PendingSyncOperationEntity,
        sessionUid: String,
    ) {
        val tourRef = firestore.collection("tours").document(op.tourId)
        val opId = op.operationId
        val appliedRef = tourRef.collection("appliedOperations").document(opId)
        val auditRef = tourRef.collection("auditLogs").document(opId)

        when (action) {
            SyncAction.CREATE_TOUR -> {
                val payload = requirePayload<CreateTourSyncPayload>(op.payloadJson)
                val inviteRef = firestore.collection("tourInvites").document(payload.inviteCode)
                val memberRef = tourRef.collection("members").document(payload.organizerMemberId)
                batch.set(inviteRef, TourFirestoreDocumentBuilder.inviteCreateMap(payload))
                batch.set(tourRef, TourFirestoreDocumentBuilder.tourCreateMap(payload, opId))
                batch.set(memberRef, TourFirestoreDocumentBuilder.organizerMemberCreateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.ADD_MANUAL_MEMBER -> {
                val payload = requirePayload<AddManualMemberSyncPayload>(op.payloadJson)
                val memberRef = tourRef.collection("members").document(payload.memberId)
                batch.set(memberRef, TourFirestoreDocumentBuilder.manualMemberCreateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.LINK_MEMBER_UID -> {
                val payload = requirePayload<LinkMemberUidSyncPayload>(op.payloadJson)
                val tourSnap = tourRef.get().await()
                if (!tourSnap.exists()) throw IllegalStateException("Remote tour ${op.tourId} missing.")
                @Suppress("UNCHECKED_CAST")
                val serverUids = (tourSnap.get("memberUids") as? List<String>).orEmpty()
                @Suppress("UNCHECKED_CAST")
                val serverMap = (tourSnap.get("uidToMemberId") as? Map<String, String>).orEmpty()
                if (payload.targetUid in serverUids || payload.targetUid in serverMap) {
                    throw IllegalStateException("UID ${payload.targetUid} is already linked on server.")
                }
                val nextUids = serverUids + payload.targetUid
                val nextMap = serverMap + (payload.targetUid to payload.memberId)

                val memberRef = tourRef.collection("members").document(payload.memberId)
                val requestRef = tourRef.collection("joinRequests").document(payload.requestId)
                batch.update(
                    tourRef,
                    TourFirestoreDocumentBuilder.grantMembershipTourUpdateMap(nextUids, nextMap, opId),
                )
                batch.update(memberRef, TourFirestoreDocumentBuilder.linkMemberUpdateMap(payload, opId))
                batch.update(
                    requestRef,
                    TourFirestoreDocumentBuilder.approveJoinRequestUpdateMap(
                        approvedMemberId = payload.memberId,
                        resolvedByUid = payload.resolvedByUid,
                        resolvedAtMillis = payload.linkedAtMillis,
                    ),
                )
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.APPROVE_NEW_MEMBER -> {
                val payload = requirePayload<ApproveNewMemberSyncPayload>(op.payloadJson)
                val tourSnap = tourRef.get().await()
                if (!tourSnap.exists()) throw IllegalStateException("Remote tour ${op.tourId} missing.")
                @Suppress("UNCHECKED_CAST")
                val serverUids = (tourSnap.get("memberUids") as? List<String>).orEmpty()
                @Suppress("UNCHECKED_CAST")
                val serverMap = (tourSnap.get("uidToMemberId") as? Map<String, String>).orEmpty()
                if (payload.targetUid in serverUids || payload.targetUid in serverMap) {
                    throw IllegalStateException("UID ${payload.targetUid} is already a member on server.")
                }
                val nextUids = serverUids + payload.targetUid
                val nextMap = serverMap + (payload.targetUid to payload.memberId)

                val memberRef = tourRef.collection("members").document(payload.memberId)
                val requestRef = tourRef.collection("joinRequests").document(payload.requestId)
                batch.update(
                    tourRef,
                    TourFirestoreDocumentBuilder.grantMembershipTourUpdateMap(nextUids, nextMap, opId),
                )
                batch.set(memberRef, TourFirestoreDocumentBuilder.approvedNewMemberCreateMap(payload, opId))
                batch.update(
                    requestRef,
                    TourFirestoreDocumentBuilder.approveJoinRequestUpdateMap(
                        approvedMemberId = payload.memberId,
                        resolvedByUid = payload.resolvedByUid,
                        resolvedAtMillis = payload.linkedAtMillis,
                    ),
                )
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.REJECT_JOIN_REQUEST -> {
                val payload = requirePayload<RejectJoinRequestSyncPayload>(op.payloadJson)
                val requestRef = tourRef.collection("joinRequests").document(payload.requestId)
                batch.update(requestRef, TourFirestoreDocumentBuilder.rejectJoinRequestUpdateMap(payload))
            }

            SyncAction.DEACTIVATE_MEMBER -> {
                val payload = requirePayload<DeactivateMemberSyncPayload>(op.payloadJson)
                val memberRef = tourRef.collection("members").document(payload.memberId)
                batch.update(memberRef, TourFirestoreDocumentBuilder.deactivateMemberUpdateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.TOGGLE_MEMBERS_LOCK -> {
                val payload = requirePayload<ToggleLockSyncPayload>(op.payloadJson)
                batch.update(tourRef, TourFirestoreDocumentBuilder.toggleLockUpdateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.TOGGLE_TOUR_COMPLETED -> {
                val payload = requirePayload<ToggleCompletedSyncPayload>(op.payloadJson)
                batch.update(tourRef, TourFirestoreDocumentBuilder.toggleCompletedUpdateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.ADD_CONTRIBUTION -> {
                val payload = requirePayload<AddContributionSyncPayload>(op.payloadJson)
                val docRef = tourRef.collection("contributions").document(payload.contributionId)
                batch.set(docRef, TourFirestoreDocumentBuilder.contributionCreateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.ADD_EXPENSE -> {
                val payload = requirePayload<AddExpenseSyncPayload>(op.payloadJson)
                val docRef = tourRef.collection("expenses").document(payload.expenseId)
                batch.set(docRef, TourFirestoreDocumentBuilder.expenseCreateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.EDIT_EXPENSE -> {
                val payload = requirePayload<EditExpenseSyncPayload>(op.payloadJson)
                val docRef = tourRef.collection("expenses").document(payload.expenseId)
                batch.update(docRef, TourFirestoreDocumentBuilder.expenseEditUpdateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.SOFT_DELETE_EXPENSE -> {
                val payload = requirePayload<SoftDeleteExpenseSyncPayload>(op.payloadJson)
                val docRef = tourRef.collection("expenses").document(payload.expenseId)
                batch.update(docRef, TourFirestoreDocumentBuilder.expenseSoftDeleteUpdateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }

            SyncAction.CONFIRM_SETTLEMENT -> {
                val payload = requirePayload<ConfirmSettlementSyncPayload>(op.payloadJson)
                val docRef = tourRef.collection("settlements").document(payload.settlementId)
                batch.set(docRef, TourFirestoreDocumentBuilder.settlementCreateMap(payload, opId))
                batch.set(auditRef, TourFirestoreDocumentBuilder.auditLogCreateMap(payload.auditLog, opId))
            }
        }

        batch.set(
            appliedRef,
            TourFirestoreDocumentBuilder.appliedOperationCreateMap(
                opId = opId,
                entityType = op.entityType,
                entityId = op.entityId,
                action = op.action,
                actorUid = sessionUid,
            ),
        )
    }

    override suspend fun lookupInvite(inviteCode: String): Result<InviteLookupResult?> {
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("User must be signed in to look up invite."))
        val normalized = inviteCode.trim().uppercase()
        if (!InviteCodeGenerator.isValidInviteCode(normalized)) {
            return Result.failure(IllegalArgumentException("Invalid invite code format."))
        }
        val path = "tourInvites/$normalized"
        return try {
            val snap = firestore.document(path).get().await()
            if (!snap.exists()) {
                Result.success(null)
            } else {
                val tourId = snap.getString("tourId").orEmpty()
                val organizerUid = snap.getString("organizerUid").orEmpty()
                val active = snap.getBoolean("active") == true
                Result.success(InviteLookupResult(tourId = tourId, organizerUid = organizerUid, active = active))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(
                error = e,
                operationType = OperationType.GET,
                path = path,
                authUid = currentUser.uid,
                providerId = currentUser.providerId,
            )
            Result.failure(e)
        }
    }

    override suspend fun submitJoinRequest(
        tourId: String,
        inviteCode: String,
        organizerUid: String,
        requesterName: String,
        requesterEmail: String?,
        requestedAtMillis: Long,
    ): Result<String> {
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("User must be signed in to submit join request."))
        val uid = currentUser.uid
        val requestId = InviteCodeGenerator.generateId("req")
        val path = "tours/$tourId/joinRequests/$requestId"
        return try {
            val data = mutableMapOf<String, Any>(
                "uid" to uid,
                "name" to requesterName.trim().take(80).ifBlank { "Guest" },
                "inviteCode" to inviteCode.trim().uppercase(),
                "organizerUid" to organizerUid,
                "requestedAtMillis" to requestedAtMillis,
                "status" to "PENDING",
                "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
            )
            requesterEmail?.trim()?.takeIf { it.isNotEmpty() && it.length <= 254 }?.let {
                data["email"] = it
            }
            firestore.document(path).set(data, SetOptions.merge()).await()
            Result.success(requestId)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(
                error = e,
                operationType = OperationType.CREATE,
                path = path,
                authUid = uid,
                providerId = currentUser.providerId,
            )
            Result.failure(e)
        }
    }

    private inline fun <reified T> requirePayload(json: String): T {
        return TourJsonCodec.decodePayload<T>(json)
            ?: throw IllegalArgumentException("Failed to decode payload for ${T::class.java.simpleName}")
    }
}
