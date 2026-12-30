package com.example.musamer.ui.rooms

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.musamer.R
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.RoomMember
import com.example.musamer.ui.components.AppCard
import com.example.musamer.ui.components.GroupedRow
import com.example.musamer.ui.components.GroupedRowGap
import com.example.musamer.ui.components.InitialsAvatar
import com.example.musamer.ui.components.RowIcon

private const val AVATARS_SHOWN = 3

/** Who can open the room, and its code. In a shared room it opens the member list. */
@Composable
internal fun RoomAccessCard(
    room: ReadingRoom,
    members: List<RoomMember>,
    onOpenMembers: () -> Unit,
    onCopyCode: () -> Unit
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (room.isShared) onOpenMembers else null
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (members.isEmpty()) {
                RowIcon(if (room.isShared) R.drawable.ic_rooms else R.drawable.ic_library)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                    members.take(AVATARS_SHOWN).forEach { member ->
                        InitialsAvatar(
                            name = member.displayName,
                            modifier = Modifier.border(
                                2.dp,
                                MaterialTheme.colorScheme.surfaceContainer,
                                CircleShape
                            )
                        )
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = when {
                        !room.isShared -> "On this device"
                        members.isEmpty() -> "Members"
                        members.size == 1 -> "1 member"
                        else -> "${members.size} members"
                    },
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Code ${room.code}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onCopyCode) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = "Copy room code",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoomMembersSheet(
    members: List<RoomMember>,
    canManage: Boolean,
    onInvite: () -> Unit,
    onRefresh: () -> Unit,
    onEditPermissions: (RoomMember) -> Unit,
    onRemove: (RoomMember) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupedRowGap)
        ) {
            Row(
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Members",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRefresh) {
                    Icon(painterResource(R.drawable.ic_sync), contentDescription = "Refresh members")
                }
                if (canManage) {
                    FilledTonalButton(onClick = onInvite) { Text("Invite") }
                }
            }
            members.forEachIndexed { index, member ->
                val manageable = canManage && !member.isCreator
                GroupedRow(
                    index = index,
                    count = members.size,
                    title = member.displayName,
                    supporting = "@${member.username}" + if (member.isCreator) " · Creator" else "",
                    leading = { InitialsAvatar(name = member.displayName) },
                    trailing = if (manageable) {
                        {
                            Row {
                                IconButton(onClick = { onEditPermissions(member) }) {
                                    Icon(
                                        painterResource(R.drawable.ic_draw),
                                        contentDescription = "Permissions for ${member.displayName}"
                                    )
                                }
                                IconButton(onClick = { onRemove(member) }) {
                                    Icon(
                                        painterResource(R.drawable.ic_delete),
                                        contentDescription = "Remove ${member.displayName}"
                                    )
                                }
                            }
                        }
                    } else {
                        null
                    }
                )
            }
        }
    }
}
