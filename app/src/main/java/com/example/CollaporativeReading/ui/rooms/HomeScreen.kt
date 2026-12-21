package com.example.CollaporativeReading.ui.rooms

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.example.CollaporativeReading.BuildConfig
import com.example.CollaporativeReading.R
import com.example.CollaporativeReading.domain.model.ReadingBook
import com.example.CollaporativeReading.domain.model.UserProfile
import com.example.CollaporativeReading.domain.repository.RoomRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class HomeTab { ROOMS, LIBRARY, PROFILE }
private const val HOME_SCREEN_LOG_TAG = "HomeScreen"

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
    var profileName by remember(profile?.displayName) { mutableStateOf(profile?.displayName.orEmpty()) }
    var profileError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository, selectedTab, selectedRoomId) {
        try {
            repository.refresh()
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
                        roomName = ""
                        showCreateDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text("Create room") }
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
                onJoinRoom = if (sharedRoomsEnabled && !guestMode) {
                    { showJoinDialog = true; roomCode = ""; joinError = null }
                } else {
                    null
                },
                onEditProfile = {
                    profileName = profile?.displayName.orEmpty()
                    profileError = null
                    showProfileDialog = true
                },
                onSignOut = onSignOut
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
                                val room = repository.joinRoomByCode(roomCode)
                                selectedRoomId = room.id
                                showJoinDialog = false
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                joinError = error.message ?: "Could not join this room."
                                if (BuildConfig.DEBUG) {
                                    Log.e(HOME_SCREEN_LOG_TAG, "Joining room failed", error)
                                }
                            }
                        }
                    }
                ) { Text("Join") }
            },
            dismissButton = {
                TextButton(onClick = { showJoinDialog = false }) { Text("Cancel") }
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
                        onValueChange = { profileName = it.take(80) },
                        label = { Text("Display name") },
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
                    enabled = profileName.isNotBlank(),
                    onClick = {
                        scope.launch {
                            try {
                                onUpdateDisplayName?.invoke(profileName)
                                showProfileDialog = false
                            } catch (error: Exception) {
                                profileError = error.message ?: "Could not update profile."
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

// ---------------------------------------------------------------------------
// Rooms tab
// ---------------------------------------------------------------------------
