package com.example.musamer.ui.rooms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.musamer.R
import com.example.musamer.ui.components.GroupedRow
import com.example.musamer.ui.components.GroupedRowGap
import com.example.musamer.ui.components.RowIcon

private val USERNAME_PATTERN = Regex("^[a-zA-Z0-9_]{3,24}$")

@Composable
internal fun DeleteAccountDialog(
    busy: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Delete account?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This deletes your account, your rooms, your shared PDFs, and your comments and highlights. You cannot undo this.")
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onConfirm) {
                Text(if (busy) "Deleting..." else "Delete")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/** Asks a signed-in user whether to create a room or join one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewRoomSheet(
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupedRowGap)
        ) {
            GroupedRow(
                index = 0,
                count = 2,
                title = "Create a room",
                supporting = "Start a new shared library",
                onClick = onCreate,
                leading = { RowIcon(R.drawable.ic_add) }
            )
            GroupedRow(
                index = 1,
                count = 2,
                title = "Join with a code",
                supporting = "Ask the owner to let you in",
                onClick = onJoin,
                leading = { RowIcon(R.drawable.ic_rooms) }
            )
        }
    }
}

@Composable
internal fun CreateRoomDialog(
    roomName: String,
    sharedRoomsEnabled: Boolean,
    onRoomNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create room") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = roomName,
                    onValueChange = onRoomNameChange,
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
            TextButton(enabled = roomName.isNotBlank(), onClick = onConfirm) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun JoinRoomDialog(
    roomCode: String,
    joinError: String?,
    onRoomCodeChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join a shared room") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = roomCode,
                    onValueChange = { onRoomCodeChange(it.uppercase().take(9)) },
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
            TextButton(enabled = roomCode.isNotBlank(), onClick = onConfirm) {
                Text("Request to join")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun EditProfileDialog(
    displayName: String,
    username: String,
    error: String?,
    onDisplayNameChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { onDisplayNameChange(it.take(80)) },
                    label = { Text("Display name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { onUsernameChange(it.take(24)) },
                    label = { Text("Username") },
                    supportingText = {
                        Text("3–24 letters, numbers, or underscores. Usernames must be unique.")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                error?.let {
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
                enabled = displayName.isNotBlank() && USERNAME_PATTERN.matches(username.trim()),
                onClick = onConfirm
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
