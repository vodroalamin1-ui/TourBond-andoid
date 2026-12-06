package com.example

import com.example.auth.AuthenticatedUser
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.JoinRequestEntity
import com.example.data.local.entity.PendingSyncOperationEntity
import com.example.data.remote.InviteLookupResult
import com.example.data.remote.RemoteExecutionResult
import com.example.data.remote.TourRemoteDataSource
import com.example.data.repository.TourBondRepository
import com.example.data.sync.NetworkStatusProvider
import com.example.data.sync.RemoteExpense
import com.example.data.sync.RemoteJoinRequest
import com.example.data.sync.RemoteMember
import com.example.data.sync.RemoteTourBundle
import com.example.data.sync.RemoteTourMeta
import com.example.data.sync.SyncErrorKind
import com.example.data.sync.TourRemoteSnapshotSyncer
import com.example.data.sync.TourSnapshotMerger
import com.example.data.sync.TourSyncCoordinator
import com.example.domain.AuditActionType
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseType
import com.example.domain.MemberStatus
import com.example.domain.SettlementDirection
import com.example.domain.TourCalculator
import com.example.domain.UserRole
import com.example.ui.state.TourBondViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TourBondCompleteIntegrationTest {

    private val testDispatcher = StandardTestDispatcher()
    private var clockMillis = 1_700_000_000_000L
    private var idSeq = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun nextId(prefix: String): String {
        idSeq++
        return "${prefix}_$idSeq"
    }

    private fun advanceClock(delta: Long = 10_000L): Long {
        clockMillis += delta
        return clockMillis
    }

    private class TestNetworkProvider(initialOnline: Boolean = true) : NetworkStatusProvider {
        val flow = MutableStateFlow(initialOnline)
        override val isOnline: StateFlow<Boolean> = flow
        override fun close() = Unit
    }

    private class TestRemoteDataSource(
        var currentUid: String?,
    ) : TourRemoteDataSource {
        val appliedOperationIds = linkedSetOf<String>()
        val executionOrder = mutableListOf<String>()
        var failKind: SyncErrorKind? = null

        override fun currentAuthenticatedUid(): String? = currentUid

        override suspend fun executeOperation(
            sessionUid: String,
            operation: PendingSyncOperationEntity,
        ): RemoteExecutionResult {
            val uid = currentUid
            if (uid == null || uid != sessionUid) {
                return RemoteExecutionResult.Failed(SyncErrorKind.AUTH_EXPIRED, "Session mismatch")
            }
            failKind?.let { kind ->
                return RemoteExecutionResult.Failed(kind, "Injected failure: $kind")
            }
            if (operation.operationId in appliedOperationIds) {
                return RemoteExecutionResult.AlreadyApplied
            }
            appliedOperationIds += operation.operationId
            executionOrder += operation.action
            return RemoteExecutionResult.Applied
        }

        override suspend fun lookupInvite(inviteCode: String): Result<InviteLookupResult?> = Result.success(null)

        override suspend fun submitJoinRequest(
            tourId: String,
            inviteCode: String,
            organizerUid: String,
            requesterName: String,
            requesterEmail: String?,
            requestedAtMillis: Long,
        ): Result<String> = Result.success("req_remote")
    }

    private fun buildEnv(
        user: AuthenticatedUser,
        store: InMemoryRoomBackingStore = InMemoryRoomBackingStore(),
        online: Boolean = true,
        streamSource: FakeTourSnapshotStreamSource = FakeTourSnapshotStreamSource(),
    ): TestEnv {
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val txRunner = InMemoryTransactionRunner(store)
        val repo = TourBondRepository(
            sessionUid = user.uid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = { "TB-INT1-9999" },
        )
        val remote = TestRemoteDataSource(user.uid)
        val coordinator = TourSyncCoordinator(
            sessionUid = user.uid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            remoteDataSource = remote,
            clock = { clockMillis },
        )
        val merger = TourSnapshotMerger(user.uid, tourDao, syncDao, txRunner)
        val syncer = TourRemoteSnapshotSyncer(user.uid, streamSource, merger)
        val network = TestNetworkProvider(online)
        val vm = TourBondViewModel(
            authenticatedUser = user,
            repository = repo,
            syncCoordinator = coordinator,
            remoteDataSource = remote,
            snapshotSyncer = syncer,
            networkStatusProvider = network,
            clock = { clockMillis },
        )
        return TestEnv(vm, repo, tourDao, syncDao, remote, coordinator, streamSource, network)
    }

    private data class TestEnv(
        val vm: TourBondViewModel,
        val repo: TourBondRepository,
        val tourDao: InMemoryTourBondDao,
        val syncDao: InMemoryPendingSyncDao,
        val remote: TestRemoteDataSource,
        val coordinator: TourSyncCoordinator,
        val streamSource: FakeTourSnapshotStreamSource,
        val network: TestNetworkProvider,
    )

    @Test
    fun fullFinancialLifecycleEffectiveDatesPersonalExpensesAndSnapshotPreservation() = runTest(testDispatcher) {
        val org = AuthenticatedUser("uid_org", "Arif", "arif@example.com")
        val env = buildEnv(org)
        advanceUntilIdle()

        env.vm.createTour("Sajek Valley", "Rangamati", "10-12 Dec")
        advanceUntilIdle()
        val tour0 = env.vm.uiState.value.selectedTour!!
        val tStart = tour0.members.single().joinedAtMillis

        // Add offline manual member Karim at tour start
        env.vm.addMemberDirectly("Karim", tStart)
        advanceUntilIdle()
        val tour1 = env.vm.uiState.value.selectedTour!!
        val arifMember = tour1.members.first { it.uid == org.uid }
        val karimMember = tour1.members.first { it.name == "Karim" }

        // Contributions: Arif 2,000 BDT, Karim 1,500 BDT
        env.vm.addContribution(arifMember.id, 200_000L, "Cash", tStart)
        env.vm.addContribution(karimMember.id, 150_000L, "bKash", tStart)
        advanceUntilIdle()

        // Expense 1 BEFORE Nafis joins: 100,000 paisa split between Arif + Karim (50,000 each)
        val tExp1 = tStart + 50_000L
        env.vm.addExpense("Jeep Advance", ExpenseType.TOUR, null, ExpenseCategory.TRANSPORT, 100_000L, tExp1, "")
        advanceUntilIdle()

        // Nafis joins via Join Request AFTER Expense 1
        val tNafisJoin = tStart + 100_000L
        env.tourDao.upsertJoinRequest(
            JoinRequestEntity(
                sessionUid = org.uid,
                id = "req_nafis",
                tourId = tour1.id,
                uid = "uid_nafis",
                name = "Nafis",
                email = "nafis@example.com",
                inviteCode = tour1.inviteCode,
                organizerUid = org.uid,
                requestedAtMillis = tNafisJoin,
                status = "PENDING",
            ),
        )
        advanceUntilIdle()
        env.vm.approveJoinRequest("req_nafis", effectiveJoinedAtMillis = tNafisJoin)
        advanceUntilIdle()
        val nafisMember = env.vm.uiState.value.selectedTour!!.members.first { it.uid == "uid_nafis" }
        env.vm.addContribution(nafisMember.id, 100_000L, "Nagad", tNafisJoin)
        advanceUntilIdle()

        // Expense 2 AFTER Nafis joins with odd rounding: 100,000 / 3 = 33,334 + 33,333 + 33,333
        val tExp2 = tNafisJoin + 50_000L
        env.vm.addExpense("Resort Dinner", ExpenseType.TOUR, null, ExpenseCategory.FOOD, 100_000L, tExp2, "")
        advanceUntilIdle()

        // Personal Expense 100% for Karim: 25,000 paisa
        val tPersonal = tExp2 + 10_000L
        env.vm.addExpense("Karim Jacket", ExpenseType.PERSONAL, karimMember.id, ExpenseCategory.OTHER, 25_000L, tPersonal, "Personal")
        advanceUntilIdle()

        // Deactivate Karim with reason AFTER tPersonal -> must exclude from Expense 3 without changing Exp 1/2!
        val tDeactivate = tPersonal + 50_000L
        env.vm.deactivateMember(karimMember.id, tDeactivate, "Early return")
        advanceUntilIdle()

        // Expense 3 AFTER Karim deactivated -> split only between Arif + Nafis (60,000 / 2 = 30,000 each)
        val tExp3 = tDeactivate + 50_000L
        env.vm.addExpense("Return Boat", ExpenseType.TOUR, null, ExpenseCategory.TRANSPORT, 60_000L, tExp3, "")
        advanceUntilIdle()

        val finalTour = env.vm.uiState.value.selectedTour!!
        val summary = TourCalculator.calculateTourFinancials(finalTour)
        assertTrue(summary.reconcilesExactly)
        assertEquals(450_000L, summary.totalContributionsPaisa)
        assertEquals(285_000L, summary.totalExpensesPaisa)
        assertEquals(165_000L, summary.remainingFundPaisa)

        val arifSum = summary.memberSummaries.first { it.member.id == arifMember.id }
        val karimSum = summary.memberSummaries.first { it.member.id == karimMember.id }
        val nafisSum = summary.memberSummaries.first { it.member.id == nafisMember.id }

        // Arif: Exp1(50,000) + Exp2(33,334) + Exp3(30,000) = 113,334
        assertEquals(113_334L, arifSum.tourExpenseSharePaisa)
        assertEquals(0L, arifSum.personalExpensePaisa)
        // Karim: Exp1(50,000) + Exp2(33,333) + Personal(25,000) = 108,333 (Exp3 excluded!)
        assertEquals(83_333L, karimSum.tourExpenseSharePaisa)
        assertEquals(25_000L, karimSum.personalExpensePaisa)
        assertEquals(MemberStatus.INACTIVE, karimSum.member.status)
        // Nafis: Exp2(33,333) + Exp3(30,000) = 63,333 (Exp1 excluded!)
        assertEquals(63_333L, nafisSum.tourExpenseSharePaisa)

        // Check deactivation audit log preserved reason
        val deactivateAudit = finalTour.auditLogs.first { it.actionType == AuditActionType.MEMBER_DEACTIVATED }
        assertEquals("Early return", deactivateAudit.reason)
        assertEquals("Active", deactivateAudit.beforeValue)
        assertEquals("Inactive", deactivateAudit.afterValue)
    }

    @Test
    fun editAndSoftDeleteExpensePreserveAuditHistoryAndRecalculateCleanly() = runTest(testDispatcher) {
        val org = AuthenticatedUser("uid_org_edit", "Tarek", "tarek@example.com")
        val env = buildEnv(org)
        advanceUntilIdle()

        env.vm.createTour("Kaptai", "Rangamati", "5-6 Nov")
        advanceUntilIdle()
        val tour = env.vm.uiState.value.selectedTour!!
        val tarek = tour.members.single()
        env.vm.addMemberDirectly("Babu", tarek.joinedAtMillis)
        advanceUntilIdle()
        val babu = env.vm.uiState.value.selectedTour!!.members.first { it.name == "Babu" }

        env.vm.addContribution(tarek.id, 100_000L, "", tarek.joinedAtMillis)
        env.vm.addExpense("Boat", ExpenseType.TOUR, null, ExpenseCategory.TRANSPORT, 40_000L, tarek.joinedAtMillis + 5_000L, "")
        advanceUntilIdle()

        val expId = env.vm.uiState.value.selectedTour!!.expenses.single().id

        // Edit expense: switch to PERSONAL for Babu and change amount to 30,000
        env.vm.editExpense(
            expenseId = expId,
            newTitle = "Boat Private",
            newExpenseType = ExpenseType.PERSONAL,
            newBeneficiaryMemberId = babu.id,
            newCategory = ExpenseCategory.OTHER,
            newAmountPaisa = 30_000L,
            newTimestampMillis = tarek.joinedAtMillis + 5_000L,
            newNote = "Babu solo ride",
            reason = "Actually personal ride",
        )
        advanceUntilIdle()

        val afterEdit = env.vm.uiState.value.selectedTour!!
        val editedExp = afterEdit.expenses.single()
        assertTrue(editedExp.isEdited)
        assertEquals(ExpenseType.PERSONAL, editedExp.expenseType)
        assertEquals(babu.id, editedExp.beneficiaryMemberId)
        assertEquals(1, editedExp.participantShares.size)
        assertEquals(30_000L, editedExp.participantShares.single().sharePaisa)

        val editLog = afterEdit.auditLogs.first { it.actionType == AuditActionType.EXPENSE_EDITED }
        assertEquals("Actually personal ride", editLog.reason)
        assertTrue(editLog.beforeValue!!.contains("Boat"))
        assertTrue(editLog.afterValue!!.contains("Boat Private"))

        // Soft delete expense
        env.vm.deleteExpense(expId, "Duplicate entry")
        advanceUntilIdle()

        val afterDelete = env.vm.uiState.value.selectedTour!!
        assertTrue(afterDelete.expenses.single().isDeleted)
        val sumAfterDelete = TourCalculator.calculateTourFinancials(afterDelete)
        assertTrue(sumAfterDelete.reconcilesExactly)
        assertEquals(0L, sumAfterDelete.totalExpensesPaisa)
        assertEquals(100_000L, sumAfterDelete.remainingFundPaisa)

        val deleteLog = afterDelete.auditLogs.first { it.actionType == AuditActionType.EXPENSE_DELETED }
        assertEquals("Duplicate entry", deleteLog.reason)
        assertEquals("Deleted", deleteLog.afterValue)
    }

    @Test
    fun partialSettlementFullSettlementAndDuplicateOrOverSettlementBlocked() = runTest(testDispatcher) {
        val org = AuthenticatedUser("uid_org_settle", "Sadia", "sadia@example.com")
        val env = buildEnv(org)
        advanceUntilIdle()

        env.vm.createTour("Cox's Bazar", "Cox's", "1-3 Jan")
        advanceUntilIdle()
        val tour = env.vm.uiState.value.selectedTour!!
        val sadia = tour.members.single()
        env.vm.addMemberDirectly("Rina", sadia.joinedAtMillis)
        advanceUntilIdle()
        val rina = env.vm.uiState.value.selectedTour!!.members.first { it.name == "Rina" }

        // Sadia deposits 100,000; Rina deposits 100,000; Tour expense 80,000 (40,000 each) -> each has +60,000 refund
        env.vm.addContribution(sadia.id, 100_000L, "", sadia.joinedAtMillis)
        env.vm.addContribution(rina.id, 100_000L, "", sadia.joinedAtMillis)
        env.vm.addExpense("Hotel", ExpenseType.TOUR, null, ExpenseCategory.STAY, 80_000L, sadia.joinedAtMillis + 5_000L, "")
        advanceUntilIdle()

        // Partial settlement for Rina: 25,000 refund
        env.vm.markMemberSettled(rina.id, SettlementDirection.REFUND_FROM_FUND, 25_000L, "Partial bKash")
        advanceUntilIdle()

        var summary = TourCalculator.calculateTourFinancials(env.vm.uiState.value.selectedTour!!)
        var rinaSummary = summary.memberSummaries.first { it.member.id == rina.id }
        assertEquals(60_000L, rinaSummary.calculatedNetPaisa)
        assertEquals(25_000L, rinaSummary.actualSettledNetPaisa)
        assertEquals(35_000L, rinaSummary.remainingToSettlePaisa)
        assertFalse(rinaSummary.isFullySettled)

        // Over-settlement (> 35,000 remaining) MUST fail and leave records unchanged
        var overFailed = false
        try {
            env.repo.confirmSettlement(tour.id, rina.id, SettlementDirection.REFUND_FROM_FUND, 40_000L, "Too much")
        } catch (_: IllegalArgumentException) {
            overFailed = true
        }
        assertTrue(overFailed)

        // Wrong direction MUST fail
        var dirFailed = false
        try {
            env.repo.confirmSettlement(tour.id, rina.id, SettlementDirection.COLLECT_TO_FUND, 10_000L, "Wrong dir")
        } catch (_: IllegalArgumentException) {
            dirFailed = true
        }
        assertTrue(dirFailed)

        // Complete remaining 35,000 settlement
        env.vm.markMemberSettled(rina.id, SettlementDirection.REFUND_FROM_FUND, 35_000L, "Final cash")
        advanceUntilIdle()

        summary = TourCalculator.calculateTourFinancials(env.vm.uiState.value.selectedTour!!)
        rinaSummary = summary.memberSummaries.first { it.member.id == rina.id }
        assertEquals(60_000L, rinaSummary.actualSettledNetPaisa)
        assertEquals(0L, rinaSummary.remainingToSettlePaisa)
        assertTrue(rinaSummary.isFullySettled)

        // Duplicate settlement when remaining == 0 MUST fail
        var dupFailed = false
        try {
            env.repo.confirmSettlement(tour.id, rina.id, SettlementDirection.REFUND_FROM_FUND, 1_000L, "Duplicate")
        } catch (_: IllegalStateException) {
            dupFailed = true
        }
        assertTrue(dupFailed)
    }

    @Test
    fun nonOrganizerMemberIsBlockedFromAllOrganizerMutationsInViewModelAndRepository() = runTest(testDispatcher) {
        val memberUser = AuthenticatedUser("uid_member_only", "Kamal", "kamal@example.com")
        val streamSource = FakeTourSnapshotStreamSource()
        val env = buildEnv(memberUser, streamSource = streamSource)
        advanceUntilIdle()

        // Cloud snapshot puts Kamal as regular MEMBER in someone else's tour
        streamSource.bundles.value = listOf(
            RemoteTourBundle(
                tour = RemoteTourMeta(
                    id = "tour_org_other",
                    name = "Sundarbans",
                    destination = "Khulna",
                    dateRangeLabel = "1-3 Feb",
                    inviteCode = "TB-SND1-2222",
                    organizerUid = "uid_real_org",
                    organizerName = "Mahmud",
                    memberUids = listOf("uid_real_org", memberUser.uid),
                    uidToMemberId = mapOf("uid_real_org" to "m_org", memberUser.uid to "m_kamal"),
                    completed = false,
                    membersLocked = false,
                    lastOperationId = "op_init",
                    updatedAtMillis = clockMillis,
                ),
                members = listOf(
                    RemoteMember("m_org", "tour_org_other", "uid_real_org", "Mahmud", "ORGANIZER", "ACTIVE", 1_000L, null, 1, 1_000L, null, "op_1"),
                    RemoteMember("m_kamal", "tour_org_other", memberUser.uid, "Kamal", "MEMBER", "ACTIVE", 2_000L, null, 2, 2_000L, "req_1", "op_2"),
                ),
                joinRequests = listOf(
                    RemoteJoinRequest("req_pending", "tour_org_other", "uid_new", "New User", null, "TB-SND1-2222", "uid_real_org", 3_000L, "PENDING"),
                ),
            ),
        )
        advanceUntilIdle()

        env.vm.openTour("tour_org_other")
        advanceUntilIdle()
        assertEquals(UserRole.MEMBER, env.vm.uiState.value.currentUserRole)

        // All organizer mutations attempted via ViewModel must be blocked cleanly with zero Room ops
        env.vm.addExpense("Hack Expense", ExpenseType.TOUR, null, ExpenseCategory.FOOD, 10_000L, 5_000L, "")
        assertTrue(env.vm.uiState.value.feedbackMessage!!.contains("Organizer"))
        env.vm.consumeFeedback()

        env.vm.addContribution("m_kamal", 50_000L, "", 5_000L)
        assertTrue(env.vm.uiState.value.feedbackMessage!!.contains("Organizer"))
        env.vm.consumeFeedback()

        env.vm.toggleMembersLock()
        assertTrue(env.vm.uiState.value.feedbackMessage!!.contains("Organizer"))
        env.vm.consumeFeedback()

        env.vm.addMemberDirectly("Ghost", 5_000L)
        assertTrue(env.vm.uiState.value.feedbackMessage!!.contains("Organizer"))
        env.vm.consumeFeedback()

        env.vm.approveJoinRequest("req_pending")
        assertTrue(env.vm.uiState.value.feedbackMessage!!.contains("Organizer"))
        env.vm.consumeFeedback()

        env.vm.toggleTourCompleted()
        assertTrue(env.vm.uiState.value.feedbackMessage!!.contains("Organizer"))
        advanceUntilIdle()

        assertTrue("No pending sync ops may be created by member", env.syncDao.getAllUnsyncedOperations(memberUser.uid).isEmpty())

        // Also confirm Repository itself rejects non-organizer direct calls
        var repoBlocked = false
        try {
            env.repo.addExpense("tour_org_other", "Bypass", ExpenseType.TOUR, null, ExpenseCategory.FOOD, 10_000L, 5_000L)
        } catch (_: IllegalStateException) {
            repoBlocked = true
        }
        assertTrue(repoBlocked)
    }

    @Test
    fun memberLockAllowsOrganizerApprovalsOfflineManualLinkAndConflictRecoverySync() = runTest(testDispatcher) {
        val org = AuthenticatedUser("uid_org_sync", "Imran", "imran@example.com")
        val env = buildEnv(org, online = true)
        advanceUntilIdle()

        env.vm.createTour("Tanguar", "Sunamganj", "15-17 Oct")
        advanceUntilIdle()
        val tour = env.vm.uiState.value.selectedTour!!
        val imran = tour.members.single()

        // Lock members + add manual member as Organizer while locked
        env.vm.toggleMembersLock()
        advanceUntilIdle()
        assertTrue(env.vm.uiState.value.selectedTour!!.isMembersLocked)

        env.vm.addMemberDirectly("Rashed Manual", imran.joinedAtMillis)
        advanceUntilIdle()
        val rashed = env.vm.uiState.value.selectedTour!!.members.first { it.name == "Rashed Manual" }

        // Add expense while Rashed is still manual (uid == null)
        env.vm.addContribution(imran.id, 100_000L, "", imran.joinedAtMillis)
        env.vm.addExpense("Boat", ExpenseType.TOUR, null, ExpenseCategory.TRANSPORT, 40_000L, imran.joinedAtMillis + 5_000L, "")
        advanceUntilIdle()

        // Receive join request from Rashed's Google account and link it EVEN WHILE LOCKED
        env.tourDao.upsertJoinRequest(
            JoinRequestEntity(
                sessionUid = org.uid,
                id = "req_rashed",
                tourId = tour.id,
                uid = "uid_rashed_google",
                name = "Rashed Google",
                email = "rashed@example.com",
                inviteCode = tour.inviteCode,
                organizerUid = org.uid,
                requestedAtMillis = imran.joinedAtMillis + 10_000L,
                status = "PENDING",
            ),
        )
        advanceUntilIdle()
        env.vm.linkManualMemberToJoinRequest(rashed.id, "req_rashed")
        advanceUntilIdle()

        val afterLink = env.vm.uiState.value.selectedTour!!
        assertEquals(rashed.id, afterLink.uidToMemberId["uid_rashed_google"])
        assertEquals(0, env.vm.uiState.value.syncSummary.totalUnsyncedCount)

        // Go OFFLINE -> toggle tour completed + edit expense -> verify pending queue + snapshot conflict preservation
        env.network.flow.value = false
        advanceUntilIdle()

        val expId = afterLink.expenses.single().id
        env.vm.editExpense(expId, "Boat Offline Edit", ExpenseType.TOUR, null, ExpenseCategory.TRANSPORT, 50_000L, imran.joinedAtMillis + 5_000L, "", "Price updated")
        env.vm.toggleTourCompleted()
        advanceUntilIdle()

        assertEquals(2, env.vm.uiState.value.syncSummary.totalUnsyncedCount)
        assertTrue(env.vm.uiState.value.selectedTour!!.isCompleted)

        // Stale remote snapshot arrives while offline edit pending -> local edit must win and conflict notice emitted
        env.streamSource.bundles.value = listOf(
            RemoteTourBundle(
                tour = RemoteTourMeta(
                    id = tour.id,
                    name = tour.name,
                    destination = tour.destination,
                    dateRangeLabel = tour.dateRangeLabel,
                    inviteCode = tour.inviteCode,
                    organizerUid = org.uid,
                    organizerName = "Imran",
                    memberUids = listOf(org.uid, "uid_rashed_google"),
                    uidToMemberId = mapOf(org.uid to imran.id, "uid_rashed_google" to rashed.id),
                    completed = false,
                    membersLocked = true,
                    lastOperationId = "op_remote_stale",
                    updatedAtMillis = clockMillis,
                ),
                members = listOf(
                    RemoteMember(imran.id, tour.id, org.uid, "Imran", "ORGANIZER", "ACTIVE", imran.joinedAtMillis, null, 1, imran.joinedAtMillis, null, "op_1"),
                    RemoteMember(rashed.id, tour.id, "uid_rashed_google", "Rashed Manual", "MEMBER", "ACTIVE", rashed.joinedAtMillis, null, 2, clockMillis, "req_rashed", "op_2"),
                ),
                expenses = listOf(
                    RemoteExpense(
                        id = expId,
                        tourId = tour.id,
                        title = "Boat Remote Stale",
                        expenseType = "TOUR",
                        beneficiaryMemberId = null,
                        category = "TRANSPORT",
                        amountPaisa = 40_000L,
                        timestampMillis = imran.joinedAtMillis + 5_000L,
                        note = "",
                        participantShares = emptyList(),
                        edited = false,
                        deleted = false,
                        createdByUid = org.uid,
                        createdByName = "Imran",
                        operationId = "op_remote_stale_exp",
                    ),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals("Boat Offline Edit", env.vm.uiState.value.selectedTour!!.expenses.single().title)
        assertNotNull(env.vm.uiState.value.lastConflictNotice)

        // Reconnect -> pending mutations flush cleanly without duplicating prior operations
        val appliedBeforeReconnect = env.remote.appliedOperationIds.size
        env.network.flow.value = true
        advanceUntilIdle()
        assertEquals(0, env.vm.uiState.value.syncSummary.totalUnsyncedCount)
        assertEquals(appliedBeforeReconnect + 2, env.remote.appliedOperationIds.size)
        assertFalse(env.vm.uiState.value.selectedTour!!.hasPendingLocalChanges)
    }

    @Test
    fun reconciliationMismatchBlocksSettlement() = runTest(testDispatcher) {
        val org = AuthenticatedUser("uid_org_recon", "Nabil", "nabil@example.com")
        val env = buildEnv(org)
        advanceUntilIdle()

        val tour = env.repo.createTour("Mismatch Test", "Sylhet", "1-2 Jan", "Nabil")
        val nabil = tour.members.single()
        env.repo.addContribution(tour.id, nabil.id, 100_000L)

        // Inject corrupted expense directly into DAO whose participantShares != amountPaisa
        env.tourDao.upsertExpense(
            ExpenseEntity(
                sessionUid = org.uid,
                id = "exp_corrupted",
                tourId = tour.id,
                title = "Corrupted",
                expenseType = ExpenseType.TOUR.name,
                beneficiaryMemberId = null,
                category = ExpenseCategory.OTHER.name,
                amountPaisa = 50_000L,
                timestampMillis = nabil.joinedAtMillis + 1_000L,
                note = "",
                participantSharesJson = "[]",
                isEdited = false,
                isDeleted = false,
                createdByUid = org.uid,
                createdByName = "Nabil",
                updatedAtMillis = null,
                operationId = "op_bad",
                hasPendingLocalChanges = false,
            ),
        )

        var blocked = false
        try {
            env.repo.confirmSettlement(tour.id, nabil.id, SettlementDirection.REFUND_FROM_FUND, 10_000L)
        } catch (_: IllegalStateException) {
            blocked = true
        }
        assertTrue("Reconciliation mismatch must block settlement", blocked)
    }

    @Test
    fun safeMemberReactivationPreservesInactiveHistoryAndAvoidsDoubleCounting() = runTest(testDispatcher) {
        val org = AuthenticatedUser("uid_org_rejoin", "Tariq", "tariq@example.com")
        val env = buildEnv(org)
        advanceUntilIdle()

        env.vm.createTour("Boga Lake", "Bandarban", "8-10 Dec")
        advanceUntilIdle()
        val tour0 = env.vm.uiState.value.selectedTour!!
        val tStart = tour0.members.single().joinedAtMillis
        val tariq = tour0.members.single()

        env.vm.addMemberDirectly("Mahin", tStart)
        advanceUntilIdle()
        val mahinV1 = env.vm.uiState.value.selectedTour!!.members.first { it.name == "Mahin" }

        // Exp 1 before deactivation: 100,000 / 2 = 50,000 each
        val tExp1 = tStart + 10_000L
        env.vm.addContribution(mahinV1.id, 100_000L, "Cash", tStart)
        env.vm.addExpense("Boat Day 1", ExpenseType.TOUR, null, ExpenseCategory.TRANSPORT, 100_000L, tExp1, "")
        advanceUntilIdle()

        // Deactivate Mahin at tDeact
        val tDeact = tExp1 + 10_000L
        env.vm.deactivateMember(mahinV1.id, tDeact, "Left Day 1 evening")
        advanceUntilIdle()

        // Exp 2 while Mahin inactive: 40,000 -> 100% Tariq
        val tExp2 = tDeact + 10_000L
        env.vm.addExpense("Night Camp", ExpenseType.TOUR, null, ExpenseCategory.STAY, 40_000L, tExp2, "")
        advanceUntilIdle()

        // Reactivate Mahin as a new membership period AFTER tExp2
        val tRejoin = tExp2 + 10_000L
        env.vm.reactivateMemberAsNewPeriod(mahinV1.id, "Mahin (পুনঃযোগদান)", tRejoin, "Rejoined Day 2")
        advanceUntilIdle()

        val mahinV2 = env.vm.uiState.value.selectedTour!!.members.first { it.name == "Mahin (পুনঃযোগদান)" }
        assertEquals(MemberStatus.ACTIVE, mahinV2.status)

        // Exp 3 after reactivation: 80,000 split between Tariq + mahinV2 (40,000 each; mahinV1 excluded)
        val tExp3 = tRejoin + 10_000L
        env.vm.addExpense("Day 2 Lunch", ExpenseType.TOUR, null, ExpenseCategory.FOOD, 80_000L, tExp3, "")
        advanceUntilIdle()

        val finalTour = env.vm.uiState.value.selectedTour!!
        val summary = TourCalculator.calculateTourFinancials(finalTour)
        assertTrue(summary.reconcilesExactly)

        val tariqSum = summary.memberSummaries.first { it.member.id == tariq.id }
        val v1Sum = summary.memberSummaries.first { it.member.id == mahinV1.id }
        val v2Sum = summary.memberSummaries.first { it.member.id == mahinV2.id }

        assertEquals(130_000L, tariqSum.tourExpenseSharePaisa) // 50k + 40k + 40k
        assertEquals(50_000L, v1Sum.tourExpenseSharePaisa) // Only Exp 1
        assertEquals(MemberStatus.INACTIVE, v1Sum.member.status)
        assertEquals(40_000L, v2Sum.tourExpenseSharePaisa) // Only Exp 3

        // Verify pending sync flushes cleanly with ADD_MANUAL_MEMBER
        assertEquals(0, env.vm.uiState.value.syncSummary.totalUnsyncedCount)

        // Guard: reactivating an already ACTIVE member must fail
        var activeRejoinBlocked = false
        try {
            env.repo.reactivateMemberAsNewPeriod(finalTour.id, mahinV2.id, "Dup", tRejoin + 20_000L)
        } catch (_: IllegalStateException) {
            activeRejoinBlocked = true
        }
        assertTrue(activeRejoinBlocked)
    }

    @Test
    fun postSettlementExpenseEditRecalculatesRemainingAndDirectionCorrectly() = runTest(testDispatcher) {
        val org = AuthenticatedUser("uid_org_post_settle", "Siam", "siam@example.com")
        val env = buildEnv(org)
        advanceUntilIdle()

        env.vm.createTour("Kuakata", "Patuakhali", "1-3 Mar")
        advanceUntilIdle()
        val tour = env.vm.uiState.value.selectedTour!!
        val siam = tour.members.single()
        env.vm.addMemberDirectly("Rafiq", siam.joinedAtMillis)
        advanceUntilIdle()
        val rafiq = env.vm.uiState.value.selectedTour!!.members.first { it.name == "Rafiq" }

        // Rafiq contributes 100,000; initial expense 40,000 (20,000 each) -> Rafiq refund = +80,000
        env.vm.addContribution(rafiq.id, 100_000L, "", siam.joinedAtMillis)
        env.vm.addExpense("Hotel Initial", ExpenseType.TOUR, null, ExpenseCategory.STAY, 40_000L, siam.joinedAtMillis + 5_000L, "")
        advanceUntilIdle()

        // Organizer fully refunds 80,000 to Rafiq
        env.vm.markMemberSettled(rafiq.id, SettlementDirection.REFUND_FROM_FUND, 80_000L, "Full refund")
        advanceUntilIdle()

        var rafiqSum = TourCalculator.calculateTourFinancials(env.vm.uiState.value.selectedTour!!)
            .memberSummaries.first { it.member.id == rafiq.id }
        assertTrue(rafiqSum.isFullySettled)

        // Later, Organizer corrects Hotel bill upward from 40,000 to 240,000 (120,000 each)
        // Rafiq's calculatedNet becomes 100,000 - 120,000 = -20,000; already refunded 80,000 -> remaining = -100,000 (must collect back!)
        val expId = env.vm.uiState.value.selectedTour!!.expenses.single().id
        env.vm.editExpense(
            expenseId = expId,
            newTitle = "Hotel Corrected",
            newExpenseType = ExpenseType.TOUR,
            newBeneficiaryMemberId = null,
            newCategory = ExpenseCategory.STAY,
            newAmountPaisa = 240_000L,
            newTimestampMillis = siam.joinedAtMillis + 5_000L,
            newNote = "Added extra night",
            reason = "Bill updated after checkout",
        )
        advanceUntilIdle()

        rafiqSum = TourCalculator.calculateTourFinancials(env.vm.uiState.value.selectedTour!!)
            .memberSummaries.first { it.member.id == rafiq.id }
        assertEquals(-20_000L, rafiqSum.calculatedNetPaisa)
        assertEquals(80_000L, rafiqSum.actualSettledNetPaisa)
        assertEquals(-100_000L, rafiqSum.remainingToSettlePaisa)
        assertFalse(rafiqSum.isFullySettled)

        // Collecting the 100,000 adjustment brings remainingToSettlePaisa back to 0 cleanly
        env.vm.markMemberSettled(rafiq.id, SettlementDirection.COLLECT_TO_FUND, 100_000L, "Post-edit adjustment")
        advanceUntilIdle()

        val settledAgain = TourCalculator.calculateTourFinancials(env.vm.uiState.value.selectedTour!!)
            .memberSummaries.first { it.member.id == rafiq.id }
        assertEquals(0L, settledAgain.remainingToSettlePaisa)
        assertTrue(settledAgain.isFullySettled)
    }
}
