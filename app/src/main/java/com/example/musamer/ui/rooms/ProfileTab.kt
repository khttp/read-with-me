package com.example.musamer.ui.rooms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.musamer.domain.model.UserProfile
import com.example.musamer.ui.components.AppCard
import com.example.musamer.ui.components.GroupedRow
import com.example.musamer.ui.components.GroupedRowGap
import com.example.musamer.ui.components.InitialsAvatar
import com.example.musamer.ui.components.SectionHeader
import com.example.musamer.ui.theme.AppearanceState
import com.example.musamer.ui.theme.LocalAppearance
import com.example.musamer.ui.theme.ThemeMode

@Composable
internal fun ProfileTabContent(
    profile: UserProfile?,
    guestMode: Boolean,
    innerPadding: PaddingValues,
    onRequestSignIn: (() -> Unit)?,
    onEditProfile: () -> Unit,
    onChangePassword: (() -> Unit)?,
    onSignOut: (() -> Unit)?,
    onDeleteAccount: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
    ) {
        if (profile != null) {
            AccountCard(profile)
        } else {
            GuestCard(guestMode, onRequestSignIn)
        }

        SectionHeader("Appearance")
        AppearanceSettings()

        if (profile != null) {
            SectionHeader("Account")
            val actions = listOfNotNull(
                "Edit profile" to onEditProfile,
                onChangePassword?.let { "Change password" to it },
                onSignOut?.let { "Sign out" to it },
                onDeleteAccount?.let { DELETE_ACCOUNT to it }
            )
            Column(verticalArrangement = Arrangement.spacedBy(GroupedRowGap)) {
                actions.forEachIndexed { index, (label, action) ->
                    GroupedRow(
                        index = index,
                        count = actions.size,
                        title = label,
                        titleColor = if (label == DELETE_ACCOUNT) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        onClick = action
                    )
                }
            }
        }
    }
}

private const val DELETE_ACCOUNT = "Delete account"

@Composable
private fun AccountCard(profile: UserProfile) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            InitialsAvatar(
                name = profile.displayName,
                size = 56.dp,
                textStyle = MaterialTheme.typography.titleLarge
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = profile.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                listOf(
                    if (profile.username.isBlank()) "Signed in" else "@${profile.username}",
                    profile.email
                ).filter(String::isNotBlank).forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun GuestCard(guestMode: Boolean, onRequestSignIn: (() -> Unit)?) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (guestMode) "Guest mode" else "Not signed in",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Your rooms, books, annotations, and progress are saved on this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onRequestSignIn != null) {
                Button(
                    onClick = onRequestSignIn,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text("Sign in or create a profile")
                }
            } else if (guestMode) {
                Text(
                    text = "Sign-in is not configured in this build.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AppearanceSettings() {
    val appearance = LocalAppearance.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = appearance.themeMode == mode,
                        onClick = { appearance.selectThemeMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                        label = { Text(mode.label) }
                    )
                }
            }
            if (AppearanceState.supportsWallpaperColors) {
                WallpaperColorsSwitch(appearance)
            }
        }
    }
}

@Composable
private fun WallpaperColorsSwitch(appearance: AppearanceState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = appearance.wallpaperColors,
                role = Role.Switch,
                onValueChange = appearance::useWallpaperColors
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Wallpaper colors", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Match the colors of your phone",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = appearance.wallpaperColors, onCheckedChange = null)
    }
}
