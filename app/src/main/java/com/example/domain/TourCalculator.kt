package com.example.domain

import kotlin.math.abs

data class MemberFinancialSummary(
    val member: TourMember,
    val totalContributedPaisa: Long,
    val tourExpenseSharePaisa: Long,
    val personalExpensePaisa: Long,
    val totalExpenseSharePaisa: Long,
    /** Positive = refund due from Common Fund; Negative = additional payment due to Common Fund */
    val calculatedNetPaisa: Long,
    /** Net amount actually settled so far (positive = refunded to member; negative = collected from member) */
    val actualSettledNetPaisa: Long,
    /** Remaining amount still pending settlement */
    val remainingToSettlePaisa: Long,
    val isFullySettled: Boolean,
)

data class TourFinancialSummary(
    val totalContributionsPaisa: Long,
    val totalTourExpensesPaisa: Long,
    val totalPersonalExpensesPaisa: Long,
    val totalExpensesPaisa: Long,
    val remainingFundPaisa: Long,
    val totalMemberSharesSumPaisa: Long,
    val totalCalculatedNetSumPaisa: Long,
    val totalActualSettledRefundsPaisa: Long,
    val totalActualCollectedPaisa: Long,
    val reconcilesExactly: Boolean,
    val activeMemberCount: Int,
    val inactiveMemberCount: Int,
    val memberSummaries: List<MemberFinancialSummary>,
)

object TourCalculator {

    fun activeMembersAt(members: List<TourMember>, timestampMillis: Long): List<TourMember> {
        return members
            .filter { it.isActiveAt(timestampMillis) }
            .sortedBy { it.joinOrder }
    }

    /**
     * Splits [amountPaisa] equally across [orderedMemberIds] using deterministic remainder
     * distribution so that the sum of all shares is guaranteed to equal [amountPaisa].
     */
    fun splitAmountEqually(
        amountPaisa: Long,
        orderedMemberIds: List<String>,
    ): List<ExpenseShare> {
        if (orderedMemberIds.isEmpty() || amountPaisa <= 0L) return emptyList()
        val count = orderedMemberIds.size.toLong()
        val baseShare = amountPaisa / count
        val remainder = (amountPaisa % count).toInt()
        return orderedMemberIds.mapIndexed { index, memberId ->
            val extra = if (index < remainder) 1L else 0L
            ExpenseShare(
                memberId = memberId,
                sharePaisa = baseShare + extra,
            )
        }
    }

    fun allocatePersonalExpense(
        amountPaisa: Long,
        beneficiaryMemberId: String,
    ): List<ExpenseShare> {
        if (amountPaisa <= 0L || beneficiaryMemberId.isBlank()) return emptyList()
        return listOf(ExpenseShare(memberId = beneficiaryMemberId, sharePaisa = amountPaisa))
    }

    fun calculateTourFinancials(tour: Tour): TourFinancialSummary {
        val totalContributions = tour.contributions.sumOf { it.amountPaisa }
        val activeExpenses = tour.expenses.filter { !it.isDeleted }
        val tourExpenses = activeExpenses.filter { it.expenseType == ExpenseType.TOUR }
        val personalExpenses = activeExpenses.filter { it.expenseType == ExpenseType.PERSONAL }

        val totalTourExpenses = tourExpenses.sumOf { it.amountPaisa }
        val totalPersonalExpenses = personalExpenses.sumOf { it.amountPaisa }
        val totalExpenses = totalTourExpenses + totalPersonalExpenses
        val remainingFund = totalContributions - totalExpenses

        val memberSummaries = tour.members.sortedBy { it.joinOrder }.map { member ->
            val contributed = tour.contributions
                .filter { it.memberId == member.id }
                .sumOf { it.amountPaisa }

            val tourShare = tourExpenses.sumOf { expense ->
                expense.participantShares
                    .filter { it.memberId == member.id }
                    .sumOf { it.sharePaisa }
            }

            val personalShare = personalExpenses.sumOf { expense ->
                expense.participantShares
                    .filter { it.memberId == member.id }
                    .sumOf { it.sharePaisa }
            }

            val totalShare = tourShare + personalShare
            val calculatedNet = contributed - totalShare

            val settledRefunds = tour.settlementRecords
                .filter { it.memberId == member.id && it.direction == SettlementDirection.REFUND_FROM_FUND }
                .sumOf { it.amountPaisa }
            val settledCollections = tour.settlementRecords
                .filter { it.memberId == member.id && it.direction == SettlementDirection.COLLECT_TO_FUND }
                .sumOf { it.amountPaisa }

            val actualSettledNet = settledRefunds - settledCollections
            val remaining = calculatedNet - actualSettledNet
            val isFullySettled = remaining == 0L

            MemberFinancialSummary(
                member = member,
                totalContributedPaisa = contributed,
                tourExpenseSharePaisa = tourShare,
                personalExpensePaisa = personalShare,
                totalExpenseSharePaisa = totalShare,
                calculatedNetPaisa = calculatedNet,
                actualSettledNetPaisa = actualSettledNet,
                remainingToSettlePaisa = remaining,
                isFullySettled = isFullySettled,
            )
        }

        val totalSharesSum = memberSummaries.sumOf { it.totalExpenseSharePaisa }
        val totalNetSum = memberSummaries.sumOf { it.calculatedNetPaisa }
        val totalSettledRefunds = tour.settlementRecords
            .filter { it.direction == SettlementDirection.REFUND_FROM_FUND }
            .sumOf { it.amountPaisa }
        val totalSettledCollections = tour.settlementRecords
            .filter { it.direction == SettlementDirection.COLLECT_TO_FUND }
            .sumOf { it.amountPaisa }

        val reconciles = (totalSharesSum == totalExpenses) && (totalNetSum == remainingFund)

        return TourFinancialSummary(
            totalContributionsPaisa = totalContributions,
            totalTourExpensesPaisa = totalTourExpenses,
            totalPersonalExpensesPaisa = totalPersonalExpenses,
            totalExpensesPaisa = totalExpenses,
            remainingFundPaisa = remainingFund,
            totalMemberSharesSumPaisa = totalSharesSum,
            totalCalculatedNetSumPaisa = totalNetSum,
            totalActualSettledRefundsPaisa = totalSettledRefunds,
            totalActualCollectedPaisa = totalSettledCollections,
            reconcilesExactly = reconciles,
            activeMemberCount = tour.members.count { it.status == MemberStatus.ACTIVE },
            inactiveMemberCount = tour.members.count { it.status == MemberStatus.INACTIVE },
            memberSummaries = memberSummaries,
        )
    }

    fun formatShareRangeLabel(shares: List<ExpenseShare>): String {
        if (shares.isEmpty()) return "অংশীদার নেই"
        val minShare = shares.minOf { it.sharePaisa }
        val maxShare = shares.maxOf { it.sharePaisa }
        return if (minShare == maxShare) {
            "জনপ্রতি ${MoneyFormatter.formatTaka(minShare)}"
        } else {
            "জনপ্রতি ${MoneyFormatter.formatTaka(minShare)} – ${MoneyFormatter.formatTaka(maxShare)}"
        }
    }

    fun absolutePaisa(value: Long): Long = abs(value)
}
