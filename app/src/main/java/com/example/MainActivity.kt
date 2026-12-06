package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.AuthState
import com.example.auth.AuthViewModel
import com.example.domain.JoinRequest
import com.example.domain.MemberFinancialSummary
import com.example.domain.TourExpense
import com.example.domain.TourMember
import com.example.firebase.FirebaseClientProvider
import com.example.ui.components.AddContributionDialog
import com.example.ui.components.AddMemberDialog
import com.example.ui.components.AddOrEditExpenseDialog
import com.example.ui.components.ApproveJoinRequestDialog
import com.example.ui.components.ContributionDetailDialog
import com.example.ui.components.CreateTourDialog
import com.example.ui.components.DeactivateMemberDialog
import com.example.ui.components.DeleteExpenseDialog
import com.example.ui.components.JoinTourDialog
import com.example.ui.components.MarkSettledDialog
import com.example.ui.components.ReactivateMemberDialog
import com.example.ui.components.TourSettingsDialog
import com.example.ui.components.TransactionDetailDialog
import com.example.ui.screens.MyToursScreen
import com.example.ui.screens.TourWorkspaceScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.state.AppScreen
import com.example.ui.state.TourBondViewModel
import com.example.ui.state.TourBondViewModelFactory
import com.example.ui.theme.DeepEmerald
import com.example.ui.theme.EmeraldRich
import com.example.ui.theme.TourBondTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        FirebaseClientProvider.getFirestore(applicationContext)
        setContent {
            TourBondTheme {
                TourBondApp()
            }
        }
    }
}

