package com.example.musamer.ui.rooms

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.example.musamer.BuildConfig
import com.example.musamer.R
import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.PendingRoomInvitations
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.RoomCodeJoinResult
import com.example.musamer.domain.model.UserProfile
import com.example.musamer.domain.repository.RoomRepository
import com.example.musamer.ui.auth.ResetPasswordScreen
import com.example.musamer.ui.components.AppTopBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private enum class HomeTab(val label: String, val pageTitle: String, val iconRes: Int) {
    ROOMS(label = "Rooms", pageTitle = "Rooms", iconRes = R.drawable.ic_rooms),
    LIBRARY(label = "Library", pageTitle = "My library", iconRes = R.drawable.ic_library),
    PROFILE(label = "Profile", pageTitle = "Profile", iconRes = R.drawable.ic_person)
}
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
    onRequestSignIn: (() -> Unit)? = null,
    onUpdateDisplayName: (suspend (String) -> Unit)? = null,
    onUpdateUsername: (suspend (String) -> Unit)? = null,
    onChangePassword: (suspend (String) -> Unit)? = null,
    onSignOut: (() -> Unit)? = null,
    onDeleteAccount: (suspend () -> Unit)? = null,
    onOpenBook: (ReadingBook) -> Unit,
    selectedRoomId: String? = null,
    onSelectedRoomIdChange: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showChangePassword by rememberSaveable { mutableStateOf(false) }

    if (showChangePassword && onChangePassword != null) {
        ResetPasswordScreen(
            onSetPassword = onChangePassword,
            onDone = {
                showChangePassword = false
                Toast.makeText(context, "Password changed.", Toast.LENGTH_SHORT).show()
            },
            title = "Change your password",
            backLabel = "Cancel"
        )
        return
    }
    val tab = HomeTab.entries[selectedTab]

    val rooms by remember(repository) { repository.observeRooms() }
        .collectAsState(initial = emptyList())
    val library by remember(repository) { repository.observeAllBooksWithProgress() }
        .collectAsState(initial = emptyList())
    // Device books are always known. Cloud books are known after the first refresh.
    var libraryLoaded by remember(repository) { mutableStateOf(!sharedRoomsEnabled) }
    val canJoinRooms = sharedRoomsEnabled && !guestMode
    var showNewRoomSheet by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var showCreateDialog by remember { mutableStateOf(false) }
    var roomName by remember { mutableStateOf("") }
    var showJoinDialog by remember { mutableStateOf(false) }
    var roomCode by remember { mutableStateOf("") }
    var joinError by remember { mutableStateOf<String?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var pendingRoomInvitations by remember { mutableStateOf(PendingRoomInvitations()) }
    var profileName by remember(profile?.displayName) { mutableStateOf(profile?.displayName.orEmpty()) }
    var profileUsername by remember(profile?.username) { mutableStateOf(profile?.username.orEmpty()) }
    var profileError by remember { mutableStateOf<String?>(null) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var deleteAccountBusy by remember { mutableStateOf(false) }
    var deleteAccountError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository, selectedTab) {
        try {
            // Start the room refresh and the invitation list together, not one after the other.
            // An invitation error must not hide the room list.
            coroutineScope {
                val invitations = async {
                    try {
                        repository.listPendingRoomInvitations()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        null
                    }
                }
                val books = async {
                    // Only the book counts and the "Continue reading" card need this list.
                    // The Library tab reports its own loading errors.
                    if (tab != HomeTab.ROOMS) return@async
                    try {
                        repository.refreshLibrary()
                        libraryLoaded = true
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        if (BuildConfig.DEBUG) {
                            Log.e(HOME_SCREEN_LOG_TAG, "Library refresh failed", error)
                        }
                    }
                }
                repository.refresh()
                books.await()
                invitations.await()?.let { pendingRoomInvitations = it }
            }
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
    BackHandler(enabled = selectedRoomId != null) { onSelectedRoomIdChange(null) }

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

    val openJoinRoom = {
        roomCode = ""
        joinError = null
        showJoinDialog = true
    }

    val selectedRoom = rooms.firstOrNull { it.id == selectedRoomId }
    if (selectedRoom != null) {
        RoomDetailScreen(
            room = selectedRoom,
            repository = repository,
            library = library,
            onBack = { onSelectedRoomIdChange(null) },
            onOpenBook = onOpenBook
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppTopBar(title = tab.pageTitle)
        },
        bottomBar = {
            NavigationBar {
                HomeTab.entries.forEach { entry ->
                    NavigationBarItem(
                        selected = tab == entry,
                        onClick = { selectedTab = entry.ordinal },
                        icon = {
                            Icon(
                                painterResource(entry.iconRes),
                                contentDescription = null
                            )
                        },
                        label = { Text(entry.label) }
                    )
                }
            }
        },
        floatingActionButton = {
            // The empty state has its own buttons.
            if (tab == HomeTab.ROOMS && rooms.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { if (canJoinRooms) showNewRoomSheet = true else openCreateRoom() },
                    // The button hides its text from screen readers, so the icon has the label.
                    icon = {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = "New room")
                    },
                    text = { Text("New room") }
                )
            }
        }
    ) { innerPadding ->
        when (tab) {
            HomeTab.ROOMS -> RoomsTabContent(
                rooms = rooms,
                bookCounts = library
                    .takeIf { libraryLoaded && it.none { book -> book.roomId.isEmpty() } }
                    ?.groupingBy(BookWithProgress::roomId)
                    ?.eachCount(),
                continueReading = library.firstOrNull { it.bookId == lastOpenedBookId }
                    ?: library.firstOrNull { it.documentUri == lastOpenedDocumentUri },
                innerPadding = innerPadding,
                onRoomClick = { onSelectedRoomIdChange(it) },
                onOpenBook = { onOpenBook(it.toReadingBook()) },
                onCreateRoom = openCreateRoom,
                onJoinRoom = if (canJoinRooms) openJoinRoom else null,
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
                allBooks = library,
                innerPadding = innerPadding,
                onOpenBook = { onOpenBook(it.toReadingBook()) }
            )
            HomeTab.PROFILE -> ProfileTabContent(
                profile = profile,
                guestMode = guestMode,
                onRequestSignIn = onRequestSignIn,
                innerPadding = innerPadding,
                onEditProfile = {
                    profileName = profile?.displayName.orEmpty()
                    profileUsername = profile?.username.orEmpty()
                    profileError = null
                    showProfileDialog = true
                },
                onChangePassword = onChangePassword?.let { { showChangePassword = true } },
                onSignOut = onSignOut,
                onDeleteAccount = onDeleteAccount?.let {
                    {
                        deleteAccountError = null
                        showDeleteAccountDialog = true
                    }
                }
            )
        }
    }

    if (showDeleteAccountDialog && onDeleteAccount != null) {
        DeleteAccountDialog(
            busy = deleteAccountBusy,
            error = deleteAccountError,
            onConfirm = {
                deleteAccountBusy = true
                deleteAccountError = null
                scope.launch {
                    try {
                        onDeleteAccount()
                        showDeleteAccountDialog = false
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        deleteAccountError = error.message
                            ?: "The account could not be deleted. Try again."
                    } finally {
                        deleteAccountBusy = false
                    }
                }
            },
            onDismiss = { showDeleteAccountDialog = false }
        )
    }

    if (showCreateDialog) {
        CreateRoomDialog(
            roomName = roomName,
            sharedRoomsEnabled = sharedRoomsEnabled,
            onRoomNameChange = { roomName = it },
            onConfirm = {
                val name = roomName.trim()
                if (name.isNotEmpty()) {
                    scope.launch {
                        try {
                            val room = repository.createRoom(name)
                            onSelectedRoomIdChange(room.id)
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
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    if (showNewRoomSheet) {
        NewRoomSheet(
            onCreate = {
                showNewRoomSheet = false
                openCreateRoom()
            },
            onJoin = {
                showNewRoomSheet = false
                openJoinRoom()
            },
            onDismiss = { showNewRoomSheet = false }
        )
    }

    if (showJoinDialog) {
        JoinRoomDialog(
            roomCode = roomCode,
            joinError = joinError,
            onRoomCodeChange = { roomCode = it },
            onConfirm = {
                scope.launch {
                    try {
                        val code = roomCode.trim().uppercase()
                        if (rooms.any { it.code.equals(code, ignoreCase = true) }) {
                            joinError = "You are already a member of this room."
                            return@launch
                        }
                        when (val result = repository.joinRoomByCode(code)) {
                            is RoomCodeJoinResult.Joined -> {
                                onSelectedRoomIdChange(result.room.id)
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
            },
            onDismiss = { showJoinDialog = false }
        )
    }

    if (showProfileDialog && profile != null) {
        EditProfileDialog(
            displayName = profileName,
            username = profileUsername,
            error = profileError,
            onDisplayNameChange = {
                profileName = it
                profileError = null
            },
            onUsernameChange = {
                profileUsername = it
                profileError = null
            },
            onConfirm = {
                scope.launch {
                    try {
                        onUpdateUsername?.invoke(profileUsername.trim().lowercase())
                        onUpdateDisplayName?.invoke(profileName.trim())
                        showProfileDialog = false
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        Log.e(HOME_SCREEN_LOG_TAG, "Profile update failed", error)
                        profileError = profileUpdateError(error)
                    }
                }
            },
            onDismiss = { showProfileDialog = false }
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
