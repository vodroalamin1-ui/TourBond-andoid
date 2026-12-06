package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.FundContribution
import com.example.domain.JoinRequest
import com.example.domain.MemberFinancialSummary
import com.example.domain.MoneyFormatter
import com.example.domain.Tour
import com.example.domain.TourCalculator
import com.example.domain.TourExpense
import com.example.domain.TourMember
import com.example.domain.UserRole
import com.example.ui.components.EmeraldIvoryBackdrop
import com.example.ui.components.FloatingGlassBottomBar
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.state.TourTab
import com.example.ui.theme.LocalTourBondColors

@Composable
fun TourWorkspaceScreen(
    tour: Tour,
    activeTab: TourTab,
    effectiveMemberId: String?,
    currentUserRole: UserRole,
    isOnline: Boolean,
    isSyncing: Boolean,
    unsyncedCount: Int,
    lastConflictNotice: String?,
    onBack: () -> Unit,
    onSelectTab: (TourTab) -> Unit,
    onRetrySync: () -> Unit,
    onDismissConflictNotice: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAddExpense: () -> Unit,
    onOpenAddContribution: () -> Unit,
    onOpenExpenseDetail: (TourExpense) -> Unit,
    onOpenContributionDetail: (FundContribution) -> Unit,
    onToggleMembersLock: () -> Unit,
    onOpenAddMember: () -> Unit,
    onApproveRequest: (JoinRequest) -> Unit,
    onDeclineRequest: (String) -> Unit,
    onOpenDeactivateMember: (TourMember) -> Unit,
    onOpenReactivateMember: (TourMember) -> Unit,
    onOpenMarkSettled: (MemberFinancialSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalTourBondColors.current

    BackHandler {
        if (activeTab != TourTab.OVERVIEW) {
            onSelectTab(TourTab.OVERVIEW)
        } else {
            onBack()
        }
    }

    val summary = remember(tour) { TourCalculator.calculateTourFinancials(tour) }

    EmeraldIvoryBackdrop(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tour_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to My Tours",
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = tour.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (tour.isMembersLocked) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = "Members Locked",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 2.dp),
                                    )
                                }
                                if (tour.isCompleted) {
                                    StatusPill(
                                        text = "Completed",
                                        containerColor = ext.refundContainer,
                                        contentColor = ext.refundText,
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "${tour.destination} • ${tour.dateRangeLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val syncPillModifier = Modifier
                            .testTag("workspace_sync_pill")
                            .then(
                                if (isOnline && unsyncedCount > 0 && !isSyncing) {
                                    Modifier.clickable(onClick = onRetrySync)
                                } else {
                                    Modifier
                                },
                            )
                        when {
                            !isOnline -> StatusPill(
                                text = "Offline",
                                containerColor = ext.dueContainer,
                                contentColor = ext.dueText,
                                leadingIcon = Icons.Filled.CloudOff,
                                modifier = syncPillModifier,
                            )
                            isSyncing -> StatusPill(
                                text = "Syncing",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                                leadingIcon = Icons.Filled.CloudSync,
                                modifier = syncPillModifier,
                            )
                            unsyncedCount > 0 || tour.hasPendingLocalChanges -> StatusPill(
                                text = if (unsyncedCount > 0) {
                                    "Pending (${MoneyFormatter.formatBengaliInt(unsyncedCount)})"
                                } else {
                                    "Pending"
                                },
                                containerColor = ext.dueContainer,
                                contentColor = ext.dueText,
                                leadingIcon = Icons.Filled.CloudSync,
                                modifier = syncPillModifier,
                            )
                            else -> StatusPill(
                                text = "Synced",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                                leadingIcon = Icons.Filled.CloudDone,
                                modifier = syncPillModifier,
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tour_invite_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Invite Members",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tour_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                if (!lastConflictNotice.isNullOrBlank()) {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("workspace_conflict_banner"),
                        cornerRadius = 14.dp,
                        contentPadding = 10.dp,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = lastConflictNotice,
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.dueText,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onDismissConflictNotice) {
                                Text("OK")
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.weight(1f),
                    label = "tourTabTransition",
                ) { tab ->
                    when (tab) {
                        TourTab.OVERVIEW -> OverviewTab(
                            tour = tour,
                            summary = summary,
                            effectiveMemberId = effectiveMemberId,
                            currentUserRole = currentUserRole,
                            onAddExpense = onOpenAddExpense,
                            onAddContribution = onOpenAddContribution,
                            onSeeAllTransactions = { onSelectTab(TourTab.TRANSACTIONS) },
                            onOpenExpenseDetail = onOpenExpenseDetail,
                        )
                        TourTab.TRANSACTIONS -> TransactionsTab(
                            tour = tour,
                            currentUserRole = currentUserRole,
                            onAddExpense = onOpenAddExpense,
                            onAddContribution = onOpenAddContribution,
                            onOpenExpenseDetail = onOpenExpenseDetail,
                            onOpenContributionDetail = onOpenContributionDetail,
                        )
                        TourTab.MEMBERS -> MembersTab(
                            tour = tour,
                            summary = summary,
                            currentUserRole = currentUserRole,
                            onToggleMembersLock = onToggleMembersLock,
                            onOpenAddMember = onOpenAddMember,
                            onApproveRequest = onApproveRequest,
                            onDeclineRequest = onDeclineRequest,
                            onOpenDeactivateMember = onOpenDeactivateMember,
                            onOpenReactivateMember = onOpenReactivateMember,
                        )
                        TourTab.SETTLEMENT -> SettlementTab(
                            tour = tour,
                            summary = summary,
                            currentUserRole = currentUserRole,
                            onOpenMarkSettled = onOpenMarkSettled,
                        )
                    }
                }
            }

            FloatingGlassBottomBar(
                activeTab = activeTab,
                onSelectTab = onSelectTab,
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .align(Alignment.BottomCenter),
            )
        }
    }
}
