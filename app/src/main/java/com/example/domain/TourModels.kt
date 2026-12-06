package com.example.domain

enum class UserRole(val labelEn: String) {
    ORGANIZER("Organizer"),
    MEMBER("Member"),
}

enum class MemberStatus(val labelEn: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive"),
}

enum class ExpenseType(val labelEn: String, val labelBn: String) {
    TOUR("Tour Expense", "সবার সমান খরচ"),
    PERSONAL("Personal Expense", "ব্যক্তিগত খরচ"),
}

enum class ExpenseCategory(val labelEn: String, val labelBn: String) {
    STAY("Stay", "থাকা / রিসোর্ট"),
    FOOD("Food", "খাবার"),
    TRANSPORT("Transport", "যাতায়াত"),
    TICKETS("Tickets", "টিকেট / এন্ট্রি"),
    OTHER("Other", "অন্যান্য"),
}

enum class AuditActionType(val labelEn: String) {
    TOUR_CREATED("Tour Created"),
    MEMBER_ADDED("Member Added"),
    MEMBER_JOINED("Member Joined"),
    MEMBER_APPROVED("Member Approved"),
    MEMBER_LINKED("Account Linked"),
    MEMBER_DEACTIVATED("Member Deactivated"),
    MEMBERS_LOCKED("Members Locked"),
    MEMBERS_UNLOCKED("Members Unlocked"),
    CONTRIBUTION_ADDED("Contribution Added"),
    EXPENSE_ADDED("Expense Added"),
    EXPENSE_EDITED("Expense Edited"),
    EXPENSE_DELETED("Expense Deleted"),
    SETTLEMENT_RECORDED("Settlement Confirmed"),
}

enum class SettlementDirection {
    REFUND_FROM_FUND,
    COLLECT_TO_FUND,
}

data class TourMember(
    val id: String,
    val name: String,
    val role: UserRole,
    val status: MemberStatus,
    val joinedAtMillis: Long,
    val deactivatedAtMillis: Long? = null,
    val joinOrder: Int,
    val uid: String? = null,
    val linkedAtMillis: Long? = null,
) {
    fun isActiveAt(timestampMillis: Long): Boolean {
        val joinedBeforeOrAt = joinedAtMillis <= timestampMillis
        val notDeactivatedYet = deactivatedAtMillis == null || deactivatedAtMillis > timestampMillis
        return joinedBeforeOrAt && notDeactivatedYet
    }
}

data class JoinRequest(
    val id: String,
    val name: String,
    val requestedAtMillis: Long,
    val uid: String = "",
    val email: String? = null,
    val inviteCode: String = "",
    val status: String = "PENDING",
    val approvedMemberId: String? = null,
)

data class FundContribution(
    val id: String,
    val memberId: String,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val recordedBy: String,
)

data class ExpenseShare(
    val memberId: String,
    val sharePaisa: Long,
)

data class TourExpense(
    val id: String,
    val title: String,
    val expenseType: ExpenseType = ExpenseType.TOUR,
    val beneficiaryMemberId: String? = null,
    val category: ExpenseCategory,
    val amountPaisa: Long,
    val timestampMillis: Long,
    val note: String,
    val participantShares: List<ExpenseShare>,
    val isEdited: Boolean = false,
    val isDeleted: Boolean = false,
    val createdBy: String,
    val updatedAtMillis: Long? = null,
)

data class AuditLogEntry(
    val id: String,
    val timestampMillis: Long,
    val actorName: String,
    val actionType: AuditActionType,
    val targetId: String? = null,
    val summaryBn: String,
    val beforeValue: String? = null,
    val afterValue: String? = null,
    val reason: String? = null,
)

data class SettlementRecord(
    val id: String,
    val memberId: String,
    val direction: SettlementDirection,
    val amountPaisa: Long,
    val settledAtMillis: Long,
    val confirmedBy: String,
    val note: String,
)

data class Tour(
    val id: String,
    val name: String,
    val destination: String,
    val dateRangeLabel: String,
    val inviteCode: String,
    val isCompleted: Boolean = false,
    val isMembersLocked: Boolean = false,
    val currentUserMemberId: String,
    val members: List<TourMember>,
    val pendingRequests: List<JoinRequest>,
    val contributions: List<FundContribution>,
    val expenses: List<TourExpense>,
    val auditLogs: List<AuditLogEntry>,
    val settlementRecords: List<SettlementRecord>,
    val organizerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val uidToMemberId: Map<String, String> = emptyMap(),
    val hasPendingLocalChanges: Boolean = false,
)
