package com.example.CollaporativeReading.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.CollaporativeReading.BuildConfig
import com.example.CollaporativeReading.data.remote.SupabaseAuthRepository
import com.example.CollaporativeReading.domain.model.UserProfile
import com.example.CollaporativeReading.domain.repository.AuthRepository
import com.example.CollaporativeReading.domain.repository.AuthState
import com.example.CollaporativeReading.domain.repository.SignUpResult
import com.example.CollaporativeReading.ui.reader.PdfReaderScreen
import com.example.CollaporativeReading.ui.theme.ThemeToggleButton
import kotlinx.coroutines.launch

@Composable
fun AuthGate(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val repository: AuthRepository? = remember {
        SupabaseAuthRepository.createIfConfigured(
            BuildConfig.SUPABASE_URL,
            BuildConfig.SUPABASE_PUBLISHABLE_KEY
        )
    }
    val authState by repository?.state?.collectAsState(initial = AuthState.Loading)
        ?: remember { mutableStateOf(AuthState.Unavailable("Supabase is not configured on this build.")) }
    val scope = rememberCoroutineScope()
    var offlineMode by remember { mutableStateOf(false) }
    var profileOverride by remember { mutableStateOf<UserProfile?>(null) }

    when {
        offlineMode || repository == null -> PdfReaderScreen(
            guestMode = true,
            darkTheme = darkTheme,
            onToggleTheme = onToggleTheme
        )
        authState is AuthState.SignedIn -> {
            val currentProfile = (authState as AuthState.SignedIn).profile
            val profile = profileOverride?.takeIf { it.id == currentProfile.id } ?: currentProfile
            PdfReaderScreen(
                profile = profile,
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
                onUpdateDisplayName = { name ->
                    repository.updateDisplayName(name)
                    profileOverride = profile.copy(displayName = name.trim())
                },
                onSignOut = { scope.launch { repository.signOut() } }
            )
        }
        else -> AuthScreen(
            state = authState,
            hasConfiguration = repository != null,
            darkTheme = darkTheme,
            onToggleTheme = onToggleTheme,
            onContinueOffline = { offlineMode = true },
            onSignIn = { email, password -> repository.signIn(email, password) },
            onSignUp = { name, email, password -> repository.signUp(name, email, password) }
        )
    }
}

@Composable
private fun AuthScreen(
    state: AuthState,
    hasConfiguration: Boolean,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onContinueOffline: () -> Unit,
    onSignIn: suspend (String, String) -> Unit,
    onSignUp: suspend (String, String, String) -> SignUpResult
) {
    val scope = rememberCoroutineScope()
    var isCreatingAccount by remember { mutableStateOf(false) }
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(Modifier.fillMaxWidth()) {
                    ThemeToggleButton(
                        darkTheme = darkTheme,
                        onToggle = onToggleTheme,
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }
                Text("READ TOGETHER", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(12.dp))
                Text(if (isCreatingAccount) "Create your account" else "Welcome back",
                    style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (hasConfiguration) "Sign in to use your account, or continue as a guest. Guest data stays on this phone."
                    else "Online accounts are not configured. You can still read and manage your local library as a guest.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                if (isCreatingAccount) {
                    OutlinedTextField(displayName, { displayName = it }, label = { Text("Display name") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !isBusy)
                    Spacer(Modifier.height(10.dp))
                }
                OutlinedTextField(email, { email = it }, label = { Text("Email") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !isBusy)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    password, { password = it }, label = { Text("Password") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(), enabled = !isBusy
                )
                message?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
                if (state is AuthState.Unavailable && hasConfiguration) {
                    Spacer(Modifier.height(12.dp))
                    Text(state.message, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = {
                        message = null
                        isBusy = true
                        scope.launch {
                            try {
                                if (isCreatingAccount) {
                                    val result = onSignUp(displayName, email, password)
                                    message = if (result == SignUpResult.EMAIL_CONFIRMATION_REQUIRED)
                                        "Check your email to confirm your account, then sign in."
                                    else null
                                } else {
                                    onSignIn(email, password)
                                }
                            } catch (error: Exception) {
                                message = error.message ?: "Unable to complete account request."
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    enabled = hasConfiguration && !isBusy && email.isNotBlank() && password.length >= 6 &&
                        (!isCreatingAccount || displayName.isNotBlank())
                ) {
                    if (isBusy) CircularProgressIndicator(Modifier.height(20.dp), strokeWidth = 2.dp)
                    else Text(if (isCreatingAccount) "Create account" else "Sign in")
                }
                TextButton(onClick = { isCreatingAccount = !isCreatingAccount; message = null },
                    enabled = !isBusy) {
                    Text(if (isCreatingAccount) "Already have an account? Sign in" else "Create an account")
                }
                TextButton(onClick = onContinueOffline, enabled = !isBusy) {
                    Text("Continue as guest")
                }
            }
        }
    }
}
