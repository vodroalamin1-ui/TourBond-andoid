package com.example.data.local.json

import com.example.domain.ExpenseShare
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

@JsonClass(generateAdapter = true)
data class PersistedShareDto(
    val memberId: String,
    val sharePaisa: Long,
)

@JsonClass(generateAdapter = true)
data class AuditLogPayloadDto(
    val logId: String,
    val timestampMillis: Long,
    val actorUid: String,
    val actorName: String,
    val actionType: String,
    val targetId: String? = null,
    val summaryBn: String,
    val beforeValue: String? = null,
    val afterValue: String? = null,
    val reason: String? = null,
)

@JsonClass(generateAdapter = true)
data class CreateTourSyncPayload(
    val tourId: String,
    val name: String,
    val destination: String,
    val dateRangeLabel: String,
    val inviteCode: String,
    val organizerUid: String,
    val organizerName: String,
    val organizerMemberId: String,
    val joinedAtMillis: Long,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class AddManualMemberSyncPayload(
    val tourId: String,
    val memberId: String,
    val name: String,
    val joinedAtMillis: Long,
    val joinOrder: Int,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class LinkMemberUidSyncPayload(
    val tourId: String,
    val memberId: String,
    val targetUid: String,
    val requestId: String,
    val linkedAtMillis: Long,
    val resolvedByUid: String,
    val updatedMemberUids: List<String>,
    val updatedUidToMemberId: Map<String, String>,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class ApproveNewMemberSyncPayload(
    val tourId: String,
    val memberId: String,
    val targetUid: String,
    val name: String,
    val requestId: String,
    val joinedAtMillis: Long,
    val joinOrder: Int,
    val linkedAtMillis: Long,
    val resolvedByUid: String,
    val updatedMemberUids: List<String>,
    val updatedUidToMemberId: Map<String, String>,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class RejectJoinRequestSyncPayload(
    val tourId: String,
    val requestId: String,
    val resolvedByUid: String,
    val resolvedAtMillis: Long,
)

@JsonClass(generateAdapter = true)
data class DeactivateMemberSyncPayload(
    val tourId: String,
    val memberId: String,
    val deactivatedAtMillis: Long,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class ToggleLockSyncPayload(
    val tourId: String,
    val membersLocked: Boolean,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class ToggleCompletedSyncPayload(
    val tourId: String,
    val completed: Boolean,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class AddContributionSyncPayload(
    val tourId: String,
    val contributionId: String,
    val memberId: String,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val recordedByUid: String,
    val recordedByName: String,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class AddExpenseSyncPayload(
    val tourId: String,
    val expenseId: String,
    val title: String,
    val expenseType: String,
    val beneficiaryMemberId: String? = null,
    val category: String,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val participantShares: List<PersistedShareDto>,
    val createdByUid: String,
    val createdByName: String,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class EditExpenseSyncPayload(
    val tourId: String,
    val expenseId: String,
    val title: String,
    val expenseType: String,
    val beneficiaryMemberId: String? = null,
    val category: String,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val participantShares: List<PersistedShareDto>,
    val updatedAtMillis: Long,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class SoftDeleteExpenseSyncPayload(
    val tourId: String,
    val expenseId: String,
    val updatedAtMillis: Long,
    val auditLog: AuditLogPayloadDto,
)

@JsonClass(generateAdapter = true)
data class ConfirmSettlementSyncPayload(
    val tourId: String,
    val settlementId: String,
    val memberId: String,
    val direction: String,
    val amountPaisa: Long,
    val settledAtMillis: Long,
    val confirmedByUid: String,
    val confirmedByName: String,
    val note: String,
    val auditLog: AuditLogPayloadDto,
)

object TourJsonCodec {

    val moshi: Moshi = Moshi.Builder().build()

    private val shareListType = Types.newParameterizedType(List::class.java, PersistedShareDto::class.java)
    private val shareListAdapter: JsonAdapter<List<PersistedShareDto>> = moshi.adapter(shareListType)

    private val stringListType = Types.newParameterizedType(List::class.java, String::class.java)
    private val stringListAdapter: JsonAdapter<List<String>> = moshi.adapter(stringListType)

    private val stringMapType = Types.newParameterizedType(Map::class.java, String::class.java, String::class.java)
    private val stringMapAdapter: JsonAdapter<Map<String, String>> = moshi.adapter(stringMapType)

    fun encodeShares(shares: List<ExpenseShare>): String {
        val dtos = shares.map { PersistedShareDto(memberId = it.memberId, sharePaisa = it.sharePaisa) }
        return shareListAdapter.toJson(dtos)
    }

    fun decodeShares(json: String): List<ExpenseShare> {
        if (json.isBlank()) return emptyList()
        return (shareListAdapter.fromJson(json) ?: emptyList()).map {
            ExpenseShare(memberId = it.memberId, sharePaisa = it.sharePaisa)
        }
    }

    fun encodeStringList(items: List<String>): String = stringListAdapter.toJson(items)

    fun decodeStringList(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return stringListAdapter.fromJson(json) ?: emptyList()
    }

    fun encodeStringMap(map: Map<String, String>): String = stringMapAdapter.toJson(map)

    fun decodeStringMap(json: String): Map<String, String> {
        if (json.isBlank()) return emptyMap()
        return stringMapAdapter.fromJson(json) ?: emptyMap()
    }

    inline fun <reified T> encodePayload(payload: T): String {
        return moshi.adapter(T::class.java).toJson(payload)
    }

    inline fun <reified T> decodePayload(json: String): T? {
        return moshi.adapter(T::class.java).fromJson(json)
    }
}
