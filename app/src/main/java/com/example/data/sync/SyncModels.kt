package com.example.data.sync

enum class SyncEntityType {
    TOUR,
    MEMBER,
    JOIN_REQUEST,
    CONTRIBUTION,
    EXPENSE,
    SETTLEMENT,
}

enum class SyncAction {
    CREATE_TOUR,
    ADD_MANUAL_MEMBER,
    LINK_MEMBER_UID,
    APPROVE_NEW_MEMBER,
    REJECT_JOIN_REQUEST,
    DEACTIVATE_MEMBER,
    TOGGLE_MEMBERS_LOCK,
    TOGGLE_TOUR_COMPLETED,
    ADD_CONTRIBUTION,
    ADD_EXPENSE,
    EDIT_EXPENSE,
    SOFT_DELETE_EXPENSE,
    CONFIRM_SETTLEMENT,
}

enum class SyncOpStatus {
    PENDING,
    IN_PROGRESS,
    FAILED_RETRYABLE,
    FAILED_PERMISSION,
    FAILED_AUTH,
    FAILED_CONFLICT,
    FAILED_VALIDATION,
    SYNCED,
}

enum class SyncErrorKind {
    NETWORK_RETRYABLE,
    AUTH_EXPIRED,
    PERMISSION_DENIED,
    CONFLICT,
    VALIDATION_FATAL,
}

object SyncBackoffPolicy {
    const val BASE_DELAY_MILLIS = 5_000L
    const val MAX_DELAY_MILLIS = 300_000L
    const val MAX_AUTO_RETRIES = 6

    fun computeNextRetryAtMillis(nowMillis: Long, retryCount: Int): Long {
        val shift = retryCount.coerceIn(0, 10)
        val delay = (BASE_DELAY_MILLIS shl shift).coerceAtMost(MAX_DELAY_MILLIS)
        return nowMillis + delay
    }

    fun shouldAutoRetry(retryCount: Int): Boolean = retryCount < MAX_AUTO_RETRIES
}

data class PendingSyncSummary(
    val pendingCount: Int = 0,
    val failedRetryableCount: Int = 0,
    val conflictCount: Int = 0,
    val authBlockedCount: Int = 0,
    val permissionDeniedCount: Int = 0,
    val lastErrorMessage: String? = null,
) {
    val totalUnsyncedCount: Int
        get() = pendingCount + failedRetryableCount + conflictCount + authBlockedCount + permissionDeniedCount
}

data class SyncBatchOutcome(
    val syncedCount: Int = 0,
    val alreadyAppliedCount: Int = 0,
    val failedCount: Int = 0,
    val authBlocked: Boolean = false,
    val stoppedByDependency: Boolean = false,
    val errors: List<String> = emptyList(),
)
