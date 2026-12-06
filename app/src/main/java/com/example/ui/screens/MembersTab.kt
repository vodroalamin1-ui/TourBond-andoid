package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.JoinRequest
import com.example.domain.MemberFinancialSummary
import com.example.domain.MemberStatus
import com.example.domain.MoneyFormatter
import com.example.domain.Tour
import com.example.domain.TourFinancialSummary
import com.example.domain.TourMember
import com.example.domain.UserRole
import com.example.ui.components.GlassCard
import com.example.ui.components.MemberInitialAvatar
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalTourBondColors

@Composable
fun MembersTab(
    tour: Tour,
    summary: TourFinancialSummary,
    currentUserRole: UserRole,
    onToggleMembersLock: () -> Unit,
    onOpenAddMember: () -> Unit,
    onApproveRequest: (JoinRequest) -> Unit,
    onDeclineRequest: (String) -> Unit,
    onOpenDeactivateMember: (TourMember) -> Unit,
    onOpenReactivateMember: (TourMember) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeSummaries = summary.memberSummaries.filter { it.member.status == MemberStatus.ACTIVE }
    val inactiveSummaries = summary.memberSummaries.filter { it.member.status == MemberStatus.INACTIVE }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (tour.isMembersLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = if (tour.isMembersLocked) "Members Locked" else "Members Unlocked",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (tour.isMembersLocked) {
                                    "নতুন সদস্য যোগ বা বাদ দিতে Organizer-এর অনুমোদন লাগবে। পূর্বের খরচের হিসাব এতে বদলাবে না।"
                                } else {
                                    "সদস্য তালিকা খোলা আছে। যোগদান ও পরিবর্তনের কার্যকর সময় সংরক্ষণ হবে।"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (currentUserRole == UserRole.ORGANIZER) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onToggleMembersLock,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_members_lock_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = if (tour.isMembersLocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (tour.isMembersLocked) "Unlock" else "Lock List",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Button(
                            onClick = onOpenAddMember,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("add_member_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PersonAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Add Member",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (tour.pendingRequests.isNotEmpty() && currentUserRole == UserRole.ORGANIZER) {
            item {
                Text(
                    text = "অনুমোদনের অপেক্ষায় (Pending Requests)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            items(tour.pendingRequests, key = { it.id }) { req ->
                val ext = LocalTourBondColors.current
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = req.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "অনুরোধ: ${MoneyFormatter.formatDateTime(req.requestedAtMillis)}\nঅনুমোদনের পর থেকে নতুন খরচে যুক্ত হবেন",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { onDeclineRequest(req.id) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("decline_request_${req.id}"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Decline", modifier = Modifier.size(16.dp))
                            }
                            Button(
                                onClick = { onApproveRequest(req) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("approve_request_${req.id}"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ext.refundText),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Approve", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Active Members (${MoneyFormatter.formatBengaliInt(activeSummaries.size)})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        items(activeSummaries, key = { it.member.id }) { item ->
            MemberSummaryCard(
                item = item,
                canDeactivate = currentUserRole == UserRole.ORGANIZER && item.member.role != UserRole.ORGANIZER,
                canReactivate = false,
                onDeactivate = { onOpenDeactivateMember(item.member) },
                onReactivate = {},
            )
        }

        if (inactiveSummaries.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Inactive Members (${MoneyFormatter.formatBengaliInt(inactiveSummaries.size)})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "নিষ্ক্রিয় সদস্যদের পূর্বের জমা, খরচের ভাগ ও রিফান্ড ইতিহাস স্থায়ীভাবে সংরক্ষিত থাকে। পুনরায় যুক্ত করতে Rejoin ব্যবহার করুন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(inactiveSummaries, key = { it.member.id }) { item ->
                MemberSummaryCard(
                    item = item,
                    canDeactivate = false,
                    canReactivate = currentUserRole == UserRole.ORGANIZER,
                    onDeactivate = {},
                    onReactivate = { onOpenReactivateMember(item.member) },
                )
            }
        }
    }
}

@Composable
private fun MemberSummaryCard(
    item: MemberFinancialSummary,
    canDeactivate: Boolean,
    canReactivate: Boolean,
    onDeactivate: () -> Unit,
    onReactivate: () -> Unit,
) {
    val ext = LocalTourBondColors.current
    val member = item.member
    val isInactive = member.status == MemberStatus.INACTIVE

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("member_card_${member.id}"),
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
                MemberInitialAvatar(
                    name = member.name,
                    isOrganizer = member.role == UserRole.ORGANIZER,
                    isInactive = isInactive,
                )
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = member.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        StatusPill(
                            text = if (isInactive) "Inactive" else member.role.labelEn,
                            containerColor = when {
                                isInactive -> ext.inactiveContainer
                                member.role == UserRole.ORGANIZER -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = when {
                                isInactive -> ext.inactiveText
                                member.role == UserRole.ORGANIZER -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        if (member.uid.isNullOrBlank()) {
                            StatusPill(
                                text = "অফলাইন সদস্য",
                                containerColor = ext.dueContainer,
                                contentColor = ext.dueText,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isInactive && member.deactivatedAtMillis != null) {
                            "যোগদান: ${MoneyFormatter.formatDateTime(member.joinedAtMillis)}\nনিষ্ক্রিয়: ${MoneyFormatter.formatDateTime(member.deactivatedAtMillis)}"
                        } else {
                            "যোগদান (Effective): ${MoneyFormatter.formatDateTime(member.joinedAtMillis)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (canDeactivate) {
                TextButton(
                    onClick = onDeactivate,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("deactivate_member_${member.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PersonOff,
                        contentDescription = "Deactivate Member",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Deactivate",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else if (canReactivate) {
                TextButton(
                    onClick = onReactivate,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reactivate_member_${member.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Reactivate Member",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Rejoin",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "মোট জমা",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = MoneyFormatter.formatTaka(item.totalContributedPaisa),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(modifier = Modifier.weight(1.1f)) {
                Text(
                    text = "মোট খরচের দায়",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = MoneyFormatter.formatTaka(item.totalExpenseSharePaisa),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (item.personalExpensePaisa > 0L) {
                    Text(
                        text = "Tour ${MoneyFormatter.formatTaka(item.tourExpenseSharePaisa)} + Personal ${MoneyFormatter.formatTaka(item.personalExpensePaisa)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.dueText,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1.1f),
                horizontalAlignment = Alignment.End,
            ) {
                val net = item.calculatedNetPaisa
                Text(
                    text = when {
                        net > 0L -> "হিসাবে ফেরত পাবেন"
                        net < 0L -> "হিসাবে দিতে হবে"
                        else -> "ব্যালেন্স"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = when {
                        net > 0L -> MoneyFormatter.formatTaka(net)
                        net < 0L -> MoneyFormatter.formatTaka(-net)
                        else -> "৳ ০"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (net >= 0L) ext.refundText else ext.dueText,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
