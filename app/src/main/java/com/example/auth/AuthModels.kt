package com.example.auth

data class AuthenticatedUser(
    val uid: String,
    val displayName: String,
    val email: String?,
    val photoUrl: String? = null,
)

sealed interface AuthState {
    data object Unauthenticated : AuthState
    data class Authenticated(val user: AuthenticatedUser) : AuthState
}

data class AuthUiState(
    val authState: AuthState = AuthState.Unauthenticated,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)
