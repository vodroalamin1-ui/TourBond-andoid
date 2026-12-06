package com.example.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.AuthenticatedUser
import com.example.data.remote.FirestoreErrorHandler
import com.example.data.remote.TourRemoteDataSource
import com.example.data.repository.InviteCodeGenerator
import com.example.data.repository.TourBondRepository
import com.example.data.sync.NetworkStatusProvider
import com.example.data.sync.PendingSyncSummary
import com.example.data.sync.SyncErrorKind
import com.example.data.sync.TourRemoteSnapshotSyncer
import com.example.data.sync.TourSyncCoordinator
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseType
import com.example.domain.SettlementDirection
import com.example.domain.Tour
import com.example.domain.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppScreen {
    MY_TOURS,
    TOUR_WORKSPACE,
}

enum class TourTab(val labelEn: String) {
    OVERVIEW("Overview"),
    TRANSACTIONS("Transactions"),
    MEMBERS("Members"),
    SETTLEMENT("Settlement"),
}

data class TourBondUiState(
    val currentScreen: AppScreen = AppScreen.MY_TOURS,
    val activeTab: TourTab = TourTab.OVERVIEW,
    val tours: List<Tour> = emptyList(),
    val selectedTourId: String = "",
    val previewRole: UserRole = UserRole.ORGANIZER,
    val userUid: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val isLoadingTours: Boolean = true,
    val isInitialRemoteSyncComplete: Boolean = false,
    val isOnline: Boolean = true,
    val isSyncing: Boolean = false,
    val syncSummary: PendingSyncSummary = PendingSyncSummary(),
    val syncErrorMessage: String? = null,
    val isCreatingTour: Boolean = false,
    val createTourError: String? = null,
    val createTourSuccessTick: Int = 0,
    val isJoiningTour: Boolean = false,
    val joinTourError: String? = null,
    val joinTourSuccessTick: Int = 0,
    val pendingJoinRequestNotice: String? = null,
    val lastConflictNotice: String? = null,
    val feedbackMessage: String? = null,
) {
    val selectedTour: Tour?
        get() = tours.firstOrNull { it.id == selectedTourId }

    val currentUserRole: UserRole
        get() = selectedTour?.let(::actualRoleFor) ?: UserRole.MEMBER

    val effectiveUserMemberId: String?
        get() {
            val tour = selectedTour ?: return null
            return tour.currentUserMemberId.takeIf { it.isNotBlank() }
                ?: tour.uidToMemberId[userUid]
                ?: tour.members.firstOrNull { it.uid == userUid }?.id
        }

    fun actualRoleFor(tour: Tour): UserRole {
        return if (tour.organizerUid == userUid) UserRole.ORGANIZER else UserRole.MEMBER
    }
}

