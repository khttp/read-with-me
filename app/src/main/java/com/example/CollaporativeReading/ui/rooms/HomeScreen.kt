package com.example.CollaporativeReading.ui.rooms

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.CollaporativeReading.R
import com.example.CollaporativeReading.domain.model.ReadingBook
import com.example.CollaporativeReading.domain.model.ReadingRoom
import com.example.CollaporativeReading.domain.model.UserProfile
import com.example.CollaporativeReading.domain.repository.RoomRepository
import com.example.CollaporativeReading.ui.theme.ThemeToggleButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    repository: RoomRepository,
    lastOpenedBookId: String?,
    lastOpenedDocumentUri: String?,
    profile: UserProfile? = null,
    guestMode: Boolean = false,
    darkTheme: Boolean = false,
    onToggleTheme: () -> Unit = {},
    onUpdateDisplayName: (suspend (String) -> Unit)? = null,
    onSignOut: (() -> Unit)? = null,
    onOpenBook: (ReadingBook) -> Unit
) {
    val rooms by remember(repository) { repository.observeRooms() }
        .collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var showCreateDialog by remember { mutableStateOf(false) }
    var roomName by remember { mutableStateOf("") }
    var selectedRoomId by remember { mutableStateOf<String?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var profileName by remember(profile?.displayName) { mutableStateOf(profile?.displayName.orEmpty()) }
    var profileError by remember { mutableStateOf<String?>(null) }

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

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(Modifier.size(52.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "READ TOGETHER",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Your library", style = MaterialTheme.typography.displaySmall)
                    Text(
                        "A thoughtful space for every book.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ThemeToggleButton(darkTheme = darkTheme, onToggle = onToggleTheme)
            }
            if (guestMode) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Guest mode · saved on this phone",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(22.dp))
            if (profile != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Signed in as ${profile.displayName}",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        profileName = profile.displayName
                        profileError = null
                        showProfileDialog = true
                    }) { Text("Edit") }
                    TextButton(onClick = { onSignOut?.invoke() }) { Text("Sign out") }
                }
                Spacer(Modifier.height(14.dp))
            }
            Button(
                onClick = {
                    roomName = ""
                    showCreateDialog = true
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text("Create a room")
            }
            Spacer(Modifier.height(26.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your rooms", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        rooms.size.toString(),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        if (rooms.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp, vertical = 8.dp),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    AppLogo(Modifier.size(92.dp))
                    Spacer(Modifier.height(18.dp))
                    Text("A good book is better shared", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Create your first room, then add a PDF to start reading.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(rooms, key = ReadingRoom::id) { room ->
                    RoomCard(room, onClick = { selectedRoomId = room.id })
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create room") },
            text = {
                Column {
                    OutlinedTextField(
                        value = roomName,
                        onValueChange = { roomName = it },
                        label = { Text("Room name") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "A unique ID will be generated automatically.",
                        style = MaterialTheme.typography.bodySmall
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
                                val room = repository.createRoom(name)
                                selectedRoomId = room.id
                                showCreateDialog = false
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

    if (showProfileDialog && profile != null) {
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            title = { Text("Edit profile") },
            text = {
                Column {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it.take(80) },
                        label = { Text("Display name") },
                        singleLine = true
                    )
                    profileError?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            onUpdateDisplayName?.invoke(profileName)
                            showProfileDialog = false
                        } catch (error: Exception) {
                            profileError = error.message ?: "Could not update profile."
                        }
                    }
                }, enabled = profileName.isNotBlank()) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showProfileDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AppLogo(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = Color(0xFF123B46)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "Collaborative Reading",
            tint = Color.Unspecified,
            modifier = Modifier.fillMaxSize().padding(2.dp)
        )
    }
}

private fun copyRoomId(context: Context, roomId: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Room ID", roomId))
    Toast.makeText(context, "Room ID copied", Toast.LENGTH_SHORT).show()
}

@Composable
private fun RoomCard(room: ReadingRoom, onClick: () -> Unit) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.padding(5.dp)
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(room.name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Local room",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { copyRoomId(context, room.id) },
                modifier = Modifier.semantics { contentDescription = "Copy room ID" }
            ) {
                Icon(painterResource(R.drawable.ic_copy), contentDescription = null)
            }
            Icon(
                painter = painterResource(R.drawable.ic_arrow_forward),
                contentDescription = "Open ${room.name}",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun RoomDetailScreen(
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
    var showRenameDialog by remember(room.id) { mutableStateOf(false) }
    var showDeleteRoomDialog by remember(room.id) { mutableStateOf(false) }
    var roomNameDraft by remember(room.id) { mutableStateOf(room.name) }
    var bookToRemove by remember { mutableStateOf<ReadingBook?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch {
                val title = withContext(Dispatchers.IO) { documentDisplayName(context, uri) }
                repository.addBook(room.id, title, uri.toString())
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.semantics { contentDescription = "Back to rooms" }
            ) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    "READING ROOM",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(room.name, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            }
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
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "ROOM ID",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(
                        onClick = { copyRoomId(context, room.id) },
                        modifier = Modifier.semantics { contentDescription = "Copy room ID" }
                    ) {
                        Icon(painterResource(R.drawable.ic_copy), contentDescription = null)
                    }
                }
            }
        }
        Button(
            onClick = { picker.launch(arrayOf("application/pdf")) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).height(54.dp),
            shape = MaterialTheme.shapes.medium
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Add a PDF")
        }
        val lastOpenedBook = books.firstOrNull { it.id == lastOpenedBookId }
            ?: books.firstOrNull { it.documentUri == lastOpenedDocumentUri }
        if (lastOpenedBook != null) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)
                    .clickable { onOpenBook(lastOpenedBook) },
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "PICK UP WHERE YOU LEFT OFF",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(lastOpenedBook.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                    Icon(
                        painterResource(R.drawable.ic_arrow_forward),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Books in this room", style = MaterialTheme.typography.titleLarge)
            Text(
                "${books.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (books.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp, vertical = 8.dp),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Your bookshelf is waiting", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Add a PDF to start this room's library.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(books, key = ReadingBook::id) { book ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenBook(book) },
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(48.dp),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("PDF", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                                Text(
                                    "PDF document",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { /* Sync will be added later. */ },
                                modifier = Modifier.semantics {
                                    contentDescription = "Sync ${book.title}"
                                }
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_sync),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { bookToRemove = book },
                                modifier = Modifier.semantics { contentDescription = "Remove ${book.title}" }
                            ) {
                                Icon(painterResource(R.drawable.ic_delete), contentDescription = null)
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
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = roomNameDraft.isNotBlank(),
                    onClick = {
                        val newName = roomNameDraft.trim()
                        scope.launch {
                            repository.renameRoom(room.id, newName)
                            showRenameDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteRoomDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteRoomDialog = false },
            title = { Text("Delete room?") },
            text = {
                Text("This removes the room, its book entries, and their saved reading progress. PDF files on your device are not deleted.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            repository.deleteRoom(room.id)
                            showDeleteRoomDialog = false
                            onBack()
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
                Text("Remove ${book.title} from this room? The PDF file on your device will remain.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            repository.removeBook(book.id)
                            bookToRemove = null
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
