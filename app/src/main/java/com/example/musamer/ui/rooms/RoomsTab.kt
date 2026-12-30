package com.example.musamer.ui.rooms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.musamer.R
import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.PendingRoomInvitations
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.RoomInvitation
import com.example.musamer.ui.components.AppCard
import com.example.musamer.ui.components.EmptyStateCard
import com.example.musamer.ui.components.GroupedRow
import com.example.musamer.ui.components.GroupedRowGap
import com.example.musamer.ui.components.ReadingProgressBar
import com.example.musamer.ui.components.RowIcon
import com.example.musamer.ui.components.SectionHeader
import com.example.musamer.ui.reader.BookCoverImage

/** [bookCounts] maps a room id to its number of books. It is null while the count is unknown. */
@Composable
internal fun RoomsTabContent(
    rooms: List<ReadingRoom>,
    bookCounts: Map<String, Int>?,
    continueReading: BookWithProgress?,
    innerPadding: PaddingValues,
    onRoomClick: (String) -> Unit,
    onOpenBook: (BookWithProgress) -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: (() -> Unit)?,
    pendingInvitations: PendingRoomInvitations,
    onRespondToInvitation: (String, Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(GroupedRowGap)
    ) {
        if (continueReading != null) {
            item(key = "continue_reading") {
                ContinueReadingCard(continueReading, onClick = { onOpenBook(continueReading) })
            }
        }

        val pending = pendingInvitations.incoming + pendingInvitations.joinRequests
        if (pending.isNotEmpty()) {
            item(key = "pending_header") { SectionHeader("Invitations and requests") }
            itemsIndexed(pending, key = { _, item -> "pending_${item.id}" }) { _, item ->
                InvitationCard(item, onRespond = { accept -> onRespondToInvitation(item.id, accept) })
            }
        }

        if (rooms.isEmpty()) {
            item(key = "empty_rooms") {
                EmptyStateCard(
                    title = "A good book is better shared",
                    body = "Create your first room, then add a PDF to start reading.",
                    actionLabel = "Create a room",
                    onAction = onCreateRoom,
                    secondaryLabel = "Join with a code",
                    onSecondaryAction = onJoinRoom
                )
            }
        } else {
            item(key = "rooms_header") { SectionHeader("Your rooms") }
            itemsIndexed(rooms, key = { _, room -> room.id }) { index, room ->
                val place = if (room.isShared) "Shared" else "On this device"
                val books = bookCounts?.let { counts ->
                    val count = counts[room.id] ?: 0
                    if (count == 1) " · 1 book" else " · $count books"
                }
                GroupedRow(
                    index = index,
                    count = rooms.size,
                    title = room.name,
                    supporting = place + books.orEmpty(),
                    onClick = { onRoomClick(room.id) },
                    leading = {
                        RowIcon(if (room.isShared) R.drawable.ic_rooms else R.drawable.ic_library)
                    }
                )
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(book: BookWithProgress, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BookCoverImage(
                documentUri = book.documentUri,
                fallbackLetter = book.bookTitle.firstOrNull()?.uppercase() ?: "B",
                modifier = Modifier.size(width = 72.dp, height = 100.dp)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Continue reading", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = book.bookTitle,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                ReadingProgressBar(
                    progress = book.progressFraction,
                    trackColor = MaterialTheme.colorScheme.surface
                )
                Text(book.pageLabel, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** An invitation to this user, or a request to join one of their rooms. */
@Composable
internal fun InvitationCard(item: RoomInvitation, onRespond: (Boolean) -> Unit) {
    val isJoinRequest = item.requestType == "code_request"
    AppCard(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Text(
                text = if (isJoinRequest) {
                    "@${item.otherUsername} wants to join ${item.roomName}"
                } else {
                    "@${item.otherUsername} invited you to ${item.roomName}"
                },
                style = MaterialTheme.typography.bodyLarge
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = { onRespond(false) }) { Text("Decline") }
                FilledTonalButton(onClick = { onRespond(true) }) {
                    Text(if (isJoinRequest) "Approve" else "Accept")
                }
            }
        }
    }
}
