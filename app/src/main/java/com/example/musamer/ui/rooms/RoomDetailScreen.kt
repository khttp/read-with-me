package com.example.musamer.ui.rooms

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.musamer.R
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.repository.RoomRepository
import com.example.musamer.ui.components.AppPageTitle
import com.example.musamer.ui.reader.BookCoverImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoomDetailScreen(
    room: ReadingRoom,
    repository: RoomRepository,
    lastOpenedBookId: String?,
    lastOpenedDocumentUri: String?,
    onBack: () -> Unit,
    onOpenBook: (ReadingBook) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val books by remember(repository, room.id) { repository.observeBooks(room.id) }
        .collectAsState(initial = emptyList())
    var roomMembers by remember(room.id) { mutableStateOf(emptyList<com.example.musamer.domain.model.RoomMember>()) }
    var joinRequests by remember(room.id) { mutableStateOf(emptyList<com.example.musamer.domain.model.RoomInvitation>()) }
    var showInviteDialog by remember(room.id) { mutableStateOf(false) }
    var inviteUsername by remember(room.id) { mutableStateOf("") }
    var inviteError by remember(room.id) { mutableStateOf<String?>(null) }
    var showRenameDialog by remember(room.id) { mutableStateOf(false) }
    var showDeleteRoomDialog by remember(room.id) { mutableStateOf(false) }
    var roomNameDraft by remember(room.id) { mutableStateOf(room.name) }
    var bookToRemove by remember { mutableStateOf<ReadingBook?>(null) }
    suspend fun refreshRoomAccess() {
        if (!room.isShared) return
        roomMembers = repository.listRoomMembers(room.id)
        joinRequests = repository.listPendingRoomInvitations().joinRequests
            .filter { it.roomId == room.id && it.requestType == "code_request" }
    }
    LaunchedEffect(repository, room.id, room.isShared) {
        try {
            refreshRoomAccess()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            showRoomError(context, error.message ?: "Room members could not be loaded.")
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
            scope.launch {
                try {
                    val title = withContext(Dispatchers.IO) { documentDisplayName(context, uri) }
                    repository.addBook(room.id, title, uri.toString())
                } catch (error: Exception) {
                    showRoomError(context, error.message ?: "The PDF could not be added.")
                }
            }
        }
    }

    val lastOpenedBook = books.firstOrNull { it.id == lastOpenedBookId }
        ?: books.firstOrNull { it.documentUri == lastOpenedDocumentUri }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = "Back to rooms" }
                    ) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
                    }
                },
                title = { AppPageTitle(pageTitle = room.name, logoSize = 28.dp) },
                actions = {
                    if (room.canManage && room.isCreator) {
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
            if ((!room.isShared || room.canManage) && books.size < RoomRepository.MAX_BOOKS_PER_ROOM) {
                ExtendedFloatingActionButton(
                    onClick = { picker.launch(arrayOf("application/pdf")) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text("Add PDF") }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "room_id_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (room.isShared) "Shared room code" else "Room code",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = room.code,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { copyRoomCode(context, room.code) },
                            modifier = Modifier.semantics { contentDescription = "Copy room code" }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_copy),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (room.isShared) {
                item(key = "room_members_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Members",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (room.canManage) {
                                    TextButton(onClick = {
                                        inviteUsername = ""
                                        inviteError = null
                                        showInviteDialog = true
                                    }) { Text("Invite by username") }
                                }
                                TextButton(onClick = {
                                    scope.launch {
                                        try {
                                            refreshRoomAccess()
                                        } catch (error: Exception) {
                                            if (error is CancellationException) throw error
                                            showRoomError(context, error.message ?: "Room members could not be refreshed.")
                                        }
                                    }
                                }) { Text("Refresh") }
                            }
                            roomMembers.forEach { member ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(member.displayName, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            text = "@${member.username} · ${if (member.role == "owner") "Owner" else "Member"}" +
                                                if (member.isCreator) " · Creator" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (room.canManage && !member.isCreator) {
                                        if (room.isCreator) {
                                            TextButton(onClick = {
                                                scope.launch {
                                                    try {
                                                        repository.setRoomMemberOwner(
                                                            room.id,
                                                            member.userId,
                                                            member.role != "owner"
                                                        )
                                                        refreshRoomAccess()
                                                    } catch (error: Exception) {
                                                        showRoomError(context, error.message ?: "The role could not be changed.")
                                                    }
                                                }
                                            }) {
                                                Text(if (member.role == "owner") "Revoke owner" else "Make owner")
                                            }
                                        }
                                        if (member.role != "owner" || room.isCreator) {
                                            TextButton(onClick = {
                                                scope.launch {
                                                    try {
                                                        repository.removeRoomMember(room.id, member.userId)
                                                        refreshRoomAccess()
                                                    } catch (error: Exception) {
                                                        showRoomError(context, error.message ?: "The member could not be removed.")
                                                    }
                                                }
                                            }) { Text("Remove") }
                                        }
                                    }
                                }
                            }
                            joinRequests.forEach { invitation ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "@${invitation.otherUsername} requested to join",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                repository.respondToRoomInvitation(invitation.id, true)
                                                refreshRoomAccess()
                                            } catch (error: Exception) {
                                                showRoomError(context, error.message ?: "The request could not be accepted.")
                                            }
                                        }
                                    }) { Text("Accept") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                repository.respondToRoomInvitation(invitation.id, false)
                                                refreshRoomAccess()
                                            } catch (error: Exception) {
                                                showRoomError(context, error.message ?: "The request could not be declined.")
                                            }
                                        }
                                    }) { Text("Decline") }
                                }
                            }
                        }
                    }
                }
            }

            if (lastOpenedBook != null) {
                item(key = "resume_card") {
                    Surface(
                        onClick = { onOpenBook(lastOpenedBook) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Continue reading",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = lastOpenedBook.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_forward),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            item(key = "books_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Books",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = books.size.toString(),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (books.size >= RoomRepository.MAX_BOOKS_PER_ROOM) {
                item(key = "book_limit_notice") {
                    Text(
                        text = RoomRepository.roomBookLimitMessage(),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (books.isEmpty()) {
                item(key = "empty_books") {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "Your bookshelf is waiting",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (!room.isShared || room.canManage) {
                                    "Tap Add PDF to build this room's library."
                                } else {
                                    "Only room owners can add PDFs."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(books, key = ReadingBook::id) { book ->
                    Surface(
                        onClick = { onOpenBook(book) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BookCoverImage(
                                documentUri = book.documentUri,
                                fallbackLetter = book.title.firstOrNull()?.uppercase() ?: "P",
                                modifier = Modifier.size(width = 48.dp, height = 64.dp),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    text = book.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { /* Sync will be added later. */ },
                                modifier = Modifier.semantics {
                                    contentDescription = "Sync ${book.title}"
                                }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_sync),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (book.canRemove) {
                                IconButton(
                                    onClick = { bookToRemove = book },
                                    modifier = Modifier.semantics {
                                        contentDescription = "Remove ${book.title}"
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename room") },
            text = {
                OutlinedTextField(
                    value = roomNameDraft,
                    onValueChange = { roomNameDraft = it },
                    label = { Text("Room name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            },
            confirmButton = {
                TextButton(
                    enabled = roomNameDraft.isNotBlank(),
                    onClick = {
                        val newName = roomNameDraft.trim()
                        scope.launch {
                            try {
                                repository.renameRoom(room.id, newName)
                                showRenameDialog = false
                            } catch (error: Exception) {
                                showRoomError(context, error.message ?: "The room could not be renamed.")
                            }
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showInviteDialog) {
        AlertDialog(
            onDismissRequest = { showInviteDialog = false },
            title = { Text("Invite to ${room.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inviteUsername,
                        onValueChange = { inviteUsername = it.lowercase().filter { char -> char.isLetterOrDigit() || char == '_' }.take(24) },
                        label = { Text("Username") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    inviteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text(
                        "They must accept the invitation before joining.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = inviteUsername.length >= 3,
                    onClick = {
                        scope.launch {
                            try {
                                val username = inviteUsername.trim()
                                if (roomMembers.any { it.username.equals(username, ignoreCase = true) }) {
                                    inviteError = "That user is already a room member."
                                    return@launch
                                }
                                repository.inviteRoomUser(room.id, username)
                                showInviteDialog = false
                                Toast.makeText(context, "Invitation sent.", Toast.LENGTH_SHORT).show()
                            } catch (error: Exception) {
                                inviteError = error.message ?: "Could not invite that user."
                            }
                        }
                    }
                ) { Text("Invite") }
            },
            dismissButton = {
                TextButton(onClick = { showInviteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteRoomDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteRoomDialog = false },
            title = { Text("Delete room?") },
            text = {
                Text(
                    "This removes the room and its saved progress. Shared PDFs are deleted for all members; original files on your device remain."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            try {
                                repository.deleteRoom(room.id)
                                showDeleteRoomDialog = false
                                onBack()
                            } catch (error: Exception) {
                                showRoomError(context, error.message ?: "The room could not be deleted.")
                            }
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteRoomDialog = false }) { Text("Cancel") }
            }
        )
    }

    bookToRemove?.let { book ->
        AlertDialog(
            onDismissRequest = { bookToRemove = null },
            title = { Text("Remove book?") },
            text = {
                Text(
                    if (book.isShared) {
                        "Remove ${book.title} from this room? Its shared PDF will be deleted for all members; the original local file remains."
                    } else {
                        "Remove ${book.title} from this room? The PDF file on your device will remain."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            try {
                                repository.removeBook(book.id)
                                bookToRemove = null
                            } catch (error: Exception) {
                                showRoomError(context, error.message ?: "The book could not be removed.")
                            }
                        }
                    }
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { bookToRemove = null }) { Text("Cancel") }
            }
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
    } ?: "PDF"

internal fun copyRoomCode(context: Context, roomCode: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Room code", roomCode))
    Toast.makeText(context, "Room code copied", Toast.LENGTH_SHORT).show()
}

private fun showRoomError(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}
