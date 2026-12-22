package com.example.musamer.domain.repository

import com.example.musamer.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val profile: UserProfile) : AuthState
    data class Unavailable(val message: String) : AuthState
}

enum class SignUpResult {
    SIGNED_IN,
    EMAIL_CONFIRMATION_REQUIRED
}

/** App-facing authentication contract; the UI does not depend on the Supabase SDK. */
interface AuthRepository {
    val state: Flow<AuthState>

    suspend fun signIn(email: String, password: String)

    suspend fun signUp(displayName: String, email: String, password: String): SignUpResult

    suspend fun updateDisplayName(displayName: String)

    suspend fun updateUsername(username: String)

    suspend fun currentAccessToken(): String? = null

    suspend fun signOut()
}
