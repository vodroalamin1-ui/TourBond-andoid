package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.MoneyFormatter
import com.example.domain.Tour
import com.example.domain.TourCalculator
import com.example.domain.UserRole
import com.example.ui.components.EmeraldIvoryBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.components.TBMonogramMark
import com.example.ui.state.TourBondUiState
import com.example.ui.theme.LocalTourBondColors

@Composable
fun MyToursScreen(
    uiState: TourBondUiState,
    onOpenTour: (String) -> Unit,
    onOpenCreateTour: () -> Unit,
    onOpenJoinTour: () -> Unit,
    onRetrySync: () -> Unit,
    onDismissJoinNotice: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalTourBondColors.current
    val activeTours = uiState.tours.filter { !it.isCompleted }
    val completedTours = uiState.tours.filter { it.isCompleted }
    val hasFailedSync = uiState.syncSummary.failedRetryableCount > 0 ||
        uiState.syncSummary.conflictCount > 0 ||
        uiState.syncSummary.authBlockedCount > 0 ||
        uiState.syncSummary.permissionDeniedCount > 0 ||
        !uiState.syncErrorMessage.isNullOrBlank()

    EmeraldIvoryBackdrop(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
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
                            TBMonogramMark(size = 34.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "My Tours",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = "স্বাগতম, ${uiState.userName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            when {
                                !uiState.isOnline -> StatusPill(
                                    text = "Offline",
                                    containerColor = ext.dueContainer,
                                    contentColor = ext.dueText,
                                    leadingIcon = Icons.Filled.CloudOff,
                                    modifier = Modifier.testTag("sync_status_pill_offline"),
                                )
                                uiState.isSyncing -> StatusPill(
                                    text = "Syncing...",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                    leadingIcon = Icons.Filled.CloudSync,
                                    modifier = Modifier.testTag("sync_status_pill_syncing"),
                                )
                                uiState.syncSummary.totalUnsyncedCount > 0 -> StatusPill(
                                    text = "Pending (${MoneyFormatter.formatBengaliInt(uiState.syncSummary.totalUnsyncedCount)})",
                                    containerColor = ext.dueContainer,
                                    contentColor = ext.dueText,
                                    leadingIcon = Icons.Filled.CloudSync,
                                    modifier = Modifier.testTag("sync_status_pill_pending"),
                                )
                                else -> StatusPill(
                                    text = "Synced",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                    leadingIcon = Icons.Filled.CloudDone,
                                    modifier = Modifier.testTag("sync_status_pill_synced"),
                                )
                            }
                            IconButton(
                                onClick = onSignOut,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sign_out_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = "Sign Out",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (!uiState.isOnline || hasFailedSync) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sync_banner_card"),
                            cornerRadius = 16.dp,
                            contentPadding = 12.dp,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            !uiState.isOnline -> "অফলাইন মোড চালু আছে"
                                            uiState.syncSummary.permissionDeniedCount > 0 -> "অনুমতিজনিত Sync সমস্যা"
                                            uiState.syncSummary.conflictCount > 0 -> "Sync কনফ্লিক্ট পাওয়া গেছে"
                                            else -> "Sync পুনরায় চেষ্টা প্রয়োজন"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ext.dueText,
                                    )
                                    Text(
                                        text = when {
                                            !uiState.isOnline ->
                                                "নতুন ট্যুর তৈরি করলে লোকালি সংরক্ষিত থাকবে এবং অনলাইন হলে স্বয়ংক্রিয়ভাবে Sync হবে।"
                                            !uiState.syncErrorMessage.isNullOrBlank() ->
                                                uiState.syncErrorMessage
                                            else ->
                                                uiState.syncSummary.lastErrorMessage
                                                    ?: "${MoneyFormatter.formatBengaliInt(uiState.syncSummary.totalUnsyncedCount)} টি পরিবর্তন Sync-এর অপেক্ষায় আছে।"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (uiState.isOnline && (hasFailedSync || uiState.syncSummary.totalUnsyncedCount > 0)) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    TextButton(
                                        onClick = onRetrySync,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("retry_sync_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = "Retry Sync",
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Retry")
                                    }
                                }
                            }
                        }
                    }
                }

                val joinNotice = uiState.pendingJoinRequestNotice
                if (joinNotice != null) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("join_request_notice_card"),
                            cornerRadius = 16.dp,
                            contentPadding = 12.dp,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.HourglassTop,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = joinNotice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onDismissJoinNotice) {
                                    Text("OK")
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onOpenCreateTour,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("create_tour_button"),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Create Tour",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenJoinTour,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("join_tour_button"),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GroupAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Join via Code",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (uiState.isLoadingTours) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("my_tours_loading"),
                            contentPadding = 24.dp,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = "আপনার ট্যুরগুলো লোড হচ্ছে...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else if (uiState.tours.isEmpty()) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("my_tours_empty_state"),
                            contentPadding = 24.dp,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Explore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                                Text(
                                    text = "এখনো কোনো ট্যুর নেই",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (uiState.isOnline && !uiState.isInitialRemoteSyncComplete) {
                                        "ক্লাউড থেকে আপনার ট্যুর খোঁজা হচ্ছে, অথবা নিচের বাটন থেকে নতুন ট্যুর তৈরি করুন।"
                                    } else {
                                        "উপরের “Create Tour” থেকে নতুন ট্যুর শুরু করুন অথবা বন্ধুর Invite Code দিয়ে “Join via Code” চাপুন।"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (activeTours.isNotEmpty()) {
                    item {
                        Text(
                            text = "চলমান ট্যুর (Active Tours)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    items(activeTours, key = { it.id }) { tour ->
                        TourSummaryCard(
                            tour = tour,
                            userUid = uiState.userUid,
                            onClick = { onOpenTour(tour.id) },
                        )
                    }
                }

                if (completedTours.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "সম্পন্ন ট্যুর (Completed)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(completedTours, key = { it.id }) { tour ->
                        TourSummaryCard(
                            tour = tour,
                            userUid = uiState.userUid,
                            onClick = { onOpenTour(tour.id) },
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun TourSummaryCard(
    tour: Tour,
    userUid: String,
    onClick: () -> Unit,
) {
    val ext = LocalTourBondColors.current
    val summary = TourCalculator.calculateTourFinancials(tour)
    val actualRole = if (tour.organizerUid == userUid) UserRole.ORGANIZER else UserRole.MEMBER
    val effectiveMemberId = tour.currentUserMemberId.takeIf { it.isNotBlank() }
        ?: tour.uidToMemberId[userUid]
        ?: tour.members.firstOrNull { it.uid == userUid }?.id
    val mySummary = summary.memberSummaries.firstOrNull { it.member.id == effectiveMemberId }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tour_card_${tour.id}"),
        onClick = onClick,
        contentPadding = 16.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tour.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = tour.destination,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = tour.dateRangeLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = actualRole.labelEn,
                containerColor = if (actualRole == UserRole.ORGANIZER) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (actualRole == UserRole.ORGANIZER) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Common Fund ব্যালেন্স",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = MoneyFormatter.formatTaka(summary.remainingFundPaisa),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "মোট খরচ: ${MoneyFormatter.formatTaka(summary.totalExpensesPaisa)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (tour.hasPendingLocalChanges) {
                        StatusPill(
                            text = "Sync Pending",
                            containerColor = ext.dueContainer,
                            contentColor = ext.dueText,
                            leadingIcon = Icons.Filled.CloudSync,
                        )
                    }
                    if (tour.isMembersLocked) {
                        StatusPill(
                            text = "Locked",
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            leadingIcon = Icons.Filled.Lock,
                        )
                    }
                    if (tour.isCompleted) {
                        StatusPill(
                            text = "Completed",
                            containerColor = ext.refundContainer,
                            contentColor = ext.refundText,
                            leadingIcon = Icons.Filled.Verified,
                        )
                    } else if (mySummary != null) {
                        val net = mySummary.remainingToSettlePaisa
                        val pillText = when {
                            net > 0L -> "ফেরত পাবেন ${MoneyFormatter.formatTaka(net)}"
                            net < 0L -> "দিতে হবে ${MoneyFormatter.formatTaka(-net)}"
                            else -> "হিসাব সমান"
                        }
                        StatusPill(
                            text = pillText,
                            containerColor = if (net >= 0L) ext.refundContainer else ext.dueContainer,
                            contentColor = if (net >= 0L) ext.refundText else ext.dueText,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${MoneyFormatter.formatBengaliInt(summary.activeMemberCount)} জন Active • Invite: ${tour.inviteCode}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Open Tour",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
