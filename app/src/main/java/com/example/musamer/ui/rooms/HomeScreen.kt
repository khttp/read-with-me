package com.example.musamer.ui.rooms

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import android.widget.Toast
import android.util.Log
import com.example.musamer.BuildConfig
import com.example.musamer.R
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.RoomCodeJoinResult
import com.example.musamer.domain.model.PendingRoomInvitations
import com.example.musamer.domain.model.UserProfile
import com.example.musamer.domain.repository.RoomRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class HomeTab { ROOMS, LIBRARY, PROFILE }
private const val HOME_SCREEN_LOG_TAG = "HomeScreen"
private val USERNAME_PATTERN = Regex("^[a-zA-Z0-9_]{3,24}$")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repository: RoomRepository,
    lastOpenedBookId: String?,
    lastOpenedDocumentUri: String?,
    profile: UserProfile? = null,
    guestMode: Boolean = false,
    sharedRoomsEnabled: Boolean = !guestMode,
    darkTheme: Boolean = false,
    onToggleTheme: () -> Unit = {},
    onRequestSignIn: (() -> Unit)? = null,
    onUpdateDisplayName: (suspend (String) -> Unit)? = null,
    onUpdateUsername: (suspend (String) -> Unit)? = null,
    onSignOut: (() -> Unit)? = null,
    onOpenBook: (ReadingBook) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tab = HomeTab.entries[selectedTab]

    val rooms by remember(repository) { repository.observeRooms() }
        .collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var showCreateDialog by remember { mutableStateOf(false) }
    var roomName by remember { mutableStateOf("") }
    var showJoinDialog by remember { mutableStateOf(false) }
    var roomCode by remember { mutableStateOf("") }
    var joinError by remember { mutableStateOf<String?>(null) }
    var selectedRoomId by remember { mutableStateOf<String?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var pendingRoomInvitations by remember { mutableStateOf(PendingRoomInvitations()) }
    var profileName by remember(profile?.displayName) { mutableStateOf(profile?.displayName.orEmpty()) }
    var profileUsername by remember(profile?.username) { mutableStateOf(profile?.username.orEmpty()) }
    var profileError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository, selectedTab, selectedRoomId) {
        try {
            repository.refresh()
            pendingRoomInvitations = repository.listPendingRoomInvitations()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (BuildConfig.DEBUG) {
                Log.e(HOME_SCREEN_LOG_TAG, "Room data refresh failed", error)
            }
            Toast.makeText(
                context,
                error.message ?: "Cloud data could not be refreshed.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Back from room detail goes to rooms list, not outside the app
    BackHandler(enabled = selectedRoomId != null) { selectedRoomId = null }

    val atRoomLimit = sharedRoomsEnabled && !guestMode &&
        rooms.count { it.isCreator } >= RoomRepository.MAX_ROOMS_PER_ACCOUNT
    val openCreateRoom = {
        if (atRoomLimit) {
            Toast.makeText(
                context,
                RoomRepository.accountRoomLimitMessage(),
                Toast.LENGTH_LONG
            ).show()
        } else {
            roomName = ""
            showCreateDialog = true
        }
    }

    val selectedRoom = rooms.firstOrNull { it.id == selectedRoomId }
    if (selectedRoom != null) {
        RoomDetailScreen(
            room = selectedRoom,
            repository = repository,
            lastOpenedBookId = lastOpenedBookId,
            lastOpenedDocumentUri = lastOpenedDocumentUri,
            onBack = { selectedRoomId = null },
            onOpenBook = onOpenBook
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ) {
                NavigationBarItem(
                    selected = tab == HomeTab.ROOMS,
                    onClick = { selectedTab = HomeTab.ROOMS.ordinal },
                    icon = {
                        Icon(
                            painterResource(R.drawable.ic_rooms),
                            contentDescription = "Rooms"
                        )
                    },
                    label = { Text("Rooms") }
                )
                NavigationBarItem(
                    selected = tab == HomeTab.LIBRARY,
                    onClick = { selectedTab = HomeTab.LIBRARY.ordinal },
                    icon = {
                        Icon(
                            painterResource(R.drawable.ic_library),
                            contentDescription = "Library"
                        )
                    },
                    label = { Text("Library") }
                )
                NavigationBarItem(
                    selected = tab == HomeTab.PROFILE,
                    onClick = { selectedTab = HomeTab.PROFILE.ordinal },
                    icon = {
                        Icon(
                            painterResource(R.drawable.ic_person),
                            contentDescription = "Profile"
                        )
                    },
                    label = { Text("Profile") }
                )
            }
        },
        floatingActionButton = {
            if (tab == HomeTab.ROOMS) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (sharedRoomsEnabled && !guestMode) {
                            roomCode = ""
                            joinError = null
                            showJoinDialog = true
                        } else {
                            openCreateRoom()
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = {
                        Text(if (sharedRoomsEnabled && !guestMode) "Join room" else "Create room")
                    }
                )
            }
        }
    ) { innerPadding ->
        when (tab) {
            HomeTab.ROOMS -> RoomsTabContent(
                rooms = rooms,
                profile = profile,
                guestMode = guestMode,
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
                innerPadding = innerPadding,
                onRoomClick = { selectedRoomId = it },
                pendingInvitations = pendingRoomInvitations,
                onRespondToInvitation = { invitationId, accept ->
                    scope.launch {
                        try {
                            repository.respondToRoomInvitation(invitationId, accept)
                            repository.refresh()
                            pendingRoomInvitations = repository.listPendingRoomInvitations()
                            Toast.makeText(
                                context,
                                if (accept) "Room access updated." else "Invitation declined.",
                                Toast.LENGTH_SHORT
                            ).show()
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            Toast.makeText(
                                context,
                                error.message ?: "The invitation could not be updated.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
            HomeTab.LIBRARY -> LibraryScreen(
                repository = repository,
                innerPadding = innerPadding,
                onOpenBook = onOpenBook
            )
            HomeTab.PROFILE -> ProfileTabContent(
                profile = profile,
                guestMode = guestMode,
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
                onRequestSignIn = onRequestSignIn,
                innerPadding = innerPadding,
                onEditProfile = {
                    profileName = profile?.displayName.orEmpty()
                    profileUsername = profile?.username.orEmpty()
                    profileError = null
                    showProfileDialog = true
                },
                onSignOut = onSignOut
            )
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create room") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = roomName,
                        onValueChange = { roomName = it },
                        label = { Text("Room name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Text(
                        text = if (sharedRoomsEnabled) {
                            "This room will be shared with your account and its members."
                        } else {
                            "This room and its books will be saved on this device."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = roomName.isNotBlank(),
                    onClick = {
                        val name = roomName.trim()
                        if (name.isNotEmpty()) {
                            scope.launch {
                                try {
                                    val room = repository.createRoom(name)
                                    selectedRoomId = room.id
                                    showCreateDialog = false
                                } catch (error: Exception) {
                                    if (error is CancellationException) throw error
                                    if (BuildConfig.DEBUG) {
                                        Log.e(HOME_SCREEN_LOG_TAG, "Room creation failed", error)
                                    }
                                    Toast.makeText(
                                        context,
                                        error.message ?: "The room could not be created.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            title = { Text("Join a shared room") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = roomCode,
                        onValueChange = { roomCode = it.uppercase().take(9) },
                        label = { Text("Room code") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Text(
                        "The room owner must approve your request before you join.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    joinError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = roomCode.isNotBlank(),
                    onClick = {
                        scope.launch {
                            try {
                                val code = roomCode.trim().uppercase()
                                if (rooms.any { it.code.equals(code, ignoreCase = true) }) {
                                    joinError = "You are already a member of this room."
                                    return@launch
                                }
                                when (val result = repository.joinRoomByCode(code)) {
                                    is RoomCodeJoinResult.Joined -> {
                                        selectedRoomId = result.room.id
                                        showJoinDialog = false
                                    }
                                    is RoomCodeJoinResult.ApprovalRequested -> {
                                        showJoinDialog = false
                                        Toast.makeText(
                                            context,
                                            "Join request sent to the owner of ${result.roomName}.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                joinError = error.message ?: "Could not join this room."
                                if (BuildConfig.DEBUG) {
                                    Log.e(HOME_SCREEN_LOG_TAG, "Joining room failed", error)
                                }
                            }
                        }
                    }
                ) { Text("Request to join") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showJoinDialog = false
                            openCreateRoom()
                        }
                    ) { Text("Create new room") }
                    TextButton(onClick = { showJoinDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    if (showProfileDialog && profile != null) {
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            title = { Text("Edit profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = {
                            profileName = it.take(80)
                            profileError = null
                        },
                        label = { Text("Display name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    OutlinedTextField(
                        value = profileUsername,
                        onValueChange = {
                            profileUsername = it.take(24)
                            profileError = null
                        },
                        label = { Text("Username") },
                        supportingText = {
                            Text("3–24 letters, numbers, or underscores. Usernames must be unique.")
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    profileError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = profileName.isNotBlank() &&
                        USERNAME_PATTERN.matches(profileUsername.trim()),
                    onClick = {
                        scope.launch {
                            try {
                                onUpdateUsername?.invoke(profileUsername.trim().lowercase())
                                onUpdateDisplayName?.invoke(profileName.trim())
                                showProfileDialog = false
                            } catch (error: Exception) {
                                profileError = profileUpdateError(error)
                            }
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showProfileDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun profileUpdateError(error: Exception): String {
    val details = generateSequence(error as Throwable?) { it.cause }
        .mapNotNull(Throwable::message)
        .joinToString(" ")
        .lowercase()
    return if (
        "23505" in details ||
        "duplicate key" in details ||
        "profiles_username_lower_unique" in details
    ) {
        "That username is already taken. Please choose another."
    } else {
        error.message ?: "Could not update profile."
    }
}

// ---------------------------------------------------------------------------
// Rooms tab
// ---------------------------------------------------------------------------