@Composable
fun TourBondApp(
    authViewModel: AuthViewModel = viewModel(),
) {
    val context = LocalContext.current
    val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
    var showLaunchSplash by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        authViewModel.attemptAutoSignInOnce(context)
        delay(650L)
        showLaunchSplash = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (val state = authUiState.authState) {
            AuthState.Unauthenticated -> {
                WelcomeScreen(
                    isSigningIn = authUiState.isLoading,
                    errorMessage = authUiState.errorMessage,
                    onSignInWithGoogle = { authViewModel.signInWithGoogle(context) },
                )
            }

            is AuthState.Authenticated -> {
                val uid = state.user.uid
                key(uid) {
                    val tourViewModel: TourBondViewModel = viewModel(
                        key = uid,
                        factory = TourBondViewModelFactory.create(
                            context = context,
                            authenticatedUser = state.user,
                        ),
                    )
                    AuthenticatedTourBondApp(
                        viewModel = tourViewModel,
                        onSignOut = {
                            tourViewModel.prepareSignOut {
                                authViewModel.signOut(context)
                            }
                        },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showLaunchSplash,
            enter = fadeIn(),
            exit = fadeOut(animationSpec = tween(durationMillis = 320)),
        ) {
            TourBondSplashOverlay()
        }
    }
}

@Composable
private fun TourBondSplashOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(DeepEmerald, EmeraldRich),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_tourbond_symbol_1796522726162),
                contentDescription = "TourBond Logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(26.dp)),
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "TourBond",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "ভ্রমণের আনন্দ একসাথে, হিসাব থাকুক শতভাগ স্বচ্ছ",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun AuthenticatedTourBondApp(
    viewModel: TourBondViewModel,
    onSignOut: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showCreateTour by remember { mutableStateOf(false) }
    var showJoinTour by remember { mutableStateOf(false) }
    var showAddExpense by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<TourExpense?>(null) }
    var deletingExpense by remember { mutableStateOf<TourExpense?>(null) }
    var detailExpenseId by remember { mutableStateOf<String?>(null) }
    var detailContributionId by remember { mutableStateOf<String?>(null) }
    var showAddContribution by remember { mutableStateOf(false) }
    var showAddMember by remember { mutableStateOf(false) }
    var approvingJoinRequest by remember { mutableStateOf<JoinRequest?>(null) }
    var deactivatingMember by remember { mutableStateOf<TourMember?>(null) }
    var reactivatingMember by remember { mutableStateOf<TourMember?>(null) }
    var settlingMemberSummary by remember { mutableStateOf<MemberFinancialSummary?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    LaunchedEffect(uiState.createTourSuccessTick) {
        if (uiState.createTourSuccessTick > 0) {
            showCreateTour = false
        }
    }

    LaunchedEffect(uiState.joinTourSuccessTick) {
        if (uiState.joinTourSuccessTick > 0) {
            showJoinTour = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = uiState.currentScreen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "appScreenTransition",
        ) { screen ->
            when (screen) {
                AppScreen.MY_TOURS -> MyToursScreen(
                    uiState = uiState,
                    onOpenTour = { tourId -> viewModel.openTour(tourId) },
                    onOpenCreateTour = {
                        viewModel.clearCreateTourError()
                        showCreateTour = true
                    },
                    onOpenJoinTour = {
                        viewModel.clearJoinTourError()
                        showJoinTour = true
                    },
                    onRetrySync = { viewModel.retryPendingSync() },
                    onDismissJoinNotice = { viewModel.dismissPendingJoinRequestNotice() },
                    onSignOut = onSignOut,
                )

                AppScreen.TOUR_WORKSPACE -> {
                    val tour = uiState.selectedTour
                    if (tour != null) {
                        TourWorkspaceScreen(
                            tour = tour,
                            activeTab = uiState.activeTab,
                            effectiveMemberId = uiState.effectiveUserMemberId,
                            currentUserRole = uiState.currentUserRole,
                            isOnline = uiState.isOnline,
                            isSyncing = uiState.isSyncing,
                            unsyncedCount = uiState.syncSummary.totalUnsyncedCount,
                            lastConflictNotice = uiState.lastConflictNotice,
                            onBack = { viewModel.navigateBackToTours() },
                            onSelectTab = { tab -> viewModel.selectTab(tab) },
                            onRetrySync = { viewModel.retryPendingSync() },
                            onDismissConflictNotice = { viewModel.dismissConflictNotice() },
                            onOpenSettings = { showSettings = true },
                            onOpenAddExpense = { showAddExpense = true },
                            onOpenAddContribution = { showAddContribution = true },
                            onOpenExpenseDetail = { exp -> detailExpenseId = exp.id },
                            onOpenContributionDetail = { contrib -> detailContributionId = contrib.id },
                            onToggleMembersLock = { viewModel.toggleMembersLock() },
                            onOpenAddMember = { showAddMember = true },
                            onApproveRequest = { req -> approvingJoinRequest = req },
                            onDeclineRequest = { reqId -> viewModel.declineJoinRequest(reqId) },
                            onOpenDeactivateMember = { member -> deactivatingMember = member },
                            onOpenReactivateMember = { member -> reactivatingMember = member },
                            onOpenMarkSettled = { summary -> settlingMemberSummary = summary },
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp, start = 16.dp, end = 16.dp),
        )
    }

    if (showCreateTour) {
        CreateTourDialog(
            isSubmitting = uiState.isCreatingTour,
            errorMessage = uiState.createTourError,
            onDismiss = {
                viewModel.clearCreateTourError()
                showCreateTour = false
            },
            onCreate = { name, destination, dates ->
                viewModel.createTour(name, destination, dates)
            },
        )
    }

    if (showJoinTour) {
        JoinTourDialog(
            defaultMemberName = uiState.userName,
            isOnline = uiState.isOnline,
            isSubmitting = uiState.isJoiningTour,
            errorMessage = uiState.joinTourError,
            onDismiss = {
                viewModel.clearJoinTourError()
                showJoinTour = false
            },
            onJoin = { code, name ->
                viewModel.joinTourByCode(code, name)
            },
        )
    }

    val activeTour = uiState.selectedTour
    if (activeTour != null) {
        if (showAddExpense || editingExpense != null) {
            val targetEdit = editingExpense
            AddOrEditExpenseDialog(
                tour = activeTour,
                editingExpense = targetEdit,
                onDismiss = {
                    showAddExpense = false
                    editingExpense = null
                },
                onSubmit = { title, expenseType, beneficiaryMemberId, category, amountPaisa, timestampMillis, note, reason ->
                    if (targetEdit == null) {
                        viewModel.addExpense(
                            title = title,
                            expenseType = expenseType,
                            beneficiaryMemberId = beneficiaryMemberId,
                            category = category,
                            amountPaisa = amountPaisa,
                            timestampMillis = timestampMillis,
                            note = note,
                        )
                    } else {
                        viewModel.editExpense(
                            expenseId = targetEdit.id,
                            newTitle = title,
                            newExpenseType = expenseType,
                            newBeneficiaryMemberId = beneficiaryMemberId,
                            newCategory = category,
                            newAmountPaisa = amountPaisa,
                            newTimestampMillis = timestampMillis,
                            newNote = note,
                            reason = reason,
                        )
                    }
                    showAddExpense = false
                    editingExpense = null
                },
            )
        }

        val currentDetailExpense = detailExpenseId?.let { id ->
            activeTour.expenses.firstOrNull { it.id == id }
        }
        if (currentDetailExpense != null) {
            TransactionDetailDialog(
                tour = activeTour,
                expense = currentDetailExpense,
                currentUserRole = uiState.currentUserRole,
                onDismiss = { detailExpenseId = null },
                onEdit = {
                    detailExpenseId = null
                    editingExpense = currentDetailExpense
                },
                onDelete = {
                    detailExpenseId = null
                    deletingExpense = currentDetailExpense
                },
            )
        }

        val currentDetailContribution = detailContributionId?.let { id ->
            activeTour.contributions.firstOrNull { it.id == id }
        }
        if (currentDetailContribution != null) {
            ContributionDetailDialog(
                tour = activeTour,
                contribution = currentDetailContribution,
                onDismiss = { detailContributionId = null },
            )
        }

        val targetDelete = deletingExpense
        if (targetDelete != null) {
            DeleteExpenseDialog(
                expense = targetDelete,
                onDismiss = { deletingExpense = null },
                onConfirmDelete = { reason ->
                    viewModel.deleteExpense(targetDelete.id, reason)
                    deletingExpense = null
                },
            )
        }

        if (showAddContribution) {
            AddContributionDialog(
                tour = activeTour,
                onDismiss = { showAddContribution = false },
                onSubmit = { memberId, amountPaisa, note, timestampMillis ->
                    viewModel.addContribution(memberId, amountPaisa, note, timestampMillis)
                    showAddContribution = false
                },
            )
        }

        if (showAddMember) {
            AddMemberDialog(
                tour = activeTour,
                onDismiss = { showAddMember = false },
                onAdd = { name, effectiveJoinedAt ->
                    viewModel.addMemberDirectly(name, effectiveJoinedAt)
                    showAddMember = false
                },
            )
        }

        val targetApproveRequest = approvingJoinRequest
        if (targetApproveRequest != null) {
            ApproveJoinRequestDialog(
                tour = activeTour,
                request = targetApproveRequest,
                onDismiss = { approvingJoinRequest = null },
                onApproveNewMember = { effectiveJoinedAt ->
                    viewModel.approveJoinRequest(targetApproveRequest.id, effectiveJoinedAt)
                    approvingJoinRequest = null
                },
                onLinkExistingMember = { existingMemberId ->
                    viewModel.linkManualMemberToJoinRequest(existingMemberId, targetApproveRequest.id)
                    approvingJoinRequest = null
                },
            )
        }

        val targetDeactivate = deactivatingMember
        if (targetDeactivate != null) {
            DeactivateMemberDialog(
                member = targetDeactivate,
                onDismiss = { deactivatingMember = null },
                onConfirm = { effectiveTime, reason ->
                    viewModel.deactivateMember(targetDeactivate.id, effectiveTime, reason)
                    deactivatingMember = null
                },
            )
        }

        val targetReactivate = reactivatingMember
        if (targetReactivate != null) {
            ReactivateMemberDialog(
                member = targetReactivate,
                onDismiss = { reactivatingMember = null },
                onConfirm = { newName, effectiveTime, reason ->
                    viewModel.reactivateMemberAsNewPeriod(
                        previousMemberId = targetReactivate.id,
                        newDisplayName = newName,
                        effectiveJoinedAtMillis = effectiveTime,
                        reason = reason,
                    )
                    reactivatingMember = null
                },
            )
        }

        val targetSettle = settlingMemberSummary
        if (targetSettle != null) {
            MarkSettledDialog(
                summary = targetSettle,
                onDismiss = { settlingMemberSummary = null },
                onConfirm = { direction, amountPaisa, note ->
                    viewModel.markMemberSettled(targetSettle.member.id, direction, amountPaisa, note)
                    settlingMemberSummary = null
                },
            )
        }

        if (showSettings) {
            TourSettingsDialog(
                tour = activeTour,
                currentUserRole = uiState.currentUserRole,
                isOnline = uiState.isOnline,
                pendingSyncCount = uiState.syncSummary.totalUnsyncedCount,
                onDismiss = { showSettings = false },
                onToggleCompleted = { viewModel.toggleTourCompleted() },
                onCopyMessage = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
            )
        }
    }
}
