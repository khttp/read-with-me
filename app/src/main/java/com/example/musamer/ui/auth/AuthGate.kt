package com.example.musamer.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.musamer.BuildConfig
import com.example.musamer.R
import com.example.musamer.data.remote.SupabaseAuthRepository
import com.example.musamer.domain.model.UserProfile
import com.example.musamer.domain.repository.AuthRepository
import com.example.musamer.domain.repository.AuthState
import com.example.musamer.domain.repository.SignUpResult
import com.example.musamer.ui.components.AppBrandNameText
import com.example.musamer.ui.reader.PdfReaderScreen
import com.example.musamer.ui.components.LaunchSplashScreen
import com.example.musamer.ui.theme.ThemeToggleButton
import kotlinx.coroutines.delay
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
    var offlineMode by rememberSaveable { mutableStateOf(false) }
    var profileOverride by remember { mutableStateOf<UserProfile?>(null) }
    var startupDelayElapsed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(2_000)
        startupDelayElapsed = true
    }

    when {
        !startupDelayElapsed -> LaunchSplashScreen()
        offlineMode || repository == null -> PdfReaderScreen(
            guestMode = true,
            darkTheme = darkTheme,
            onToggleTheme = onToggleTheme,
            onRequestSignIn = if (repository == null) null else { { offlineMode = false } }
        )
        authState is AuthState.Loading -> LaunchSplashScreen()
        authState is AuthState.SignedIn -> {
            val currentProfile = (authState as AuthState.SignedIn).profile
            val profile = profileOverride?.takeIf { it.id == currentProfile.id } ?: currentProfile
            PdfReaderScreen(
                profile = profile,
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
                cloudWorkerUrl = BuildConfig.CLOUDFLARE_WORKER_URL,
                cloudAuthRepository = repository,
                onUpdateDisplayName = { name ->
                    repository.updateDisplayName(name)
                    val currentProfile = profileOverride?.takeIf { it.id == profile.id } ?: profile
                    profileOverride = currentProfile.copy(displayName = name.trim())
                },
                onUpdateUsername = { username ->
                    repository.updateUsername(username)
                    val currentProfile = profileOverride?.takeIf { it.id == profile.id } ?: profile
                    profileOverride = currentProfile.copy(username = username.trim().lowercase())
                },
                onSignOut = { scope.launch { repository.signOut() } }
            )
        }
        else -> AuthScreen(
            state = authState,
            darkTheme = darkTheme,
            onToggleTheme = onToggleTheme,
            onContinueOffline = { offlineMode = true },
            onSignIn = { email, password -> repository.signIn(email, password) },
            onSignUp = { name, email, password -> repository.signUp(name, email, password) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthScreen(
    state: AuthState,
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
    val fieldShape = RoundedCornerShape(14.dp)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {},
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                ),
                actions = {
                    ThemeToggleButton(darkTheme = darkTheme, onToggle = onToggleTheme)
                }
            )
        }
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(64.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 2.dp
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = stringResource(R.string.app_brand_name),
                    tint = Color.Unspecified,
                    modifier = Modifier.fillMaxSize().padding(4.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            AppBrandNameText(
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isCreatingAccount) "Create your account" else "Welcome back",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Sign in to sync your profile, or continue as a guest on this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isCreatingAccount) {
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Display name") },
                            singleLine = true,
                            shape = fieldShape,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isBusy
                        )
                    }
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        shape = fieldShape,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        shape = fieldShape,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy
                    )
                    message?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (state is AuthState.Unavailable) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = {
                            message = null
                            isBusy = true
                            scope.launch {
                                try {
                                    if (isCreatingAccount) {
                                        val result = onSignUp(displayName, email, password)
                                        message = if (result == SignUpResult.EMAIL_CONFIRMATION_REQUIRED) {
                                            "Check your email to confirm your account, then sign in."
                                        } else null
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
                        shape = CircleShape,
                        enabled = !isBusy && email.isNotBlank() && password.length >= 6 &&
                            (!isCreatingAccount || displayName.isNotBlank())
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(if (isCreatingAccount) "Create account" else "Sign in")
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = onContinueOffline,
                enabled = !isBusy,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Continue as guest")
            }
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(
                    onClick = {
                        isCreatingAccount = !isCreatingAccount
                        message = null
                    },
                    enabled = !isBusy
                ) {
                    Text(
                        if (isCreatingAccount) "Already have an account? Sign in"
                        else "New here? Create an account"
                    )
                }
            }
        }
    }
}
