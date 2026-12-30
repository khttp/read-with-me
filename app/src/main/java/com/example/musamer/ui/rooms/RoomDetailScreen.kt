package com.example.musamer.ui.rooms

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.musamer.R
import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.RoomMember
import com.example.musamer.domain.model.RoomPermissions
import com.example.musamer.domain.repository.RoomRepository
import com.example.musamer.ui.components.AppTopBar
import com.example.musamer.ui.components.EmptyStateCard
import com.example.musamer.ui.components.GroupedRowGap
import com.example.musamer.ui.components.SectionHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoomDetailScreen(
    room: ReadingRoom,
    repository: RoomRepository,
    library: List<BookWithProgress>,
    onBack: () -> Unit,
    onOpenBook: (ReadingBook) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val books by remember(repository, room.id) { repository.observeBooks(room.id) }
        .collectAsState(initial = emptyList())
    var roomMembers by remember(room.id) { mutableStateOf(emptyList<RoomMember>()) }
    var joinRequests by remember(room.id) { mutableStateOf(emptyList<com.example.musamer.domain.model.RoomInvitation>()) }
    var showMembersSheet by remember(room.id) { mutableStateOf(false) }
    var showInviteDialog by remember(room.id) { mutableStateOf(false) }
    var inviteUsername by remember(room.id) { mutableStateOf("") }
    var invitePermissions by remember(room.id) { mutableStateOf(RoomPermissions.NONE) }
    var inviteError by remember(room.id) { mutableStateOf<String?>(null) }
    var memberToEdit by remember { mutableStateOf<RoomMember?>(null) }
    var showRenameDialog by remember(room.id) { mutableStateOf(false) }
    var showDeleteRoomDialog by remember(room.id) { mutableStateOf(false) }
    var roomNameDraft by remember(room.id) { mutableStateOf(room.name) }
    var bookToRemove by remember { mutableStateOf<ReadingBook?>(null) }
    var isUploading by remember(room.id) { mutableStateOf(false) }
    var uploadProgress by remember(room.id) { mutableStateOf(0f) }
    suspend fun refreshRoomAccess() {
        if (!room.isShared) return
        roomMembers = repository.listRoomMembers(room.id)
        joinRequests = repository.listPendingRoomInvitations().joinRequests
            .filter { it.roomId == room.id && it.requestType == "code_request" }
    }
    fun runRoomAction(fallbackError: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                showRoomError(context, error.message ?: fallbackError)
            }
        }
    }
    LaunchedEffect(repository, room.id, room.isShared) {
        try {
            // Load the PDF list and the member list of this room at the same time.
            coroutineScope {
                val books = async { repository.refreshRoomBooks(room.id) }
                val access = async { refreshRoomAccess() }
                books.await()
                access.await()
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            showRoomError(context, error.message ?: "Room details could not be loaded.")
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            isUploading = true
            uploadProgress = 0f
            scope.launch {
                try {
                    val title = withContext(Dispatchers.IO) { documentDisplayName(context, uri) }
                    repository.addBook(room.id, title, uri.toString()) { progress ->
                        uploadProgress = progress
                    }
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    showRoomError(context, error.message ?: "The PDF could not be added.")
                } finally {
                    isUploading = false
                    uploadProgress = 0f
                }
            }
        }
    }

    val progressByBook = library.associateBy(BookWithProgress::bookId)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = room.name,
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = "Back to rooms" }
                    ) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
                    }
                },
                actions = {
                    if (!room.isShared || room.isCreator) {
                        IconButton(
                            onClick = {
                                roomNameDraft = room.name
                                showRenameDialog = true
                            },
                            modifier = Modifier.semantics { contentDescription = "Rename room" }
                        ) {
                            Icon(painterResource(R.drawable.ic_draw), contentDescription = null)
                        }
                        IconButton(
                            onClick = { showDeleteRoomDialog = true },
                            modifier = Modifier.semantics { contentDescription = "Delete room" }
                        ) {
                            Icon(painterResource(R.drawable.ic_delete), contentDescription = null)
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if ((!room.isShared || room.canAddBooks) && (!room.isShared || books.size < RoomRepository.MAX_BOOKS_PER_ROOM)) {
                ExtendedFloatingActionButton(
                    onClick = { if (!isUploading) picker.launch(arrayOf("application/pdf")) },
                    icon = { if (isUploading) CircularProgressIndicator(Modifier.size(24.dp)) else Icon(painterResource(R.drawable.ic_add), contentDescription = "Add PDF") },
                    text = { if (isUploading) Text("Uploading ${(uploadProgress * 100).toInt()}%") else Text("Add PDF") }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(GroupedRowGap)
        ) {
            item(key = "room_access") {
                RoomAccessCard(
                    room = room,
                    members = roomMembers,
                    onOpenMembers = { showMembersSheet = true },
                    onCopyCode = { copyRoomCode(context, room.code) }
                )
            }

            if (joinRequests.isNotEmpty()) {
                item(key = "requests_header") { SectionHeader("Requests to join") }
                items(joinRequests, key = { "request_${it.id}" }) { request ->
                    InvitationCard(request, onRespond = { accept ->
                        runRoomAction("The request could not be updated.") {
                            repository.respondToRoomInvitation(request.id, accept)
                            refreshRoomAccess()
                        }
                    })
                }
            }

            if (books.isEmpty()) {
                item(key = "empty_books") {
                    EmptyStateCard(
                        title = "Your bookshelf is waiting",
                        body = if (!room.isShared || room.canAddBooks) {
                            "Tap Add PDF to build this room's library."
                        } else {
                            "Only the room creator, or a member with the add PDF permission, can add PDFs."
                        },
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
            } else {
                item(key = "books_header") {
                    SectionHeader(
                        if (room.isShared) {
                            "Books · ${books.size} of ${RoomRepository.MAX_BOOKS_PER_ROOM}"
                        } else {
                            "Books · ${books.size}"
                        }
                    )
                }
                itemsIndexed(books, key = { _, book -> book.id }) { index, book ->
                    val reading = progressByBook[book.id]
                    BookRow(
                        index = index,
                        count = books.size,
                        title = book.title,
                        documentUri = book.documentUri,
                        supporting = reading?.pageLabel,
                        progress = reading?.progressFraction,
                        onClick = { onOpenBook(book) },
                        trailing = if (book.canRemove) {
                            {
                                IconButton(onClick = { bookToRemove = book }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = "Remove ${book.title}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            null
                        }
                    )
                }
            }

            if (room.isShared && books.size >= RoomRepository.MAX_BOOKS_PER_ROOM) {
                item(key = "book_limit_notice") {
                    Text(
                        text = "This room is full. Remove a book to add another.",
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showMembersSheet) {
        RoomMembersSheet(
            members = roomMembers,
            canManage = room.canManage,
            onInvite = {
                inviteUsername = ""
                invitePermissions = RoomPermissions.NONE
                inviteError = null
                showInviteDialog = true
            },
            onRefresh = {
                runRoomAction("Room members could not be refreshed.") { refreshRoomAccess() }
            },
            onEditPermissions = { memberToEdit = it },
            onRemove = { member ->
                runRoomAction("The member could not be removed.") {
                    repository.removeRoomMember(room.id, member.userId)
                    refreshRoomAccess()
                }
            },
            onDismiss = { showMembersSheet = false }
        )
    }

    if (showRenameDialog) {
        RenameRoomDialog(
            roomName = roomNameDraft,
            onRoomNameChange = { roomNameDraft = it },
            onConfirm = {
                val newName = roomNameDraft.trim()
                runRoomAction("The room could not be renamed.") {
                    repository.renameRoom(room.id, newName)
                    showRenameDialog = false
                }
            },
            onDismiss = { showRenameDialog = false }
        )
    }

    if (showInviteDialog) {
        InviteMemberDialog(
            roomName = room.name,
            username = inviteUsername,
            permissions = invitePermissions,
            error = inviteError,
            onUsernameChange = { inviteUsername = it },
            onPermissionsChange = { invitePermissions = it },
            onConfirm = {
                scope.launch {
                    try {
                        val username = inviteUsername.trim()
                        if (roomMembers.any { it.username.equals(username, ignoreCase = true) }) {
                            inviteError = "That user is already a room member."
                            return@launch
                        }
                        repository.inviteRoomUser(room.id, username, invitePermissions)
                        showInviteDialog = false
                        Toast.makeText(context, "Invitation sent.", Toast.LENGTH_SHORT).show()
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        inviteError = error.message ?: "Could not invite that user."
                    }
                }
            },
            onDismiss = { showInviteDialog = false }
        )
    }

    if (showDeleteRoomDialog) {
        DeleteRoomDialog(
            onConfirm = {
                runRoomAction("The room could not be deleted.") {
                    repository.deleteRoom(room.id)
                    showDeleteRoomDialog = false
                    onBack()
                }
            },
            onDismiss = { showDeleteRoomDialog = false }
        )
    }

    memberToEdit?.let { member ->
        EditMemberPermissionsDialog(
            member = member,
            onSave = { draft ->
                runRoomAction("The permissions could not be changed.") {
                    repository.updateRoomMemberPermissions(room.id, member.userId, draft)
                    roomMembers = roomMembers.map {
                        if (it.userId == member.userId) it.copy(permissions = draft) else it
                    }
                    memberToEdit = null
                }
            },
            onDismiss = { memberToEdit = null }
        )
    }

    bookToRemove?.let { book ->
        RemoveBookDialog(
            book = book,
            onConfirm = {
                runRoomAction("The book could not be removed.") {
                    repository.removeBook(book.id)
                    bookToRemove = null
                }
            },
            onDismiss = { bookToRemove = null }
        )
    }
}

private fun documentDisplayName(context: Context, uri: Uri): String =
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }?.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "") ?: "PDF"
