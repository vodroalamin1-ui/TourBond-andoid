package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "tours",
    primaryKeys = ["sessionUid", "id"],
    indices = [
        Index(value = ["sessionUid", "isCompleted"]),
        Index(value = ["sessionUid", "inviteCode"]),
    ],
)
data class TourEntity(
    val sessionUid: String,
    val id: String,
    val name: String,
    val destination: String,
    val dateRangeLabel: String,
    val inviteCode: String,
    val organizerUid: String,
    val organizerName: String,
    val memberUidsJson: String,
    val uidToMemberIdJson: String,
    val isCompleted: Boolean,
    val isMembersLocked: Boolean,
    val currentUserMemberId: String,
    val lastOperationId: String,
    val hasPendingLocalChanges: Boolean = false,
    val updatedAtMillis: Long,
)

@Entity(
    tableName = "members",
    primaryKeys = ["sessionUid", "id"],
    foreignKeys = [
        ForeignKey(
            entity = TourEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "tourId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sessionUid", "tourId", "joinOrder"]),
        Index(value = ["sessionUid", "tourId", "uid"]),
    ],
)
data class MemberEntity(
    val sessionUid: String,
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
    val hasPendingLocalChanges: Boolean = false,
)

@Entity(
    tableName = "join_requests",
    primaryKeys = ["sessionUid", "id"],
    foreignKeys = [
        ForeignKey(
            entity = TourEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "tourId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sessionUid", "tourId", "status"]),
        Index(value = ["sessionUid", "tourId", "uid"]),
    ],
)
data class JoinRequestEntity(
    val sessionUid: String,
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
    val hasPendingLocalChanges: Boolean = false,
)

@Entity(
    tableName = "contributions",
    primaryKeys = ["sessionUid", "id"],
    foreignKeys = [
        ForeignKey(
            entity = TourEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "tourId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "memberId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["sessionUid", "tourId", "timestampMillis"]),
        Index(value = ["sessionUid", "memberId"]),
    ],
)
data class ContributionEntity(
    val sessionUid: String,
    val id: String,
    val tourId: String,
    val memberId: String,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val recordedByUid: String,
    val recordedByName: String,
    val operationId: String,
    val hasPendingLocalChanges: Boolean = false,
)

@Entity(
    tableName = "expenses",
    primaryKeys = ["sessionUid", "id"],
    foreignKeys = [
        ForeignKey(
            entity = TourEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "tourId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "beneficiaryMemberId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["sessionUid", "tourId", "timestampMillis"]),
        Index(value = ["sessionUid", "beneficiaryMemberId"]),
    ],
)
data class ExpenseEntity(
    val sessionUid: String,
    val id: String,
    val tourId: String,
    val title: String,
    val expenseType: String,
    val beneficiaryMemberId: String? = null,
    val category: String,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val participantSharesJson: String,
    val isEdited: Boolean = false,
    val isDeleted: Boolean = false,
    val createdByUid: String,
    val createdByName: String,
    val updatedAtMillis: Long? = null,
    val operationId: String,
    val hasPendingLocalChanges: Boolean = false,
)

@Entity(
    tableName = "settlements",
    primaryKeys = ["sessionUid", "id"],
    foreignKeys = [
        ForeignKey(
            entity = TourEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "tourId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "memberId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["sessionUid", "tourId", "settledAtMillis"]),
        Index(value = ["sessionUid", "memberId"]),
    ],
)
data class SettlementEntity(
    val sessionUid: String,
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
    val hasPendingLocalChanges: Boolean = false,
)

@Entity(
    tableName = "audit_logs",
    primaryKeys = ["sessionUid", "id"],
    foreignKeys = [
        ForeignKey(
            entity = TourEntity::class,
            parentColumns = ["sessionUid", "id"],
            childColumns = ["sessionUid", "tourId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sessionUid", "tourId", "timestampMillis"]),
    ],
)
data class AuditLogEntity(
    val sessionUid: String,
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

@Entity(
    tableName = "pending_sync_operations",
    primaryKeys = ["operationId"],
    indices = [
        Index(value = ["sessionUid", "status", "sequenceNumber"]),
        Index(value = ["sessionUid", "tourId", "entityId"]),
    ],
)
data class PendingSyncOperationEntity(
    val operationId: String,
    val sessionUid: String,
    val tourId: String,
    val entityType: String,
    val entityId: String,
    val action: String,
    val payloadJson: String,
    val createdAtMillis: Long,
    val sequenceNumber: Long,
    val status: String,
    val retryCount: Int = 0,
    val nextRetryAtMillis: Long = 0L,
    val lastError: String? = null,
)
