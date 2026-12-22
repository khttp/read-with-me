package com.example.musamer.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.musamer.domain.model.PageComment

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageCommentsSheet(
    pageNumber: Int,
    commentsOnPage: List<PageComment>,
    isSharedRoom: Boolean,
    canAddComment: Boolean,
    currentUserDisplayName: String,
    currentUserUsername: String,
    commentDraft: String,
    editingCommentId: Long?,
    editCommentDraft: String,
    onCommentDraftChange: (String) -> Unit,
    onEditCommentDraftChange: (String) -> Unit,
    onStartEditing: (PageComment) -> Unit,
    onCancelEditing: () -> Unit,
    onSaveEdit: (PageComment, String) -> Unit,
    onRequestDelete: (PageComment) -> Unit,
    onAddComment: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val previewedAuthor = remember { mutableStateOf<CommentAuthorPreview?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Page ${pageNumber + 1} comments",
                style = MaterialTheme.typography.titleLarge
            )
            if (commentsOnPage.isEmpty()) {
                Text(
                    text = "No comments on this page yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            commentsOnPage.forEachIndexed { index, comment ->
                val authorName = comment.authorDisplayName.ifBlank {
                    currentUserDisplayName.ifBlank { "You" }
                }
                val authorUsername = comment.authorUsername.ifBlank {
                    if (comment.isShared) "" else currentUserUsername
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    previewedAuthor.value =
                                        CommentAuthorPreview(authorName, authorUsername)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = authorName.firstOrNull()?.uppercase() ?: "?",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Column {
                                Text(authorName, style = MaterialTheme.typography.titleSmall)
                                if (authorUsername.isNotBlank()) {
                                    Text(
                                        text = "@$authorUsername",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (editingCommentId == comment.id) {
                            OutlinedTextField(
                                value = editCommentDraft,
                                onValueChange = onEditCommentDraftChange,
                                label = { Text("Edit comment") },
                                minLines = 2,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = onCancelEditing) { Text("Cancel") }
                                FilledTonalButton(
                                    enabled = editCommentDraft.isNotBlank(),
                                    onClick = {
                                        onSaveEdit(comment, editCommentDraft.trim())
                                    }
                                ) { Text("Save") }
                            }
                        } else {
                            Text(
                                text = "${index + 1}. ${comment.content}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (comment.canEdit) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = { onStartEditing(comment) }) { Text("Edit") }
                                    TextButton(onClick = { onRequestDelete(comment) }) { Text("Delete") }
                                }
                            }
                        }
                    }
                }
            }
            if (canAddComment) {
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = onCommentDraftChange,
                    label = { Text("Add a comment") },
                    minLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isSharedRoom) "Shared with this room" else "Saved on this device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        enabled = commentDraft.isNotBlank(),
                        shape = CircleShape,
                        onClick = { onAddComment(commentDraft.trim()) }
                    ) { Text("Add") }
                }
            } else {
                Text(
                    text = "Only room owners can post shared comments.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    previewedAuthor.value?.let { author ->
        AlertDialog(
            onDismissRequest = { previewedAuthor.value = null },
            title = { Text("User profile") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = author.displayName.firstOrNull()?.uppercase() ?: "?",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Text(author.displayName, style = MaterialTheme.typography.titleMedium)
                    if (author.username.isNotBlank()) {
                        Text(
                            text = "@${author.username}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { previewedAuthor.value = null }) { Text("Close") }
            }
        )
    }
}

private data class CommentAuthorPreview(
    val displayName: String,
    val username: String
)

@Composable
internal fun DeleteCommentDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete comment?") },
        text = { Text("This comment will be removed from the page.") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
