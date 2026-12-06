package com.example

import com.example.data.local.entity.JoinRequestEntity
import com.example.data.local.json.AddExpenseSyncPayload
import com.example.data.local.json.AddManualMemberSyncPayload
import com.example.data.local.json.AuditLogPayloadDto
import com.example.data.local.json.EditExpenseSyncPayload
import com.example.data.local.json.PersistedShareDto
import com.example.data.local.json.TourJsonCodec
import com.example.data.remote.RemoteExecutionResult
import com.example.data.remote.TourFirestoreDocumentBuilder
import com.example.data.repository.TourBondRepository
import com.example.data.sync.RemoteExpense
import com.example.data.sync.RemoteMember
import com.example.data.sync.RemoteTourBundle
import com.example.data.sync.RemoteTourMeta
import com.example.data.sync.SyncAction
import com.example.data.sync.SyncBackoffPolicy
import com.example.data.sync.SyncEntityType
import com.example.data.sync.SyncErrorKind
import com.example.data.sync.SyncOpStatus
import com.example.data.sync.TourRemoteSnapshotSyncer
import com.example.data.sync.TourSnapshotMerger
import com.example.data.sync.TourSyncCoordinator
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseType
import com.example.domain.MemberStatus
import com.example.domain.SettlementDirection
import com.example.domain.TourCalculator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TourBondOfflineSyncTest {

    private var clockMillis = 1_700_000_000_000L
    private var idSeq = 0

    private fun nextId(prefix: String): String {
        idSeq++
        return "${prefix}_$idSeq"
    }

    private fun advanceClock(deltaMillis: Long = 1_000L): Long {
        clockMillis += deltaMillis
        return clockMillis
    }

    @Test
    fun repositoryCrudAndTourCalculatorReconcileExactlyWithManualAndPersonalExpenses() = runTest {
        val store = InMemoryRoomBackingStore()
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val txRunner = InMemoryTransactionRunner(store)
        val orgUid = "uid_organizer_1"

        val repo = TourBondRepository(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = { "TB-AB12-CD34" },
        )

        val tour = repo.createTour(
            name = "Bandarban Winter",
            destination = "Bandarban",
            dateRangeLabel = "12-15 Dec",
            organizerName = "Rafi",
        )
        val manualMember = repo.addManualMember(tour.id, "Sumon Offline")
        assertNull("Manual offline member must have null uid", manualMember.uid)

        repo.addContribution(tour.id, tour.currentUserMemberId, 200_000L, note = "Rafi deposit")
        repo.addContribution(tour.id, manualMember.id, 100_000L, note = "Sumon deposit")

        // 100,000 paisa split across 2 active members = 50,000 each
        repo.addExpense(
            tourId = tour.id,
            title = "Chander Gari",
            expenseType = ExpenseType.TOUR,
            beneficiaryMemberId = null,
            category = ExpenseCategory.TRANSPORT,
            amountPaisa = 100_000L,
        )
        // Personal 25,000 paisa allocated 100% to Sumon
        repo.addExpense(
            tourId = tour.id,
            title = "Sumon Personal Jacket",
            expenseType = ExpenseType.PERSONAL,
            beneficiaryMemberId = manualMember.id,
            category = ExpenseCategory.OTHER,
            amountPaisa = 25_000L,
        )
        // Settlement 50,000 refund to Rafi
        repo.confirmSettlement(
            tourId = tour.id,
            memberId = tour.currentUserMemberId,
            direction = SettlementDirection.REFUND_FROM_FUND,
            amountPaisa = 50_000L,
            note = "Partial refund",
        )

        val persistedTour = repo.tours.first().single()
        val summary = TourCalculator.calculateTourFinancials(persistedTour)
        assertTrue(summary.reconcilesExactly)
        assertEquals(300_000L, summary.totalContributionsPaisa)
        assertEquals(125_000L, summary.totalExpensesPaisa)
        assertEquals(175_000L, summary.remainingFundPaisa)

        val sumonSummary = summary.memberSummaries.first { it.member.id == manualMember.id }
        assertEquals(50_000L, sumonSummary.tourExpenseSharePaisa)
        assertEquals(25_000L, sumonSummary.personalExpensePaisa)
        assertEquals(75_000L, sumonSummary.totalExpenseSharePaisa)
        assertEquals(25_000L, sumonSummary.calculatedNetPaisa)
        assertEquals(7, persistedTour.auditLogs.size)
        assertEquals(7, repo.pendingOperations.first().size)
    }

    @Test
    fun transactionFailureRollsBackDomainEntityAndAuditLogAtomically() = runTest {
        val store = InMemoryRoomBackingStore()
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val txRunner = InMemoryTransactionRunner(store)
        val orgUid = "uid_org_tx"

        val repo = TourBondRepository(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = { "TB-TX12-ROLL" },
        )
        val tour = repo.createTour("Cox's Bazar", "Cox's", "1-3 Jan", "Arif")
        assertEquals(1, tourDao.getAuditLogsForTour(orgUid, tour.id).size)

        txRunner.throwBeforeCommit = IllegalStateException("Simulated disk write failure")
        var failed = false
        try {
            repo.addExpense(
                tourId = tour.id,
                title = "Should Rollback",
                expenseType = ExpenseType.TOUR,
                beneficiaryMemberId = null,
                category = ExpenseCategory.FOOD,
                amountPaisa = 50_000L,
            )
        } catch (_: IllegalStateException) {
            failed = true
        }
        txRunner.throwBeforeCommit = null

        assertTrue(failed)
        assertTrue("No partial expense must remain after rollback", tourDao.getExpensesForTour(orgUid, tour.id).isEmpty())
        assertEquals("No orphan audit log must remain", 1, tourDao.getAuditLogsForTour(orgUid, tour.id).size)
        assertEquals("Pending op count must remain unchanged", 1, syncDao.getAllUnsyncedOperations(orgUid).size)
    }

    @Test
    fun offlineExpenseSurvivesAppRestartAndSyncsOnceWithIdempotentRetry() = runTest {
        val store = InMemoryRoomBackingStore()
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val txRunner = InMemoryTransactionRunner(store)
        val orgUid = "uid_restart_1"

        val repoSession1 = TourBondRepository(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = { "TB-RS12-ST99" },
        )
        val tour = repoSession1.createTour("Sylhet", "Sylhet", "5-7 Feb", "Nabil")
        val expense = repoSession1.addExpense(
            tourId = tour.id,
            title = "Tea Garden Boat",
            expenseType = ExpenseType.TOUR,
            beneficiaryMemberId = null,
            category = ExpenseCategory.TRANSPORT,
            amountPaisa = 80_000L,
        )

        // Simulate abrupt mid-flight process death leaving second op IN_PROGRESS
        val pendingBeforeCrash = syncDao.getAllUnsyncedOperations(orgUid)
        assertEquals(2, pendingBeforeCrash.size)
        syncDao.updateOperationState(
            operationId = pendingBeforeCrash[1].operationId,
            status = SyncOpStatus.IN_PROGRESS.name,
            retryCount = 0,
            nextRetryAtMillis = 0L,
            lastError = null,
        )

        // Simulated restart: fresh Repository and SyncCoordinator backed by same Room store
        val repoSession2 = TourBondRepository(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
        )
        val remote = FakeTourRemoteDataSource().apply { authenticatedUid = orgUid }
        val coordinator = TourSyncCoordinator(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            remoteDataSource = remote,
            clock = { clockMillis },
        )

        coordinator.recoverInterruptedQueue()
        val outcome = coordinator.flushPendingOperations()
        assertEquals(2, outcome.syncedCount)
        assertEquals(0, outcome.failedCount)
        assertTrue(syncDao.getAllUnsyncedOperations(orgUid).isEmpty())

        val reloadedTour = repoSession2.tours.first().single()
        assertFalse("Pending flag should clear after remote sync", reloadedTour.hasPendingLocalChanges)
        assertEquals(expense.id, reloadedTour.expenses.single().id)

        // Now force duplicate replay of the same operationId -> AlreadyApplied, zero duplicates
        val createExpenseOp = pendingBeforeCrash[1]
        syncDao.updateOperationState(createExpenseOp.operationId, SyncOpStatus.PENDING.name, 0, 0L, null)
        val replayOutcome = coordinator.flushPendingOperations()
        assertEquals(0, replayOutcome.syncedCount)
        assertEquals(1, replayOutcome.alreadyAppliedCount)
        assertEquals(2, remote.appliedActionLog.size)
    }

    @Test
    fun editWhileCreatePendingPreservesOrderAndBlockedDependencyStopsOutOfOrderUpload() = runTest {
        val store = InMemoryRoomBackingStore()
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val txRunner = InMemoryTransactionRunner(store)
        val orgUid = "uid_order_1"

        val repo = TourBondRepository(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = { "TB-ORD1-EXP2" },
        )
        val tour = repo.createTour("Tanguar", "Sunamganj", "1-2 Mar", "Tariq")
        val expense = repo.addExpense(
            tourId = tour.id,
            title = "Houseboat",
            expenseType = ExpenseType.TOUR,
            beneficiaryMemberId = null,
            category = ExpenseCategory.STAY,
            amountPaisa = 150_000L,
        )
        repo.editExpense(
            tourId = tour.id,
            expenseId = expense.id,
            title = "Houseboat Updated",
            expenseType = ExpenseType.TOUR,
            beneficiaryMemberId = null,
            category = ExpenseCategory.STAY,
            amountPaisa = 165_000L,
            timestampMillis = expense.timestampMillis,
            note = "Added guide tip",
            reason = "Final negotiated rate",
        )

        val ops = syncDao.getAllUnsyncedOperations(orgUid)
        assertEquals(
            listOf(SyncAction.CREATE_TOUR.name, SyncAction.ADD_EXPENSE.name, SyncAction.EDIT_EXPENSE.name),
            ops.map { it.action },
        )
        assertTrue(ops[0].sequenceNumber < ops[1].sequenceNumber)
        assertTrue(ops[1].sequenceNumber < ops[2].sequenceNumber)

        val remote = FakeTourRemoteDataSource().apply {
            authenticatedUid = orgUid
            actionOverrides[SyncAction.ADD_EXPENSE.name] =
                RemoteExecutionResult.Failed(SyncErrorKind.NETWORK_RETRYABLE, "Offline socket timeout")
        }
        val coordinator = TourSyncCoordinator(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            remoteDataSource = remote,
            clock = { clockMillis },
        )

        val firstRun = coordinator.flushPendingOperations()
        assertEquals(1, firstRun.syncedCount) // CREATE_TOUR succeeded
        assertEquals(1, firstRun.failedCount) // ADD_EXPENSE failed
        assertTrue("EDIT_EXPENSE must NOT execute before ADD_EXPENSE", firstRun.stoppedByDependency)
        assertEquals(listOf("${ops[0].operationId}:CREATE_TOUR"), remote.appliedActionLog)

        // Check backoff applied on ADD_EXPENSE, EDIT_EXPENSE still untouched PENDING
        val addOpAfterFail = syncDao.getOperation(ops[1].operationId)!!
        val editOpAfterFail = syncDao.getOperation(ops[2].operationId)!!
        assertEquals(SyncOpStatus.FAILED_RETRYABLE.name, addOpAfterFail.status)
        assertEquals(1, addOpAfterFail.retryCount)
        assertEquals(SyncBackoffPolicy.computeNextRetryAtMillis(clockMillis, 1), addOpAfterFail.nextRetryAtMillis)
        assertEquals(SyncOpStatus.PENDING.name, editOpAfterFail.status)

        // Advance clock past backoff & restore network -> ADD_EXPENSE then EDIT_EXPENSE sync in order
        remote.actionOverrides.clear()
        advanceClock(60_000L)
        val secondRun = coordinator.flushPendingOperations()
        assertEquals(2, secondRun.syncedCount)
        assertEquals(
            listOf(
                "${ops[0].operationId}:CREATE_TOUR",
                "${ops[1].operationId}:ADD_EXPENSE",
                "${ops[2].operationId}:EDIT_EXPENSE",
            ),
            remote.appliedActionLog,
        )
    }

    @Test
    fun permissionDeniedAndUnauthenticatedFailuresPreserveLocalDataSafely() = runTest {
        val store = InMemoryRoomBackingStore()
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val txRunner = InMemoryTransactionRunner(store)
        val orgUid = "uid_perm_1"

        val repo = TourBondRepository(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = { "TB-PM12-DENY" },
        )
        val tour = repo.createTour("Sajek", "Rangamati", "10-12 Nov", "Mahin")
        val expense = repo.addExpense(
            tourId = tour.id,
            title = "Resort",
            expenseType = ExpenseType.TOUR,
            beneficiaryMemberId = null,
            category = ExpenseCategory.STAY,
            amountPaisa = 90_000L,
        )

        val remote = FakeTourRemoteDataSource().apply {
            authenticatedUid = "uid_other_account" // Session mismatch -> AUTH_EXPIRED
        }
        val coordinator = TourSyncCoordinator(orgUid, tourDao, syncDao, txRunner, remote) { clockMillis }

        val authOutcome = coordinator.flushPendingOperations()
        assertTrue(authOutcome.authBlocked)
        assertTrue(remote.appliedActionLog.isEmpty())
        assertTrue(syncDao.getAllUnsyncedOperations(orgUid).all { it.status == SyncOpStatus.FAILED_AUTH.name })

        // Re-authenticate matching user, recover, then trigger PERMISSION_DENIED on ADD_EXPENSE
        remote.authenticatedUid = orgUid
        remote.actionOverrides[SyncAction.ADD_EXPENSE.name] =
            RemoteExecutionResult.Failed(SyncErrorKind.PERMISSION_DENIED, "Not tour organizer")
        repo.recoverPendingQueueOnStartup()

        val permOutcome = coordinator.flushPendingOperations()
        assertEquals(1, permOutcome.syncedCount)
        assertEquals(1, permOutcome.failedCount)

        val failedOp = syncDao.getAllUnsyncedOperations(orgUid).single()
        assertEquals(SyncOpStatus.FAILED_PERMISSION.name, failedOp.status)
        // Local expense and audit log must NOT be deleted when permission fails
        assertNotNull(tourDao.getExpense(orgUid, expense.id))
        assertEquals(2, tourDao.getAuditLogsForTour(orgUid, tour.id).size)

        // Manual retry resets failed operation back to PENDING
        repo.retryOperation(failedOp.operationId)
        assertEquals(SyncOpStatus.PENDING.name, syncDao.getOperation(failedOp.operationId)?.status)
    }

    @Test
    fun remoteSnapshotConflictPreservesLocalPendingMutationAndProducesZeroEchoes() = runTest {
        val store = InMemoryRoomBackingStore()
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val txRunner = InMemoryTransactionRunner(store)
        val orgUid = "uid_conflict_1"

        val repo = TourBondRepository(
            sessionUid = orgUid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = { "TB-CNF1-SYNC" },
        )
        val tour = repo.createTour("St Martin", "Teknaf", "2-5 Apr", "Ziad")
        val remote = FakeTourRemoteDataSource().apply { authenticatedUid = orgUid }
        val coordinator = TourSyncCoordinator(orgUid, tourDao, syncDao, txRunner, remote) { clockMillis }

        // Add expense & sync it initially
        val exp = repo.addExpense(
            tourId = tour.id,
            title = "Ship Ticket",
            expenseType = ExpenseType.TOUR,
            beneficiaryMemberId = null,
            category = ExpenseCategory.TRANSPORT,
            amountPaisa = 60_000L,
        )
        assertEquals(2, coordinator.flushPendingOperations().syncedCount)
        assertEquals(0, syncDao.getAllUnsyncedOperations(orgUid).size)

        // Go offline & edit expense locally
        val localEdited = repo.editExpense(
            tourId = tour.id,
            expenseId = exp.id,
            title = "Ship Ticket VIP",
            expenseType = ExpenseType.TOUR,
            beneficiaryMemberId = null,
            category = ExpenseCategory.TRANSPORT,
            amountPaisa = 85_000L,
            timestampMillis = exp.timestampMillis,
            note = "Local pending upgrade",
            reason = "Upgraded seats",
        )
        val pendingCountBeforeSnapshot = syncDao.getAllUnsyncedOperations(orgUid).size
        assertEquals(1, pendingCountBeforeSnapshot)

        // Incoming remote snapshot arrives with older/conflicting value for the same expense + a second clean expense
        val streamSource = FakeTourSnapshotStreamSource()
        val merger = TourSnapshotMerger(orgUid, tourDao, syncDao, txRunner)
        val snapshotSyncer = TourRemoteSnapshotSyncer(orgUid, streamSource, merger)

        val collectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            snapshotSyncer.collectUntilCancelled()
        }

        val bundle = RemoteTourBundle(
            tour = RemoteTourMeta(
                id = tour.id,
                name = tour.name,
                destination = tour.destination,
                dateRangeLabel = tour.dateRangeLabel,
                inviteCode = tour.inviteCode,
                organizerUid = orgUid,
                organizerName = "Ziad",
                memberUids = listOf(orgUid),
                uidToMemberId = mapOf(orgUid to tour.currentUserMemberId),
                completed = false,
                membersLocked = false,
                lastOperationId = "op_remote_other",
                updatedAtMillis = clockMillis,
            ),
            members = listOf(
                RemoteMember(
                    id = tour.currentUserMemberId,
                    tourId = tour.id,
                    uid = orgUid,
                    name = "Ziad",
                    role = "ORGANIZER",
                    status = "ACTIVE",
                    joinedAtMillis = tour.members.first().joinedAtMillis,
                    joinOrder = 1,
                    linkedAtMillis = tour.members.first().joinedAtMillis,
                    operationId = "op_remote_init",
                ),
            ),
            expenses = listOf(
                RemoteExpense(
                    id = exp.id,
                    tourId = tour.id,
                    title = "Ship Ticket Remote Stale",
                    expenseType = "TOUR",
                    beneficiaryMemberId = null,
                    category = "TRANSPORT",
                    amountPaisa = 60_000L,
                    timestampMillis = exp.timestampMillis,
                    note = "Stale remote",
                    participantShares = listOf(PersistedShareDto(tour.currentUserMemberId, 60_000L)),
                    edited = false,
                    deleted = false,
                    createdByUid = orgUid,
                    createdByName = "Ziad",
                    operationId = "op_remote_stale",
                ),
                RemoteExpense(
                    id = "exp_clean_remote",
                    tourId = tour.id,
                    title = "Lunch Clean",
                    expenseType = "TOUR",
                    beneficiaryMemberId = null,
                    category = "FOOD",
                    amountPaisa = 40_000L,
                    timestampMillis = exp.timestampMillis + 100L,
                    note = "",
                    participantShares = listOf(PersistedShareDto(tour.currentUserMemberId, 40_000L)),
                    edited = false,
                    deleted = false,
                    createdByUid = orgUid,
                    createdByName = "Ziad",
                    operationId = "op_remote_clean",
                ),
            ),
        )
        streamSource.bundles.value = listOf(bundle)

        val localAfterMerge = tourDao.getExpense(orgUid, exp.id)!!
        assertEquals("Pending local edit must NOT be overwritten", "Ship Ticket VIP", localAfterMerge.title)
        assertEquals(85_000L, localAfterMerge.amountPaisa)
        assertTrue(localAfterMerge.hasPendingLocalChanges)
        assertEquals(localEdited.title, localAfterMerge.title)

        val cleanMerged = tourDao.getExpense(orgUid, "exp_clean_remote")!!
        assertEquals(40_000L, cleanMerged.amountPaisa)
        assertFalse(cleanMerged.hasPendingLocalChanges)

        assertEquals(1, snapshotSyncer.recentConflicts.value.size)
        assertEquals(SyncEntityType.EXPENSE, snapshotSyncer.recentConflicts.value.single().entityType)
        assertEquals(
            "Snapshot merge must produce ZERO echo pending ops",
            pendingCountBeforeSnapshot,
            syncDao.getAllUnsyncedOperations(orgUid).size,
        )
        collectorJob.cancel()
    }

    @Test
    fun linkingManualMemberPreservesMemberIdHistoryAndSessionSignOutIsolation() = runTest {
        val store = InMemoryRoomBackingStore()
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val txRunner = InMemoryTransactionRunner(store)
        val uidA = "uid_user_A"
        val uidB = "uid_user_B"

        val repoA = TourBondRepository(
            sessionUid = uidA,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = { "TB-LNK1-USER" },
        )
        val repoB = TourBondRepository(
            sessionUid = uidB,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = { advanceClock() },
            idGenerator = { nextId(it) },
        )

        val tourA = repoA.createTour("Tanguar", "Sunamganj", "15-17 Oct", "Hasan")
        val manual = repoA.addManualMember(tourA.id, "Kawsar")
        repoA.addExpense(
            tourId = tourA.id,
            title = "Boat",
            expenseType = ExpenseType.TOUR,
            beneficiaryMemberId = null,
            category = ExpenseCategory.TRANSPORT,
            amountPaisa = 100_000L,
        )
        // Simulate pending join request received from uidB matching Kawsar
        tourDao.upsertJoinRequest(
            JoinRequestEntity(
                sessionUid = uidA,
                id = "req_kawsar",
                tourId = tourA.id,
                uid = uidB,
                name = "Kawsar Google",
                email = "kawsar@example.com",
                inviteCode = tourA.inviteCode,
                organizerUid = uidA,
                requestedAtMillis = advanceClock(),
                status = "PENDING",
            ),
        )

        val linked = repoA.linkManualMemberToJoinRequest(tourA.id, manual.id, "req_kawsar")
        assertEquals("memberId must stay identical after linking", manual.id, linked.id)
        assertEquals(uidB, linked.uid)

        val updatedTourA = repoA.tours.first().single()
        assertEquals(manual.id, updatedTourA.uidToMemberId[uidB])
        assertTrue(uidB in updatedTourA.memberUids)
        assertTrue("Historical expense share must remain bound to same memberId", updatedTourA.expenses.single().participantShares.any { it.memberId == manual.id })
        assertTrue("User B session must not see User A Room rows", repoB.tours.first().isEmpty())

        // Create second tour and sync it so only Tour 1 has pending ops; sign-out cache clear deletes Tour 2 only
        val remoteA = FakeTourRemoteDataSource().apply { authenticatedUid = uidA }
        val coordinatorA = TourSyncCoordinator(uidA, tourDao, syncDao, txRunner, remoteA) { clockMillis }
        coordinatorA.flushPendingOperations()

        val syncedTour = repoA.createTour("Synced Only", "Kaptai", "1-2 Nov", "Hasan")
        coordinatorA.flushPendingOperations()
        // Add offline expense to tourA so tourA is unsynced while syncedTour is clean
        repoA.addExpense(tourA.id, "Pending Snack", ExpenseType.TOUR, null, ExpenseCategory.FOOD, 10_000L)

        repoA.clearSyncedCacheOnSignOut()
        val remainingTours = tourDao.getToursForSession(uidA)
        assertEquals(listOf(tourA.id), remainingTours.map { it.id })
        assertNull(tourDao.getTour(uidA, syncedTour.id))
    }

    @Test
    fun backoffBoundsAndFirestoreDocumentBuilderContract() {
        assertEquals(5_000L, SyncBackoffPolicy.computeNextRetryAtMillis(0L, 0))
        assertEquals(10_000L, SyncBackoffPolicy.computeNextRetryAtMillis(0L, 1))
        assertEquals(300_000L, SyncBackoffPolicy.computeNextRetryAtMillis(0L, 10))
        assertTrue(SyncBackoffPolicy.shouldAutoRetry(0))
        assertFalse(SyncBackoffPolicy.shouldAutoRetry(SyncBackoffPolicy.MAX_AUTO_RETRIES))

        val manualMap = TourFirestoreDocumentBuilder.manualMemberCreateMap(
            AddManualMemberSyncPayload("t1", "m2", "Manual", 1000L, 2, AuditLogPayloadDto("op1", 1000L, "u1", "Org", "MEMBER_ADDED", "m2", "added")),
            "op1",
        )
        assertFalse("Manual member doc must omit uid", manualMap.containsKey("uid"))
        assertEquals(MemberStatus.ACTIVE.name, manualMap["status"])

        val addTourExp = TourFirestoreDocumentBuilder.expenseCreateMap(
            AddExpenseSyncPayload("t1", "e1", "Hotel", "TOUR", null, "STAY", 5000L, 1000L, "", listOf(PersistedShareDto("m1", 5000L)), "u1", "Org", AuditLogPayloadDto("op2", 1000L, "u1", "Org", "EXPENSE_ADDED", "e1", "added")),
            "op2",
        )
        assertFalse("ADD_EXPENSE for TOUR must omit null beneficiaryMemberId", addTourExp.containsKey("beneficiaryMemberId"))

        val editToTour = TourFirestoreDocumentBuilder.expenseEditUpdateMap(
            EditExpenseSyncPayload("t1", "e1", "Hotel", "TOUR", null, "STAY", 6000L, 1000L, "", listOf(PersistedShareDto("m1", 6000L)), 2000L, AuditLogPayloadDto("op3", 2000L, "u1", "Org", "EXPENSE_EDITED", "e1", "edited")),
            "op3",
        )
        assertTrue("EDIT_EXPENSE switching to TOUR must explicitly set beneficiaryMemberId to null", editToTour.containsKey("beneficiaryMemberId"))
        assertNull(editToTour["beneficiaryMemberId"])
    }
}