class TourBondViewModel(
    private val authenticatedUser: AuthenticatedUser,
    private val repository: TourBondRepository,
    private val syncCoordinator: TourSyncCoordinator,
    private val remoteDataSource: TourRemoteDataSource,
    private val snapshotSyncer: TourRemoteSnapshotSyncer,
    private val networkStatusProvider: NetworkStatusProvider,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        TourBondUiState(
            userUid = authenticatedUser.uid,
            userName = authenticatedUser.displayName,
            userEmail = authenticatedUser.email.orEmpty(),
            isOnline = networkStatusProvider.isOnline.value,
        ),
    )
    val uiState: StateFlow<TourBondUiState> = _uiState.asStateFlow()

    private var snapshotCollectionJob: Job? = null
    private var activeSyncJob: Job? = null

    init {
        observeLocalTours()
        observePendingSyncSummary()
        observeNetworkConnectivity()
        observeRemoteSnapshots()
    }

    private fun observeLocalTours() {
        viewModelScope.launch {
            repository.tours
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    _uiState.update {
                        it.copy(
                            isLoadingTours = false,
                            syncErrorMessage = throwable.message ?: "স্থানীয় ডাটাবেজ থেকে ট্যুর লোড করা যায়নি।",
                        )
                    }
                }
                .collect { loadedTours ->
                    _uiState.update { state ->
                        val selectedStillExists = state.selectedTourId.isNotEmpty() &&
                            loadedTours.any { it.id == state.selectedTourId }
                        val nextScreen = if (state.currentScreen == AppScreen.TOUR_WORKSPACE && !selectedStillExists) {
                            AppScreen.MY_TOURS
                        } else {
                            state.currentScreen
                        }
                        val nextSelectedTour = loadedTours.firstOrNull { it.id == state.selectedTourId }
                        state.copy(
                            tours = loadedTours,
                            isLoadingTours = false,
                            selectedTourId = if (selectedStillExists) state.selectedTourId else "",
                            currentScreen = nextScreen,
                            previewRole = nextSelectedTour?.let { state.actualRoleFor(it) } ?: state.previewRole,
                        )
                    }
                }
        }
    }

    private fun observePendingSyncSummary() {
        viewModelScope.launch {
            repository.syncSummary.collect { summary ->
                _uiState.update { state ->
                    state.copy(syncSummary = summary)
                }
            }
        }
    }

    private fun observeNetworkConnectivity() {
        viewModelScope.launch {
            networkStatusProvider.isOnline
                .collect { online ->
                    _uiState.update { it.copy(isOnline = online) }
                    if (online) {
                        triggerFlushPendingSync()
                    }
                }
        }
    }

    private fun observeRemoteSnapshots() {
        snapshotCollectionJob = viewModelScope.launch {
            snapshotSyncer.collectUntilCancelled()
        }
        viewModelScope.launch {
            snapshotSyncer.isInitialSyncComplete.collect { completed ->
                _uiState.update { it.copy(isInitialRemoteSyncComplete = completed) }
            }
        }
        viewModelScope.launch {
            snapshotSyncer.lastSyncError.collect { err ->
                _uiState.update { it.copy(syncErrorMessage = err) }
            }
        }
        viewModelScope.launch {
            snapshotSyncer.recentConflicts.collect { conflicts ->
                val latest = conflicts.lastOrNull()
                if (latest != null) {
                    _uiState.update { it.copy(lastConflictNotice = latest.message) }
                }
            }
        }
    }

    fun openTour(tourId: String) {
        _uiState.update { state ->
            val targetTour = state.tours.firstOrNull { it.id == tourId }
            state.copy(
                selectedTourId = tourId,
                currentScreen = AppScreen.TOUR_WORKSPACE,
                activeTab = TourTab.OVERVIEW,
                previewRole = targetTour?.let { state.actualRoleFor(it) } ?: UserRole.MEMBER,
            )
        }
    }

    fun navigateBackToTours() {
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.MY_TOURS,
                activeTab = TourTab.OVERVIEW,
            )
        }
    }

    fun selectTab(tab: TourTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun setPreviewRole(role: UserRole) {
        val tour = _uiState.value.selectedTour ?: return
        val realRole = _uiState.value.actualRoleFor(tour)
        _uiState.update {
            it.copy(
                previewRole = realRole,
                feedbackMessage = "আপনার ভূমিকা: ${realRole.labelEn}",
            )
        }
    }

    fun consumeFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun clearCreateTourError() {
        _uiState.update { it.copy(createTourError = null) }
    }

    fun clearJoinTourError() {
        _uiState.update { it.copy(joinTourError = null) }
    }

    fun dismissPendingJoinRequestNotice() {
        _uiState.update { it.copy(pendingJoinRequestNotice = null) }
    }

    fun dismissConflictNotice() {
        _uiState.update { it.copy(lastConflictNotice = null) }
    }

    fun createTour(name: String, destination: String, dateRangeLabel: String) {
        if (_uiState.value.isCreatingTour) return
        val cleanName = name.trim()
        val cleanDestination = destination.trim()
        val cleanDates = dateRangeLabel.trim().ifBlank { "আসন্ন তারিখ" }

        if (cleanName.isEmpty() || cleanDestination.isEmpty()) {
            _uiState.update {
                it.copy(createTourError = "ট্যুরের নাম এবং গন্তব্য পূরণ করুন।")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingTour = true, createTourError = null) }
            try {
                val createdTour = repository.createTour(
                    name = cleanName,
                    destination = cleanDestination,
                    dateRangeLabel = cleanDates,
                    organizerName = authenticatedUser.displayName,
                )
                val online = _uiState.value.isOnline
                _uiState.update { state ->
                    state.copy(
                        selectedTourId = createdTour.id,
                        currentScreen = AppScreen.TOUR_WORKSPACE,
                        activeTab = TourTab.OVERVIEW,
                        previewRole = UserRole.ORGANIZER,
                        isCreatingTour = false,
                        createTourError = null,
                        createTourSuccessTick = state.createTourSuccessTick + 1,
                        feedbackMessage = if (online) {
                            "নতুন ট্যুর তৈরি হয়েছে • Invite Code: ${createdTour.inviteCode}"
                        } else {
                            "নতুন ট্যুর অফলাইনে সংরক্ষিত হয়েছে • অনলাইনে এলেই Sync হবে"
                        },
                    )
                }
                if (online) {
                    triggerFlushPendingSync()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCreatingTour = false,
                        createTourError = e.message ?: "ট্যুর তৈরি করা যায়নি। আবার চেষ্টা করুন।",
                    )
                }
            }
        }
    }

    fun joinTourByCode(codeInput: String, memberNameInput: String) {
        if (_uiState.value.isJoiningTour) return
        val normalizedCode = codeInput.trim().uppercase()
        val requesterName = memberNameInput.trim().ifBlank { authenticatedUser.displayName }

        if (!InviteCodeGenerator.isValidInviteCode(normalizedCode)) {
            _uiState.update {
                it.copy(joinTourError = "সঠিক Invite Code দিন (৮–২৪ অক্ষর, যেমন: TB-XXXX-XXXX)।")
            }
            return
        }

        if (!_uiState.value.isOnline) {
            _uiState.update {
                it.copy(joinTourError = "আপনি এখন অফলাইনে আছেন। Invite Code যাচাই করতে ইন্টারনেট সংযোগ প্রয়োজন।")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isJoiningTour = true, joinTourError = null) }

            val lookupResult = remoteDataSource.lookupInvite(normalizedCode)
            val invite = lookupResult.getOrElse { error ->
                val message = mapRemoteJoinError(error, "Invite Code যাচাই করা যায়নি।")
                _uiState.update { it.copy(isJoiningTour = false, joinTourError = message) }
                return@launch
            }

            if (invite == null) {
                _uiState.update {
                    it.copy(
                        isJoiningTour = false,
                        joinTourError = "“$normalizedCode” কোডের কোনো ট্যুর পাওয়া যায়নি।",
                    )
                }
                return@launch
            }

            if (!invite.active) {
                _uiState.update {
                    it.copy(
                        isJoiningTour = false,
                        joinTourError = "এই Invite Code-টি বর্তমানে নিষ্ক্রিয় রয়েছে।",
                    )
                }
                return@launch
            }

            val alreadyInLocalTours = _uiState.value.tours.any { it.id == invite.tourId }
            if (invite.organizerUid == authenticatedUser.uid || alreadyInLocalTours) {
                _uiState.update {
                    it.copy(
                        isJoiningTour = false,
                        joinTourError = "আপনি ইতিমধ্যেই এই ট্যুরের অনুমোদিত সদস্য।",
                    )
                }
                return@launch
            }

            val submitResult = remoteDataSource.submitJoinRequest(
                tourId = invite.tourId,
                inviteCode = normalizedCode,
                organizerUid = invite.organizerUid,
                requesterName = requesterName,
                requesterEmail = authenticatedUser.email,
                requestedAtMillis = clock(),
            )

            submitResult.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            isJoiningTour = false,
                            joinTourError = null,
                            joinTourSuccessTick = state.joinTourSuccessTick + 1,
                            pendingJoinRequestNotice = "কোড $normalizedCode-এ যোগদানের অনুরোধ পাঠানো হয়েছে। Organizer অনুমোদন করলে ট্যুরটি এখানে দেখা যাবে।",
                            feedbackMessage = "যোগদানের অনুরোধ পাঠানো হয়েছে ✓ Organizer-এর অনুমোদনের অপেক্ষায়",
                        )
                    }
                },
                onFailure = { error ->
                    val message = mapRemoteJoinError(error, "যোগদানের অনুরোধ পাঠানো যায়নি।")
                    _uiState.update {
                        it.copy(
                            isJoiningTour = false,
                            joinTourError = message,
                        )
                    }
                },
            )
        }
    }

    fun retryPendingSync() {
        viewModelScope.launch {
            if (!_uiState.value.isOnline) {
                _uiState.update {
                    it.copy(feedbackMessage = "অফলাইন অবস্থায় Sync করা সম্ভব নয়। সংযোগ ফিরে এলে স্বয়ংক্রিয়ভাবে Sync হবে।")
                }
                return@launch
            }
            repository.retryAllFailed()
            triggerFlushPendingSync()
        }
    }

    fun prepareSignOut(onProceed: () -> Unit) {
        viewModelScope.launch {
            snapshotCollectionJob?.cancel()
            activeSyncJob?.cancel()
            runCatching { repository.clearSyncedCacheOnSignOut() }
            onProceed()
        }
    }

    private fun triggerFlushPendingSync() {
        if (activeSyncJob?.isActive == true) return
        activeSyncJob = viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            try {
                syncCoordinator.recoverInterruptedQueue()
                val outcome = syncCoordinator.flushPendingOperations()
                _uiState.update { state ->
                    state.copy(
                        isSyncing = false,
                        syncErrorMessage = outcome.errors.firstOrNull(),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        syncErrorMessage = e.message ?: "Sync ব্যর্থ হয়েছে।",
                    )
                }
            }
        }
    }

    private fun mapRemoteJoinError(error: Throwable, fallback: String): String {
        return when (FirestoreErrorHandler.classifyException(error)) {
            SyncErrorKind.AUTH_EXPIRED -> "সেশন মেয়াদোত্তীর্ণ হয়েছে। অনুগ্রহ করে পুনরায় Google দিয়ে সাইন-ইন করুন।"
            SyncErrorKind.PERMISSION_DENIED -> "অনুরোধটি পাঠানো যায়নি (আপনি ইতিমধ্যে সদস্য হতে পারেন বা Invite অনুমোদিত নয়)।"
            SyncErrorKind.NETWORK_RETRYABLE -> "নেটওয়ার্ক ত্রুটি হয়েছে। ইন্টারনেট সংযোগ যাচাই করে আবার চেষ্টা করুন।"
            SyncErrorKind.VALIDATION_FATAL -> error.message ?: fallback
            SyncErrorKind.CONFLICT -> error.message ?: fallback
        }
    }

    fun addContribution(memberId: String, amountPaisa: Long, note: String, timestampMillis: Long) {
        runOrganizerTourMutation(
            actionLabel = "জমা রেকর্ড",
            successMessageOnline = "সদস্যের জমা যুক্ত হয়েছে ✓",
            successMessageOffline = "জমা অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.addContribution(
                tourId = tour.id,
                memberId = memberId,
                amountPaisa = amountPaisa,
                timestampMillis = timestampMillis,
                note = note,
                recordedByName = authenticatedUser.displayName,
            )
        }
    }

    fun addExpense(
        title: String,
        expenseType: ExpenseType,
        beneficiaryMemberId: String?,
        category: ExpenseCategory,
        amountPaisa: Long,
        timestampMillis: Long,
        note: String,
    ) {
        runOrganizerTourMutation(
            actionLabel = "খরচ যুক্ত",
            successMessageOnline = "নতুন খরচ যুক্ত হয়েছে ✓",
            successMessageOffline = "খরচ অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.addExpense(
                tourId = tour.id,
                title = title,
                expenseType = expenseType,
                beneficiaryMemberId = beneficiaryMemberId,
                category = category,
                amountPaisa = amountPaisa,
                timestampMillis = timestampMillis,
                note = note,
                createdByName = authenticatedUser.displayName,
            )
        }
    }

    fun editExpense(
        expenseId: String,
        newTitle: String,
        newExpenseType: ExpenseType,
        newBeneficiaryMemberId: String?,
        newCategory: ExpenseCategory,
        newAmountPaisa: Long,
        newTimestampMillis: Long,
        newNote: String,
        reason: String,
    ) {
        runOrganizerTourMutation(
            actionLabel = "খরচ সম্পাদনা",
            successMessageOnline = "খরচ আপডেট হয়েছে (Audit History সংরক্ষিত) ✓",
            successMessageOffline = "সম্পাদনা অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.editExpense(
                tourId = tour.id,
                expenseId = expenseId,
                title = newTitle,
                expenseType = newExpenseType,
                beneficiaryMemberId = newBeneficiaryMemberId,
                category = newCategory,
                amountPaisa = newAmountPaisa,
                timestampMillis = newTimestampMillis,
                note = newNote,
                reason = reason,
            )
        }
    }

    fun deleteExpense(expenseId: String, reason: String) {
        runOrganizerTourMutation(
            actionLabel = "খরচ বাতিল",
            successMessageOnline = "খরচ বাতিল করা হয়েছে (Audit History সংরক্ষিত) ✓",
            successMessageOffline = "বাতিলের তথ্য অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.softDeleteExpense(
                tourId = tour.id,
                expenseId = expenseId,
                reason = reason,
            )
        }
    }

    fun toggleMembersLock() {
        val tour = _uiState.value.selectedTour
        val nextLocked = !(tour?.isMembersLocked ?: false)
        runOrganizerTourMutation(
            actionLabel = "সদস্য তালিকা লক পরিবর্তন",
            successMessageOnline = if (nextLocked) {
                "সদস্য তালিকা লক করা হয়েছে ✓"
            } else {
                "সদস্য তালিকা আনলক করা হয়েছে ✓"
            },
            successMessageOffline = "লক পরিবর্তন অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { activeTour ->
            repository.toggleMembersLock(
                tourId = activeTour.id,
                locked = !activeTour.isMembersLocked,
            )
        }
    }

    fun addMemberDirectly(name: String, effectiveJoinedAtMillis: Long) {
        runOrganizerTourMutation(
            actionLabel = "নতুন সদস্য যোগ",
            successMessageOnline = "নতুন সদস্য যুক্ত করা হয়েছে ✓",
            successMessageOffline = "সদস্য অফলাইনে যুক্ত হয়েছেন • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.addManualMember(
                tourId = tour.id,
                name = name,
                joinedAtMillis = effectiveJoinedAtMillis,
            )
        }
    }

    fun approveJoinRequest(requestId: String, effectiveJoinedAtMillis: Long = clock()) {
        runOrganizerTourMutation(
            actionLabel = "অনুরোধ অনুমোদন",
            successMessageOnline = "যোগদানের অনুরোধ অনুমোদিত হয়েছে ✓",
            successMessageOffline = "অনুমোদন অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.approveNewMemberFromJoinRequest(
                tourId = tour.id,
                requestId = requestId,
                joinedAtMillis = effectiveJoinedAtMillis,
            )
        }
    }

    fun linkManualMemberToJoinRequest(memberId: String, requestId: String) {
        runOrganizerTourMutation(
            actionLabel = "অফলাইন সদস্য লিংক",
            successMessageOnline = "পূর্বের অফলাইন সদস্যের সাথে Google অ্যাকাউন্ট যুক্ত হয়েছে ✓",
            successMessageOffline = "লিংকিং অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.linkManualMemberToJoinRequest(
                tourId = tour.id,
                memberId = memberId,
                requestId = requestId,
            )
        }
    }

    fun declineJoinRequest(requestId: String) {
        runOrganizerTourMutation(
            actionLabel = "অনুরোধ বাতিল",
            successMessageOnline = "যোগদানের অনুরোধ প্রত্যাখ্যান করা হয়েছে",
            successMessageOffline = "প্রত্যাখ্যান অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.rejectJoinRequest(
                tourId = tour.id,
                requestId = requestId,
            )
        }
    }

    fun deactivateMember(memberId: String, effectiveDeactivatedAtMillis: Long, reason: String) {
        runOrganizerTourMutation(
            actionLabel = "সদস্য নিষ্ক্রিয়",
            successMessageOnline = "সদস্য নিষ্ক্রিয় করা হয়েছে (পূর্বের হিসাব অপরিবর্তিত) ✓",
            successMessageOffline = "নিষ্ক্রিয় করার তথ্য অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.deactivateMember(
                tourId = tour.id,
                memberId = memberId,
                deactivatedAtMillis = effectiveDeactivatedAtMillis,
                reason = reason,
            )
        }
    }

    fun reactivateMemberAsNewPeriod(
        previousMemberId: String,
        newDisplayName: String,
        effectiveJoinedAtMillis: Long,
        reason: String,
    ) {
        runOrganizerTourMutation(
            actionLabel = "সদস্য পুনঃসক্রিয়",
            successMessageOnline = "সদস্যকে নতুন সক্রিয় পর্বে যুক্ত করা হয়েছে ✓",
            successMessageOffline = "পুনঃসক্রিয় করার তথ্য অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.reactivateMemberAsNewPeriod(
                tourId = tour.id,
                previousMemberId = previousMemberId,
                newDisplayName = newDisplayName,
                effectiveJoinedAtMillis = effectiveJoinedAtMillis,
                reason = reason,
            )
        }
    }

    fun markMemberSettled(
        memberId: String,
        direction: SettlementDirection,
        amountPaisa: Long,
        note: String,
    ) {
        runOrganizerTourMutation(
            actionLabel = "Settlement নিশ্চিতকরণ",
            successMessageOnline = "Settlement রেকর্ড সম্পন্ন হয়েছে ✓",
            successMessageOffline = "Settlement অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { tour ->
            repository.confirmSettlement(
                tourId = tour.id,
                memberId = memberId,
                direction = direction,
                amountPaisa = amountPaisa,
                note = note,
                confirmedByName = authenticatedUser.displayName,
            )
        }
    }

    fun toggleTourCompleted() {
        val tour = _uiState.value.selectedTour
        val nextCompleted = !(tour?.isCompleted ?: false)
        runOrganizerTourMutation(
            actionLabel = "ট্যুর স্ট্যাটাস পরিবর্তন",
            successMessageOnline = if (nextCompleted) {
                "ট্যুর সম্পন্ন হিসেবে চিহ্নিত হয়েছে ✓"
            } else {
                "ট্যুর পুনরায় চালু করা হয়েছে ✓"
            },
            successMessageOffline = "ট্যুর স্ট্যাটাস অফলাইনে সংরক্ষিত হয়েছে • অনলাইন হলে Sync হবে",
        ) { activeTour ->
            repository.toggleTourCompleted(
                tourId = activeTour.id,
                completed = !activeTour.isCompleted,
            )
        }
    }

    private fun runOrganizerTourMutation(
        actionLabel: String,
        successMessageOnline: String,
        successMessageOffline: String,
        block: suspend (tour: Tour) -> Unit,
    ) {
        val state = _uiState.value
        val tour = state.selectedTour
        if (tour == null) {
            _uiState.update { it.copy(feedbackMessage = "কোনো ট্যুর নির্বাচিত নেই।") }
            return
        }
        if (state.actualRoleFor(tour) != UserRole.ORGANIZER) {
            _uiState.update {
                it.copy(feedbackMessage = "শুধুমাত্র ট্যুরের Organizer এই কাজটি করতে পারবেন।")
            }
            return
        }
        viewModelScope.launch {
            try {
                block(tour)
                val online = _uiState.value.isOnline
                _uiState.update {
                    it.copy(
                        feedbackMessage = if (online) successMessageOnline else successMessageOffline,
                    )
                }
                if (online) {
                    triggerFlushPendingSync()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(feedbackMessage = e.message ?: "$actionLabel সম্পন্ন করা যায়নি।")
                }
            }
        }
    }

    override fun onCleared() {
        networkStatusProvider.close()
        super.onCleared()
    }
}
