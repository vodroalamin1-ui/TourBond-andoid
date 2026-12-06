package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseType
import com.example.domain.FundContribution
import com.example.domain.MoneyFormatter
import com.example.domain.Tour
import com.example.domain.TourCalculator
import com.example.domain.TourExpense
import com.example.domain.UserRole
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalTourBondColors

private enum class TransactionFilter(val labelEn: String) {
    ALL("All"),
    TOUR("Tour"),
    PERSONAL("Personal"),
    CONTRIBUTIONS("Funds"),
}

private sealed interface TransactionFeedItem {
    val id: String
    val timestampMillis: Long

    data class ExpenseItem(val expense: TourExpense) : TransactionFeedItem {
        override val id: String get() = "exp_${expense.id}"
        override val timestampMillis: Long get() = expense.timestampMillis
    }

    data class ContributionItem(
        val contribution: FundContribution,
        val memberName: String,
    ) : TransactionFeedItem {
        override val id: String get() = "con_${contribution.id}"
        override val timestampMillis: Long get() = contribution.timestampMillis
    }
}

@Composable
fun TransactionsTab(
    tour: Tour,
    currentUserRole: UserRole,
    onAddExpense: () -> Unit,
    onAddContribution: () -> Unit,
    onOpenExpenseDetail: (TourExpense) -> Unit,
    onOpenContributionDetail: (FundContribution) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by remember { mutableStateOf(TransactionFilter.ALL) }
    var showDeletedExpenses by remember { mutableStateOf(false) }

    val memberMap = remember(tour.members) { tour.members.associateBy { it.id } }

    val feedItems = remember(tour, filter, showDeletedExpenses) {
        val expenses = when (filter) {
            TransactionFilter.CONTRIBUTIONS -> emptyList()
            TransactionFilter.TOUR -> tour.expenses
                .filter { (showDeletedExpenses || !it.isDeleted) && it.expenseType == ExpenseType.TOUR }
                .map { TransactionFeedItem.ExpenseItem(it) }
            TransactionFilter.PERSONAL -> tour.expenses
                .filter { (showDeletedExpenses || !it.isDeleted) && it.expenseType == ExpenseType.PERSONAL }
                .map { TransactionFeedItem.ExpenseItem(it) }
            TransactionFilter.ALL -> tour.expenses
                .filter { showDeletedExpenses || !it.isDeleted }
                .map { TransactionFeedItem.ExpenseItem(it) }
        }
        val contributions = if (filter == TransactionFilter.TOUR || filter == TransactionFilter.PERSONAL) {
            emptyList()
        } else {
            tour.contributions.map { c ->
                TransactionFeedItem.ContributionItem(
                    contribution = c,
                    memberName = memberMap[c.memberId]?.name ?: "সদস্য",
                )
            }
        }
        (expenses + contributions).sortedByDescending { it.timestampMillis }
    }

    val deletedCount = remember(tour.expenses) { tour.expenses.count { it.isDeleted } }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (currentUserRole == UserRole.ORGANIZER) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onAddExpense,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("tx_add_expense_button"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Add Expense",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    OutlinedButton(
                        onClick = onAddContribution,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("tx_add_contribution_button"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Filled.Savings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Add Contribution",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TransactionFilter.entries.forEach { tab ->
                        val selected = tab == filter
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                )
                                .clickable { filter = tab }
                                .testTag("tx_filter_${tab.name.lowercase()}")
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = tab.labelEn,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (deletedCount > 0 && filter != TransactionFilter.CONTRIBUTIONS) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { showDeletedExpenses = !showDeletedExpenses },
                        color = if (showDeletedExpenses) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ) {
                        Text(
                            text = if (showDeletedExpenses) "Hide Deleted" else "Deleted (${MoneyFormatter.formatBengaliInt(deletedCount)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (showDeletedExpenses) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }

        if (feedItems.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "এই ফিল্টারে এখনো কোনো লেনদেন নেই।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(feedItems, key = { it.id }) { item ->
                when (item) {
                    is TransactionFeedItem.ExpenseItem -> {
                        val beneficiaryName = item.expense.beneficiaryMemberId?.let { memberMap[it]?.name }
                        ExpenseRowCard(
                            expense = item.expense,
                            beneficiaryName = beneficiaryName,
                            onClick = { onOpenExpenseDetail(item.expense) },
                        )
                    }
                    is TransactionFeedItem.ContributionItem -> {
                        ContributionRowCard(
                            contribution = item.contribution,
                            memberName = item.memberName,
                            onClick = { onOpenContributionDetail(item.contribution) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpenseRowCard(
    expense: TourExpense,
    beneficiaryName: String?,
    onClick: () -> Unit,
) {
    val ext = LocalTourBondColors.current
    val isPersonal = expense.expenseType == ExpenseType.PERSONAL
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_card_${expense.id}"),
        onClick = onClick,
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                expense.isDeleted -> ext.inactiveContainer
                                isPersonal -> ext.dueContainer
                                else -> MaterialTheme.colorScheme.primaryContainer
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = categoryIcon(expense.category),
                        contentDescription = expense.category.labelEn,
                        tint = when {
                            expense.isDeleted -> ext.inactiveText
                            isPersonal -> ext.dueText
                            else -> MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column {
                    Text(
                        text = expense.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (expense.isDeleted) ext.inactiveText else MaterialTheme.colorScheme.onSurface,
                        textDecoration = if (expense.isDeleted) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${expense.category.labelEn} • ${MoneyFormatter.formatDateTime(expense.timestampMillis)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when {
                            expense.isDeleted -> "বাতিল করা হয়েছে (Audit History সংরক্ষিত)"
                            isPersonal -> "Personal Expense • শুধু ${beneficiaryName ?: "নির্বাচিত সদস্য"}-এর হিসাব"
                            else -> "Active সদস্য: ${MoneyFormatter.formatBengaliInt(expense.participantShares.size)} জন • ${TourCalculator.formatShareRangeLabel(expense.participantShares)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            expense.isDeleted -> MaterialTheme.colorScheme.error
                            isPersonal -> ext.dueText
                            else -> MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = MoneyFormatter.formatTaka(expense.amountPaisa),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (expense.isDeleted) ext.inactiveText else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (expense.isDeleted) TextDecoration.LineThrough else TextDecoration.None,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isPersonal && !expense.isDeleted) {
                        StatusPill(
                            text = "Personal",
                            containerColor = ext.dueContainer,
                            contentColor = ext.dueText,
                        )
                    }
                    if (expense.isDeleted) {
                        StatusPill(
                            text = "Deleted",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.error,
                        )
                    } else if (expense.isEdited) {
                        StatusPill(
                            text = "Edited",
                            containerColor = ext.dueContainer,
                            contentColor = ext.dueText,
                            leadingIcon = Icons.Filled.Edit,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContributionRowCard(
    contribution: FundContribution,
    memberName: String,
    onClick: () -> Unit,
) {
    val ext = LocalTourBondColors.current
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contribution_card_${contribution.id}"),
        onClick = onClick,
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(ext.refundContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = "Common Fund Contribution",
                        tint = ext.refundText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column {
                    Text(
                        text = "$memberName • Common Fund জমা",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${MoneyFormatter.formatDateTime(contribution.timestampMillis)} • ${contribution.note}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = MoneyFormatter.formatTaka(contribution.amountPaisa, showPlusSign = true),
                style = MaterialTheme.typography.titleSmall,
                color = ext.refundText,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private fun categoryIcon(category: ExpenseCategory): ImageVector {
    return when (category) {
        ExpenseCategory.STAY -> Icons.Filled.Hotel
        ExpenseCategory.FOOD -> Icons.Filled.Restaurant
        ExpenseCategory.TRANSPORT -> Icons.Filled.DirectionsBus
        ExpenseCategory.TICKETS -> Icons.Filled.ConfirmationNumber
        ExpenseCategory.OTHER -> Icons.Filled.Receipt
    }
}
