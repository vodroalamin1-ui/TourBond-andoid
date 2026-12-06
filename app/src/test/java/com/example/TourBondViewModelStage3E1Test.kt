package com.example

import com.example.auth.AuthenticatedUser
import com.example.data.local.entity.PendingSyncOperationEntity
import com.example.data.remote.InviteLookupResult
import com.example.data.remote.RemoteExecutionResult
import com.example.data.remote.TourRemoteDataSource
import com.example.data.repository.TourBondRepository
import com.example.data.sync.NetworkStatusProvider
import com.example.data.sync.RemoteMember
import com.example.data.sync.RemoteTourBundle
import com.example.data.sync.RemoteTourMeta
import com.example.data.sync.TourRemoteSnapshotSyncer
import com.example.data.sync.TourSnapshotMerger
import com.example.data.sync.TourSyncCoordinator
import com.example.domain.UserRole
import com.example.ui.state.AppScreen
import com.example.ui.state.TourBondViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TourBondViewModelStage3E1Test {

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

    private class FakeNetworkStatusProvider(initialOnline: Boolean = true) : NetworkStatusProvider {
        val onlineFlow = MutableStateFlow(initialOnline)
        override val isOnline: StateFlow<Boolean> = onlineFlow
        var closed = false
        override fun close() {
            closed = true
        }
    }

    private class ConfigurableJoinRemoteDataSource(
        var authUid: String?,
    ) : TourRemoteDataSource {
        val appliedOperationIds = linkedSetOf<String>()
        val inviteMap = mutableMapOf<String, InviteLookupResult>()
        val submittedRequests = mutableListOf<SubmittedJoinRequest>()
        var lookupError: Throwable? = null
        var submitError: Throwable? = null

        data class SubmittedJoinRequest(
            val tourId: String,
            val inviteCode: String,
            val organizerUid: String,
            val requesterName: String,
            val requesterEmail: String?,
            val requestedAtMillis: Long,
        )

        override fun currentAuthenticatedUid(): String? = authUid

        override suspend fun executeOperation(
            sessionUid: String,
            operation: PendingSyncOperationEntity,
        ): RemoteExecutionResult {
            val uid = authUid
            if (uid == null || uid != sessionUid) {
                return RemoteExecutionResult.Failed(com.example.data.sync.SyncErrorKind.AUTH_EXPIRED, "Unauthenticated")
            }
            if (operation.operationId in appliedOperationIds) {
                return RemoteExecutionResult.AlreadyApplied
            }
            appliedOperationIds += operation.operationId
            return RemoteExecutionResult.Applied
        }

        override suspend fun lookupInvite(inviteCode: String): Result<InviteLookupResult?> {
            lookupError?.let { return Result.failure(it) }
            return Result.success(inviteMap[inviteCode.trim().uppercase()])
        }

        override suspend fun submitJoinRequest(
            tourId: String,
            inviteCode: String,
            organizerUid: String,
            requesterName: String,
            requesterEmail: String?,
            requestedAtMillis: Long,
        ): Result<String> {
            submitError?.let { return Result.failure(it) }
            submittedRequests += SubmittedJoinRequest(
                tourId = tourId,
                inviteCode = inviteCode,
                organizerUid = organizerUid,
                requesterName = requesterName,
                requesterEmail = requesterEmail,
                requestedAtMillis = requestedAtMillis,
            )
            return Result.success("req_${submittedRequests.size}")
        }
    }

    private fun nextId(prefix: String): String {
        idSeq++
        return "${prefix}_$idSeq"
    }

    private fun createViewModel(
        user: AuthenticatedUser,
        store: InMemoryRoomBackingStore,
        txRunner: InMemoryTransactionRunner = InMemoryTransactionRunner(store),
        remote: ConfigurableJoinRemoteDataSource = ConfigurableJoinRemoteDataSource(user.uid),
        streamSource: FakeTourSnapshotStreamSource = FakeTourSnapshotStreamSource(),
        network: FakeNetworkStatusProvider = FakeNetworkStatusProvider(true),
        inviteCodeProvider: () -> String = { "TB-AB12-CD34" },
    ): Pair<TourBondViewModel, TourBondRepository> {
        val tourDao = InMemoryTourBondDao(store)
        val syncDao = InMemoryPendingSyncDao(store)
        val repo = TourBondRepository(
            sessionUid = user.uid,
            tourBondDao = tourDao,
            pendingSyncDao = syncDao,
            transactionRunner = txRunner,
            clock = {
                clockMillis += 1_000L
                clockMillis
            },
            idGenerator = { nextId(it) },
            inviteCodeGenerator = inviteCodeProvider,
        )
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
        val vm = TourBondViewModel(
            authenticatedUser = user,
            repository = repo,
            syncCoordinator = coordinator,
            remoteDataSource = remote,
            snapshotSyncer = syncer,
            networkStatusProvider = network,
            clock = { clockMillis },
        )
        return vm to repo
    }

    @Test
    fun myToursLoadsFromRoomAndReflectsRemoteSnapshotsWithoutSampleData() = runTest(testDispatcher) {
        val store = InMemoryRoomBackingStore()
        val user = AuthenticatedUser(uid = "uid_rafi", displayName = "Rafi", email = "rafi@example.com")
        val streamSource = FakeTourSnapshotStreamSource()
        val (vm, _) = createViewModel(user, store, streamSource = streamSource)

        advanceUntilIdle()
        // Empty state initially (NO SampleTourData!)
        assertFalse(vm.uiState.value.isLoadingTours)
        assertTrue(vm.uiState.value.tours.isEmpty())
        assertTrue(vm.uiState.value.isInitialRemoteSyncComplete)

        // Incoming Firestore snapshot merges a real tour where Rafi is a member
        streamSource.bundles.value = listOf(
            RemoteTourBundle(
                tour = RemoteTourMeta(
                    id = "tour_cloud_1",
                    name = "Sreemangal Retreat",
                    destination = "Sylhet",
                    dateRangeLabel = "20-22 Dec",
                    inviteCode = "TB-SR11-MN22",
                    organizerUid = "uid_other",
                    organizerName = "Tariq",
                    memberUids = listOf("uid_other", "uid_rafi"),
                    uidToMemberId = mapOf("uid_other" to "m_1", "uid_rafi" to "m_2"),
                    completed = false,
                    membersLocked = false,
                    lastOperationId = "op_1",
                    updatedAtMillis = clockMillis,
                ),
                members = listOf(
                    RemoteMember("m_1", "tour_cloud_1", "uid_other", "Tariq", "ORGANIZER", "ACTIVE", 1_000L, null, 1, 1_000L, null, "op_1"),
                    RemoteMember("m_2", "tour_cloud_1", "uid_rafi", "Rafi", "MEMBER", "ACTIVE", 2_000L, null, 2, 2_000L, "req_1", "op_2"),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.tours.size)
        val loaded = vm.uiState.value.tours.single()
        assertEquals("Sreemangal Retreat", loaded.name)
        assertEquals("m_2", loaded.currentUserMemberId)
        assertEquals(UserRole.MEMBER, vm.uiState.value.actualRoleFor(loaded))
    }

    @Test
    fun createTourSuccessOfflineAutoSyncOnReconnectAndFailureHandling() = runTest(testDispatcher) {
        val store = InMemoryRoomBackingStore()
        val txRunner = InMemoryTransactionRunner(store)
        val remote = ConfigurableJoinRemoteDataSource("uid_org_1")
        val network = FakeNetworkStatusProvider(initialOnline = false)
        val user = AuthenticatedUser(uid = "uid_org_1", displayName = "Nabil", email = "nabil@example.com")
        val (vm, _) = createViewModel(user, store, txRunner = txRunner, remote = remote, network = network)
        advanceUntilIdle()

        // Failure case 1: blank input rejected with inline error
        vm.createTour("   ", "Sylhet", "")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.createTourError)
        assertEquals(0, vm.uiState.value.createTourSuccessTick)
        assertTrue(vm.uiState.value.tours.isEmpty())

        // Failure case 2: Room transaction failure surfaces error cleanly and rolls back
        txRunner.throwBeforeCommit = IllegalStateException("Disk full")
        vm.createTour("Kaptai Kayak", "Rangamati", "10-12 Jan")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.createTourError)
        assertFalse(vm.uiState.value.isCreatingTour)
        assertEquals(0, vm.uiState.value.createTourSuccessTick)
        assertTrue(vm.uiState.value.tours.isEmpty())
        txRunner.throwBeforeCommit = null

        // Success case while offline: persisted locally in Room + pending sync
        vm.createTour("Kaptai Kayak", "Rangamati", "10-12 Jan")
        advanceUntilIdle()
        assertNull(vm.uiState.value.createTourError)
        assertEquals(1, vm.uiState.value.createTourSuccessTick)
        assertEquals(AppScreen.TOUR_WORKSPACE, vm.uiState.value.currentScreen)
        assertEquals(1, vm.uiState.value.tours.size)
        assertTrue(vm.uiState.value.tours.single().hasPendingLocalChanges)
        assertEquals(1, vm.uiState.value.syncSummary.totalUnsyncedCount)
        assertTrue(remote.appliedOperationIds.isEmpty())

        // Reconnect triggers automatic pending sync flush
        network.onlineFlow.value = true
        advanceUntilIdle()
        assertEquals(1, remote.appliedOperationIds.size)
        assertEquals(0, vm.uiState.value.syncSummary.totalUnsyncedCount)
        assertFalse(vm.uiState.value.tours.single().hasPendingLocalChanges)
    }

    @Test
    fun joinTourByCodeHandlesValidationErrorsAndSubmitsPendingJoinRequest() = runTest(testDispatcher) {
        val store = InMemoryRoomBackingStore()
        val remote = ConfigurableJoinRemoteDataSource("uid_joiner_1")
        val network = FakeNetworkStatusProvider(initialOnline = true)
        val user = AuthenticatedUser(uid = "uid_joiner_1", displayName = "Nafis", email = "nafis@example.com")
        val (vm, _) = createViewModel(user, store, remote = remote, network = network)
        advanceUntilIdle()

        // Invalid format -> immediate error, no network call
        vm.joinTourByCode("123", "Nafis")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.joinTourError)
        assertEquals(0, vm.uiState.value.joinTourSuccessTick)

        // Unknown invite code -> error
        vm.joinTourByCode("TB-NOPE-0000", "Nafis")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.joinTourError!!.contains("TB-NOPE-0000"))
        assertEquals(0, vm.uiState.value.joinTourSuccessTick)

        // Inactive invite code -> error
        remote.inviteMap["TB-DEAD-1111"] = InviteLookupResult("tour_9", "uid_org_9", active = false)
        vm.joinTourByCode("TB-DEAD-1111", "Nafis")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.joinTourError)
        assertTrue(remote.submittedRequests.isEmpty())

        // Offline -> error without hitting Firestore
        network.onlineFlow.value = false
        advanceUntilIdle()
        remote.inviteMap["TB-LIVE-2222"] = InviteLookupResult("tour_2", "uid_org_2", active = true)
        vm.joinTourByCode("TB-LIVE-2222", "Nafis")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.joinTourError)
        assertTrue(remote.submittedRequests.isEmpty())

        // Online + valid active invite -> submits Join Request, does NOT auto-grant membership
        network.onlineFlow.value = true
        advanceUntilIdle()
        vm.joinTourByCode("tb-live-2222", "Nafis Karim")
        advanceUntilIdle()
        assertNull(vm.uiState.value.joinTourError)
        assertEquals(1, vm.uiState.value.joinTourSuccessTick)
        assertNotNull(vm.uiState.value.pendingJoinRequestNotice)
        assertEquals(1, remote.submittedRequests.size)
        val submitted = remote.submittedRequests.single()
        assertEquals("tour_2", submitted.tourId)
        assertEquals("TB-LIVE-2222", submitted.inviteCode)
        assertEquals("uid_org_2", submitted.organizerUid)
        assertEquals("Nafis Karim", submitted.requesterName)
        assertEquals("nafis@example.com", submitted.requesterEmail)
        assertTrue("Knowing invite code must never grant local tour membership", vm.uiState.value.tours.isEmpty())
    }

    @Test
    fun accountSessionIsolationAndSignOutCacheCleanup() = runTest(testDispatcher) {
        val store = InMemoryRoomBackingStore()
        val userA = AuthenticatedUser(uid = "uid_user_A", displayName = "User A", email = "a@example.com")
        val userB = AuthenticatedUser(uid = "uid_user_B", displayName = "User B", email = "b@example.com")
        val networkA = FakeNetworkStatusProvider(initialOnline = true)
        val remoteA = ConfigurableJoinRemoteDataSource(userA.uid)
        val (vmA, repoA) = createViewModel(
            user = userA,
            store = store,
            remote = remoteA,
            network = networkA,
            inviteCodeProvider = { "TB-AAA1-BBB2" },
        )
        advanceUntilIdle()

        // User A creates a synced tour
        vmA.createTour("Synced Tour A", "Sajek", "1-3 May")
        advanceUntilIdle()
        assertEquals(1, vmA.uiState.value.tours.size)
        assertEquals(0, vmA.uiState.value.syncSummary.totalUnsyncedCount)

        // User A creates an offline unsynced tour
        networkA.onlineFlow.value = false
        advanceUntilIdle()
        vmA.createTour("Offline Tour A", "Bandarban", "5-7 May")
        advanceUntilIdle()
        assertEquals(2, vmA.uiState.value.tours.size)
        assertEquals(1, vmA.uiState.value.syncSummary.totalUnsyncedCount)

        // Prototype role switcher cannot override real organizer authorization role
        vmA.setPreviewRole(UserRole.MEMBER)
        assertEquals(UserRole.ORGANIZER, vmA.uiState.value.previewRole)

        // User B signs in over the exact same Room backing store -> sees ZERO of User A's tours
        val (vmB, _) = createViewModel(user = userB, store = store)
        advanceUntilIdle()
        assertTrue(vmB.uiState.value.tours.isEmpty())

        // User A signs out -> synced tour cleared, unsynced offline tour preserved safely
        var signOutCompleted = false
        vmA.prepareSignOut { signOutCompleted = true }
        advanceUntilIdle()
        assertTrue(signOutCompleted)
        val remainingForA = InMemoryTourBondDao(store).getToursForSession(userA.uid)
        assertEquals(listOf("Offline Tour A"), remainingForA.map { it.name })
        assertEquals(1, repoA.tours.let { store.pendingOps.values.count { op -> op.sessionUid == userA.uid && op.status != "SYNCED" } })
    }
}
