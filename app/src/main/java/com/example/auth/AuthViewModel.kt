package com.example.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AuthViewModel @JvmOverloads constructor(
    private val authGateway: TourBondAuthGateway = FirebaseTourBondAuthGateway(),
) : ViewModel() {

    private val isLoading = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private var autoSignInAttempted = false

    private val initialAuthState = authGateway.currentUser?.let {
        AuthState.Authenticated(it)
    } ?: AuthState.Unauthenticated

    val uiState: StateFlow<AuthUiState> = combine(
        authGateway.observeAuthState(),
        isLoading,
        errorMessage,
    ) { user, loading, error ->
        AuthUiState(
            authState = if (user != null) {
                AuthState.Authenticated(user)
            } else {
                AuthState.Unauthenticated
            },
            isLoading = loading,
            errorMessage = if (user != null) null else error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = AuthUiState(authState = initialAuthState),
    )

    fun attemptAutoSignInOnce(context: Context) {
        val appContext = context.applicationContext
        attemptAutoSignInWithAction { authGateway.attemptSilentSignIn(appContext) }
    }

    internal fun attemptAutoSignInWithAction(action: suspend () -> Boolean) {
        if (autoSignInAttempted) return
        autoSignInAttempted = true
        if (authGateway.currentUser != null) return

        viewModelScope.launch {
            isLoading.value = true
            try {
                action()
            } finally {
                isLoading.value = false
            }
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        signInWithAction { authGateway.signInInteractive(activityContext) }
    }

    internal fun signInWithAction(action: suspend () -> GoogleSignInOutcome) {
        if (isLoading.value) return
        viewModelScope.launch {
            errorMessage.value = null
            isLoading.value = true
            try {
                when (val outcome = action()) {
                    GoogleSignInOutcome.Success -> {
                        errorMessage.value = null
                    }
                    GoogleSignInOutcome.Cancelled -> {
                        errorMessage.value = null
                    }
                    is GoogleSignInOutcome.Failure -> {
                        errorMessage.value = outcome.message
                    }
                }
            } finally {
                isLoading.value = false
            }
        }
    }

    fun signOut(context: Context) {
        val appContext = context.applicationContext
        signOutWithAction { authGateway.signOut(appContext) }
    }

    internal fun signOutWithAction(action: suspend () -> Unit) {
        viewModelScope.launch {
            errorMessage.value = null
            isLoading.value = false
            action()
        }
    }

    fun clearError() {
        errorMessage.value = null
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
