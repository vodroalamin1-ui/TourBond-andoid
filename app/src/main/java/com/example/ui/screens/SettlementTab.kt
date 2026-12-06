package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.AuditLogEntry
import com.example.domain.MemberFinancialSummary
import com.example.domain.MemberStatus
import com.example.domain.MoneyFormatter
import com.example.domain.SettlementDirection
import com.example.domain.Tour
import com.example.domain.TourFinancialSummary
import com.example.domain.UserRole
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalTourBondColors
import kotlin.math.abs

@Composable
fun SettlementTab(
    tour: Tour,
    summary: TourFinancialSummary,
    currentUserRole: UserRole,
    onOpenMarkSettled: (MemberFinancialSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalTourBondColors.current

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Settlement ও পূর্ণ হিসাব মিল",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusPill(
                        text = if (summary.reconcilesExactly) "হিসাব ১০০% মিলেছে ✓" else "অসঙ্গতি আছে",
                        containerColor = if (summary.reconcilesExactly) ext.refundContainer else MaterialTheme.colorScheme.errorContainer,
                        contentColor = if (summary.reconcilesExactly) ext.refundText else MaterialTheme.colorScheme.error,
                        leadingIcon = Icons.Filled.Verified,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                ReconciliationLine(
                    label = "সকল সদস্যের মোট জমা (Total Contributions)",
                    amountPaisa = summary.totalContributionsPaisa,
                )
                ReconciliationLine(
                    label = "সবার সমান খরচ (Tour Expenses)",
                    amountPaisa = summary.totalTourExpensesPaisa,
                )
                ReconciliationLine(
                    label = "ব্যক্তিগত খরচ (Personal Expenses)",
                    amountPaisa = summary.totalPersonalExpensesPaisa,
                )
                ReconciliationLine(
                    label = "মোট খরচ (Total Expenses)",
                    amountPaisa = summary.totalExpensesPaisa,
                )
                ReconciliationLine(
                    label = "সকল সদস্যের মোট খরচের যোগফল",
                    amountPaisa = summary.totalMemberSharesSumPaisa,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                )
                ReconciliationLine(
                    label = "অবশিষ্ট Common Fund ব্যালেন্স",
                    amountPaisa = summary.remainingFundPaisa,
                    highlight = true,
                )
                ReconciliationLine(
                    label = "সকল সদস্যের চূড়ান্ত ব্যালেন্সের যোগফল",
                    amountPaisa = summary.totalCalculatedNetSumPaisa,
                    highlight = true,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "নিশ্চিতকৃত পরিশোধ: ফেরত দেওয়া হয়েছে ${MoneyFormatter.formatTaka(summary.totalActualSettledRefundsPaisa)} • আদায় হয়েছে ${MoneyFormatter.formatTaka(summary.totalActualCollectedPaisa)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            Column {
                Text(
                    text = "সদস্যভিত্তিক Settlement অবস্থা",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "হিসাবকৃত প্রাপ্য/বকেয়া এবং প্রকৃত পরিশোধিত টাকা আলাদাভাবে দেখানো হয়েছে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        items(summary.memberSummaries, key = { it.member.id }) { item ->
            MemberSettlementCard(
                item = item,
                canMarkSettled = currentUserRole == UserRole.ORGANIZER && item.remainingToSettlePaisa != 0L,
                onMarkSettled = { onOpenMarkSettled(item) },
            )
        }

        if (tour.settlementRecords.isNotEmpty()) {
            item {
                Text(
                    text = "সম্পন্ন Settlement রেকর্ড (${MoneyFormatter.formatBengaliInt(tour.settlementRecords.size)})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            items(tour.settlementRecords, key = { it.id }) { rec ->
                val memberName = tour.members.firstOrNull { it.id == rec.memberId }?.name ?: "সদস্য"
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (rec.direction == SettlementDirection.REFUND_FROM_FUND) {
                                    "$memberName — রিফান্ড প্রদান সম্পন্ন"
                                } else {
                                    "$memberName — বকেয়া আদায় সম্পন্ন"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${MoneyFormatter.formatDateTime(rec.settledAtMillis)} • নিশ্চিতকারী: ${rec.confirmedBy}\nনোট: ${rec.note}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            text = MoneyFormatter.formatTaka(rec.amountPaisa),
                            containerColor = ext.refundContainer,
                            contentColor = ext.refundText,
                            leadingIcon = Icons.Filled.CheckCircle,
                        )
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Audit Log (পরিবর্তনের পূর্ণ ইতিহাস)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        items(tour.auditLogs, key = { it.id }) { entry ->
            AuditLogCard(entry = entry)
        }
    }
}

@Composable
private fun ReconciliationLine(
    label: String,
    amountPaisa: Long,
    highlight: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (highlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = MoneyFormatter.formatTaka(amountPaisa),
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun MemberSettlementCard(
    item: MemberFinancialSummary,
    canMarkSettled: Boolean,
    onMarkSettled: () -> Unit,
) {
    val ext = LocalTourBondColors.current
    val calcNet = item.calculatedNetPaisa
    val remaining = item.remainingToSettlePaisa
    val settledAbs = abs(item.actualSettledNetPaisa)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settlement_card_${item.member.id}"),
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.member.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (item.member.status == MemberStatus.INACTIVE) {
                    StatusPill(
                        text = "Inactive",
                        containerColor = ext.inactiveContainer,
                        contentColor = ext.inactiveText,
                    )
                }
            }

            val badgeText: String
            val badgeBg: androidx.compose.ui.graphics.Color
            val badgeFg: androidx.compose.ui.graphics.Color
            when {
                item.isFullySettled -> {
                    badgeText = "Settled ✓"
                    badgeBg = ext.refundContainer
                    badgeFg = ext.refundText
                }
                settledAbs > 0L -> {
                    badgeText = "Partial"
                    badgeBg = ext.dueContainer
                    badgeFg = ext.dueText
                }
                else -> {
                    badgeText = "Pending"
                    badgeBg = MaterialTheme.colorScheme.surfaceVariant
                    badgeFg = MaterialTheme.colorScheme.onSurfaceVariant
                }
            }
            StatusPill(text = badgeText, containerColor = badgeBg, contentColor = badgeFg)
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("জমা", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(MoneyFormatter.formatTaka(item.totalContributedPaisa), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            Column {
                Text("মোট খরচ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(MoneyFormatter.formatTaka(item.totalExpenseSharePaisa), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                if (item.personalExpensePaisa > 0L) {
                    Text(
                        text = "Personal ${MoneyFormatter.formatTaka(item.personalExpensePaisa)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.dueText,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (calcNet >= 0L) "হিসাবে প্রাপ্য রিফান্ড" else "হিসাবে বকেয়া",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = MoneyFormatter.formatTaka(abs(calcNet)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (calcNet >= 0L) ext.refundText else ext.dueText,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "প্রকৃত পরিশোধ/ফেরত সম্পন্ন: ${MoneyFormatter.formatTaka(settledAbs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = when {
                        remaining > 0L -> "নিষ্পত্তি বাকি: Common Fund থেকে ফেরত দেবেন ${MoneyFormatter.formatTaka(remaining)}"
                        remaining < 0L -> "নিষ্পত্তি বাকি: Common Fund-এ দেবেন ${MoneyFormatter.formatTaka(-remaining)}"
                        else -> "সকল পাওনা/রিফান্ড নিষ্পত্তি সম্পন্ন"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (remaining == 0L) ext.refundText else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (canMarkSettled) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onMarkSettled,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mark_settled_${item.member.id}"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Mark as Settled", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AuditLogCard(entry: AuditLogEntry) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.actionType.labelEn,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = MoneyFormatter.formatDateTime(entry.timestampMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.summaryBn,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (entry.beforeValue != null || entry.afterValue != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            if (entry.beforeValue != null) append("আগে: ${entry.beforeValue}")
                            if (entry.beforeValue != null && entry.afterValue != null) append("  →  ")
                            if (entry.afterValue != null) append("পরে: ${entry.afterValue}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!entry.reason.isNullOrBlank()) {
                    Text(
                        text = "কারণ: ${entry.reason} • পরিবর্তনকারী: ${entry.actorName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "সম্পাদনাকারী: ${entry.actorName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
