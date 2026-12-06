package com.example

import android.content.Context
import com.example.auth.AuthState
import com.example.auth.AuthViewModel
import com.example.auth.AuthenticatedUser
import com.example.auth.GoogleSignInOutcome
import com.example.auth.TourBondAuthGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAuthGateway(
        initialUser: AuthenticatedUser? = null,
    ) : TourBondAuthGateway {
        private val userFlow = MutableStateFlow(initialUser)
        var nextInteractiveOutcome: GoogleSignInOutcome = GoogleSignInOutcome.Success
        var nextInteractiveUser: AuthenticatedUser = AuthenticatedUser(
            uid = "uid_123",
            displayName = "Rafi Ahmed",
            email = "rafi@example.com",
        )

        override val currentUser: AuthenticatedUser?
            get() = userFlow.value

        override fun observeAuthState(): Flow<AuthenticatedUser?> = userFlow

        override suspend fun attemptSilentSignIn(context: Context): Boolean = false

        override suspend fun signInInteractive(activityContext: Context): GoogleSignInOutcome =
            simulateSignIn()

        override suspend fun signOut(context: Context) {
            simulateSignOut()
        }

        fun simulateSignIn(): GoogleSignInOutcome {
            if (nextInteractiveOutcome is GoogleSignInOutcome.Success) {
                userFlow.value = nextInteractiveUser
            }
            return nextInteractiveOutcome
        }

        fun simulateSignOut() {
            userFlow.value = null
        }
    }

    @Test
    fun authFlowTransitionsAcrossSignInAndSignOut() = runTest(testDispatcher) {
        val gateway = FakeAuthGateway()
        val viewModel = AuthViewModel(gateway)
        val collectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        assertEquals(AuthState.Unauthenticated, viewModel.uiState.value.authState)
        assertFalse(viewModel.uiState.value.isLoading)

        viewModel.signInWithAction { gateway.simulateSignIn() }
        advanceUntilIdle()

        val authed = viewModel.uiState.value.authState
        assertTrue(authed is AuthState.Authenticated)
        assertEquals("uid_123", (authed as AuthState.Authenticated).user.uid)
        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isLoading)

        viewModel.signOutWithAction { gateway.simulateSignOut() }
        advanceUntilIdle()

        assertEquals(AuthState.Unauthenticated, viewModel.uiState.value.authState)
        collectorJob.cancel()
    }

    @Test
    fun cancelledAndFailedSignInResetLoadingAndHandleErrors() = runTest(testDispatcher) {
        val gateway = FakeAuthGateway()
        val viewModel = AuthViewModel(gateway)
        val collectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        gateway.nextInteractiveOutcome = GoogleSignInOutcome.Cancelled
        viewModel.signInWithAction { gateway.simulateSignIn() }
        advanceUntilIdle()
        assertEquals(AuthState.Unauthenticated, viewModel.uiState.value.authState)
        assertFalse(viewModel.uiState.value.isLoading)
        assertNull(viewModel.uiState.value.errorMessage)

        gateway.nextInteractiveOutcome = GoogleSignInOutcome.Failure("Sign-in error")
        viewModel.signInWithAction { gateway.simulateSignIn() }
        advanceUntilIdle()
        assertEquals(AuthState.Unauthenticated, viewModel.uiState.value.authState)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("Sign-in error", viewModel.uiState.value.errorMessage)

        collectorJob.cancel()
    }
}
