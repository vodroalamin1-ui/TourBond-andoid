package com.example.data.remote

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
import com.example.data.local.json.RejectJoinRequestSyncPayload
import com.example.data.local.json.SoftDeleteExpenseSyncPayload
import com.example.data.local.json.ToggleCompletedSyncPayload
import com.example.data.local.json.ToggleLockSyncPayload
import com.google.firebase.firestore.FieldValue

/**
 * Pure helper converting typed sync payloads into Firestore maps matching firestore.rules 1:1.
 * Never writes client timestamps for server fields (`createdAt`/`updatedAt`/`appliedAt`)
 * and omits optional keys when null unless explicitly required for an update reset.
 */
object TourFirestoreDocumentBuilder {

    fun inviteCreateMap(payload: CreateTourSyncPayload): Map<String, Any> = mapOf(
        "tourId" to payload.tourId,
        "organizerUid" to payload.organizerUid,
        "active" to true,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun tourCreateMap(payload: CreateTourSyncPayload, opId: String): Map<String, Any> = mapOf(
        "name" to payload.name,
        "destination" to payload.destination,
        "dateRangeLabel" to payload.dateRangeLabel,
        "inviteCode" to payload.inviteCode,
        "organizerUid" to payload.organizerUid,
        "organizerName" to payload.organizerName,
        "memberUids" to listOf(payload.organizerUid),
        "uidToMemberId" to mapOf(payload.organizerUid to payload.organizerMemberId),
        "completed" to false,
        "membersLocked" to false,
        "lastOperationId" to opId,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun organizerMemberCreateMap(payload: CreateTourSyncPayload, opId: String): Map<String, Any> = mapOf(
        "uid" to payload.organizerUid,
        "name" to payload.organizerName,
        "role" to "ORGANIZER",
        "status" to "ACTIVE",
        "joinedAtMillis" to payload.joinedAtMillis,
        "joinOrder" to 1,
        "linkedAtMillis" to payload.joinedAtMillis,
        "operationId" to opId,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun manualMemberCreateMap(payload: AddManualMemberSyncPayload, opId: String): Map<String, Any> = mapOf(
        "name" to payload.name,
        "role" to "MEMBER",
        "status" to "ACTIVE",
        "joinedAtMillis" to payload.joinedAtMillis,
        "joinOrder" to payload.joinOrder,
        "operationId" to opId,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun approvedNewMemberCreateMap(payload: ApproveNewMemberSyncPayload, opId: String): Map<String, Any> = mapOf(
        "uid" to payload.targetUid,
        "name" to payload.name,
        "role" to "MEMBER",
        "status" to "ACTIVE",
        "joinedAtMillis" to payload.joinedAtMillis,
        "joinOrder" to payload.joinOrder,
        "linkedAtMillis" to payload.linkedAtMillis,
        "linkedRequestId" to payload.requestId,
        "operationId" to opId,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun linkMemberUpdateMap(payload: LinkMemberUidSyncPayload, opId: String): Map<String, Any> = mapOf(
        "uid" to payload.targetUid,
        "linkedAtMillis" to payload.linkedAtMillis,
        "linkedRequestId" to payload.requestId,
        "operationId" to opId,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun grantMembershipTourUpdateMap(
        memberUids: List<String>,
        uidToMemberId: Map<String, String>,
        opId: String,
    ): Map<String, Any> = mapOf(
        "memberUids" to memberUids,
        "uidToMemberId" to uidToMemberId,
        "lastOperationId" to opId,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun approveJoinRequestUpdateMap(
        approvedMemberId: String,
        resolvedByUid: String,
        resolvedAtMillis: Long,
    ): Map<String, Any> = mapOf(
        "status" to "APPROVED",
        "approvedMemberId" to approvedMemberId,
        "resolvedByUid" to resolvedByUid,
        "resolvedAtMillis" to resolvedAtMillis,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun rejectJoinRequestUpdateMap(payload: RejectJoinRequestSyncPayload): Map<String, Any> = mapOf(
        "status" to "REJECTED",
        "resolvedByUid" to payload.resolvedByUid,
        "resolvedAtMillis" to payload.resolvedAtMillis,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun deactivateMemberUpdateMap(payload: DeactivateMemberSyncPayload, opId: String): Map<String, Any> = mapOf(
        "status" to "INACTIVE",
        "deactivatedAtMillis" to payload.deactivatedAtMillis,
        "operationId" to opId,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toggleLockUpdateMap(payload: ToggleLockSyncPayload, opId: String): Map<String, Any> = mapOf(
        "membersLocked" to payload.membersLocked,
        "lastOperationId" to opId,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toggleCompletedUpdateMap(payload: ToggleCompletedSyncPayload, opId: String): Map<String, Any> = mapOf(
        "completed" to payload.completed,
        "lastOperationId" to opId,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun contributionCreateMap(payload: AddContributionSyncPayload, opId: String): Map<String, Any> = mapOf(
        "memberId" to payload.memberId,
        "amountPaisa" to payload.amountPaisa,
        "timestampMillis" to payload.timestampMillis,
        "note" to payload.note,
        "recordedByUid" to payload.recordedByUid,
        "recordedByName" to payload.recordedByName,
        "operationId" to opId,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun expenseCreateMap(payload: AddExpenseSyncPayload, opId: String): Map<String, Any> {
        val shares = payload.participantShares.map {
            mapOf("memberId" to it.memberId, "sharePaisa" to it.sharePaisa)
        }
        val base = mutableMapOf<String, Any>(
            "title" to payload.title,
            "expenseType" to payload.expenseType,
            "category" to payload.category,
            "amountPaisa" to payload.amountPaisa,
            "timestampMillis" to payload.timestampMillis,
            "note" to payload.note,
            "participantShares" to shares,
            "edited" to false,
            "deleted" to false,
            "createdByUid" to payload.createdByUid,
            "createdByName" to payload.createdByName,
            "operationId" to opId,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (!payload.beneficiaryMemberId.isNullOrBlank()) {
            base["beneficiaryMemberId"] = payload.beneficiaryMemberId
        }
        return base
    }

    fun expenseEditUpdateMap(payload: EditExpenseSyncPayload, opId: String): Map<String, Any?> {
        val shares = payload.participantShares.map {
            mapOf("memberId" to it.memberId, "sharePaisa" to it.sharePaisa)
        }
        return mapOf(
            "title" to payload.title,
            "expenseType" to payload.expenseType,
            // Explicitly include null when switching PERSONAL -> TOUR so rules permit clearing old beneficiary
            "beneficiaryMemberId" to payload.beneficiaryMemberId?.takeIf { it.isNotBlank() },
            "category" to payload.category,
            "amountPaisa" to payload.amountPaisa,
            "timestampMillis" to payload.timestampMillis,
            "note" to payload.note,
            "participantShares" to shares,
            "edited" to true,
            "updatedAtMillis" to payload.updatedAtMillis,
            "operationId" to opId,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }

    fun expenseSoftDeleteUpdateMap(payload: SoftDeleteExpenseSyncPayload, opId: String): Map<String, Any> = mapOf(
        "deleted" to true,
        "updatedAtMillis" to payload.updatedAtMillis,
        "operationId" to opId,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun settlementCreateMap(payload: ConfirmSettlementSyncPayload, opId: String): Map<String, Any> = mapOf(
        "memberId" to payload.memberId,
        "direction" to payload.direction,
        "amountPaisa" to payload.amountPaisa,
        "settledAtMillis" to payload.settledAtMillis,
        "confirmedByUid" to payload.confirmedByUid,
        "confirmedByName" to payload.confirmedByName,
        "note" to payload.note,
        "operationId" to opId,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun auditLogCreateMap(audit: AuditLogPayloadDto, opId: String): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "timestampMillis" to audit.timestampMillis,
            "actorUid" to audit.actorUid,
            "actorName" to audit.actorName,
            "actionType" to audit.actionType,
            "summaryBn" to audit.summaryBn,
            "operationId" to opId,
            "createdAt" to FieldValue.serverTimestamp(),
        )
        audit.targetId?.takeIf { it.isNotBlank() }?.let { map["targetId"] = it }
        audit.beforeValue?.takeIf { it.isNotBlank() }?.let { map["beforeValue"] = it }
        audit.afterValue?.takeIf { it.isNotBlank() }?.let { map["afterValue"] = it }
        audit.reason?.takeIf { it.isNotBlank() }?.let { map["reason"] = it }
        return map
    }

    fun appliedOperationCreateMap(
        opId: String,
        entityType: String,
        entityId: String,
        action: String,
        actorUid: String,
    ): Map<String, Any> = mapOf(
        "operationId" to opId,
        "entityType" to entityType,
        "entityId" to entityId,
        "action" to action,
        "actorUid" to actorUid,
        "appliedAt" to FieldValue.serverTimestamp(),
    )
}
