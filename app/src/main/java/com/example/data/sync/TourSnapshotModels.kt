package com.example.data.sync

import com.example.data.local.json.PersistedShareDto

data class RemoteTourMeta(
    val id: String,
    val name: String,
    val destination: String,
    val dateRangeLabel: String,
    val inviteCode: String,
    val organizerUid: String,
    val organizerName: String,
    val memberUids: List<String>,
    val uidToMemberId: Map<String, String>,
    val completed: Boolean,
    val membersLocked: Boolean,
    val lastOperationId: String,
    val updatedAtMillis: Long,
)

data class RemoteMember(
    val id: String,
    val tourId: String,
    val uid: String? = null,
    val name: String,
    val role: String,
    val status: String,
    val joinedAtMillis: Long,
    val deactivatedAtMillis: Long? = null,
    val joinOrder: Int,
    val linkedAtMillis: Long? = null,
    val linkedRequestId: String? = null,
    val operationId: String,
)

data class RemoteJoinRequest(
    val id: String,
    val tourId: String,
    val uid: String,
    val name: String,
    val email: String? = null,
    val inviteCode: String,
    val organizerUid: String,
    val requestedAtMillis: Long,
    val status: String,
    val approvedMemberId: String? = null,
    val resolvedByUid: String? = null,
    val resolvedAtMillis: Long? = null,
)

data class RemoteContribution(
    val id: String,
    val tourId: String,
    val memberId: String,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val recordedByUid: String,
    val recordedByName: String,
    val operationId: String,
)

data class RemoteExpense(
    val id: String,
    val tourId: String,
    val title: String,
    val expenseType: String,
    val beneficiaryMemberId: String? = null,
    val category: String,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val participantShares: List<PersistedShareDto>,
    val edited: Boolean,
    val deleted: Boolean,
    val createdByUid: String,
    val createdByName: String,
    val updatedAtMillis: Long? = null,
    val operationId: String,
)

data class RemoteSettlement(
    val id: String,
    val tourId: String,
    val memberId: String,
    val direction: String,
    val amountPaisa: Long,
    val settledAtMillis: Long,
    val confirmedByUid: String,
    val confirmedByName: String,
    val note: String,
    val operationId: String,
)

data class RemoteAuditLog(
    val id: String,
    val tourId: String,
    val timestampMillis: Long,
    val actorUid: String,
    val actorName: String,
    val actionType: String,
    val targetId: String? = null,
    val summaryBn: String,
    val beforeValue: String? = null,
    val afterValue: String? = null,
    val reason: String? = null,
    val operationId: String,
)

data class RemoteTourBundle(
    val tour: RemoteTourMeta,
    val members: List<RemoteMember> = emptyList(),
    val joinRequests: List<RemoteJoinRequest> = emptyList(),
    val contributions: List<RemoteContribution> = emptyList(),
    val expenses: List<RemoteExpense> = emptyList(),
    val settlements: List<RemoteSettlement> = emptyList(),
    val auditLogs: List<RemoteAuditLog> = emptyList(),
)

data class SnapshotConflictDetail(
    val tourId: String,
    val entityType: SyncEntityType,
    val entityId: String,
    val remoteOperationId: String,
    val message: String,
)

data class SnapshotMergeOutcome(
    val appliedEntitiesCount: Int = 0,
    val preservedLocalPendingCount: Int = 0,
    val conflicts: List<SnapshotConflictDetail> = emptyList(),
)
