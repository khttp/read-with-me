package com.example.musamer.data.remote

import com.example.musamer.domain.model.UserProfile
import com.example.musamer.domain.repository.AuthRepository
import com.example.musamer.domain.repository.AuthState
import com.example.musamer.domain.repository.SignUpResult
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.mapLatest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Supabase-backed implementation of the app's auth/profile contract. */
class SupabaseAuthRepository private constructor(
    private val client: io.github.jan.supabase.SupabaseClient
) : AuthRepository {

    override val state: Flow<AuthState> = client.auth.sessionStatus
        .mapLatest { status ->
            when (status) {
                SessionStatus.Initializing -> AuthState.Loading
                is SessionStatus.NotAuthenticated -> AuthState.SignedOut
                is SessionStatus.Authenticated,
                is SessionStatus.RefreshFailure -> {
                    val user = client.auth.currentUserOrNull()
                    if (user == null) {
                        AuthState.SignedOut
                    } else {
                        AuthState.SignedIn(user.toProfile())
                    }
                }
            }
        }
        .catch { exception ->
            emit(AuthState.Unavailable(exception.message ?: "Could not read the login session"))
        }

    override suspend fun signIn(email: String, password: String) {
        client.auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
        client.auth.currentUserOrNull()?.let { user -> runCatching { user.ensureProfile() } }
    }

    override suspend fun signUp(
        displayName: String,
        email: String,
        password: String
    ): SignUpResult {
        val normalizedName = displayName.trim()
        require(normalizedName.isNotEmpty()) { "Display name cannot be empty" }
        require(normalizedName.length <= 80) { "Display name must be 80 characters or fewer" }
        client.auth.signUpWith(Email) {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject { put("display_name", normalizedName) }
        }
        val user = client.auth.currentUserOrNull()
        if (user != null) {
            runCatching { user.ensureProfile(normalizedName) }
        }
        return if (user != null) {
            SignUpResult.SIGNED_IN
        } else {
            SignUpResult.EMAIL_CONFIRMATION_REQUIRED
        }
    }

    override suspend fun updateDisplayName(displayName: String) {
        val user = client.auth.currentUserOrNull()
            ?: error("Sign in before editing your profile")
        val normalizedName = displayName.trim()
        require(normalizedName.isNotEmpty()) { "Display name cannot be empty" }

        client.from("profiles").update(
            {
                set("display_name", normalizedName)
            }
        ) {
            filter { eq("id", user.id) }
        }
    }

    override suspend fun updateUsername(username: String) {
        val user = client.auth.currentUserOrNull()
            ?: error("Sign in before editing your profile")
        val normalizedUsername = username.trim().lowercase()
        require(USERNAME_PATTERN.matches(normalizedUsername)) {
            "Username must be 3–24 characters using letters, numbers, or underscores."
        }
        client.from("profiles").update(
            { set("username", normalizedUsername) }
        ) {
            filter { eq("id", user.id) }
        }
    }

    override suspend fun currentAccessToken(): String? =
        client.auth.currentAccessTokenOrNull()

    override suspend fun signOut() {
        client.auth.signOut()
    }

    private suspend fun io.github.jan.supabase.auth.user.UserInfo.toProfile(): UserProfile {
        val metadataName = userMetadata
            ?.get("display_name")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.takeIf(String::isNotBlank)
        val savedProfile = runCatching {
            client.from("profiles").select {
                filter { eq("id", id) }
            }.decodeList<ProfileRecord>().firstOrNull()
        }.getOrNull()
        return UserProfile(
            id = id,
            email = email.orEmpty(),
            displayName = savedProfile?.displayName
                ?: metadataName
                ?: email?.substringBefore('@').orEmpty().ifBlank { "Reader" },
            avatarPath = savedProfile?.avatarPath,
            username = savedProfile?.username.orEmpty()
        )
    }

    private suspend fun io.github.jan.supabase.auth.user.UserInfo.ensureProfile(
        requestedName: String? = null
    ) {
        val existing = client.from("profiles").select {
            filter { eq("id", id) }
        }.decodeList<ProfileRecord>().firstOrNull()
        if (existing == null) {
            val metadataName = userMetadata
                ?.get("display_name")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.takeIf(String::isNotBlank)
            val fallbackName = email?.substringBefore('@').orEmpty().ifBlank { "Reader" }
            client.from("profiles").insert(
                ProfileRecord(
                    id = id,
                    displayName = (requestedName ?: metadataName ?: fallbackName).take(80),
                    username = defaultUsername(id)
                )
            )
        }
    }

    companion object {
        private val USERNAME_PATTERN = Regex("^[a-z0-9_]{3,24}$")

        private fun defaultUsername(userId: String): String =
            "reader_" + userId.replace("-", "").take(12).lowercase()

        fun createIfConfigured(projectUrl: String, publishableKey: String): AuthRepository? {
            val normalizedUrl = projectUrl.trim().trimEnd('/')
            val normalizedKey = publishableKey.trim()
            if (!normalizedUrl.startsWith("https://") || normalizedKey.isBlank()) return null

            val client = createSupabaseClient(
                supabaseUrl = normalizedUrl,
                supabaseKey = normalizedKey
            ) {
                install(Auth)
                install(Postgrest)
            }
            return SupabaseAuthRepository(client)
        }
    }
}

@Serializable
private data class ProfileRecord(
    val id: String,
    @SerialName("display_name") val displayName: String,
    val username: String,
    @SerialName("avatar_path") val avatarPath: String? = null
)
