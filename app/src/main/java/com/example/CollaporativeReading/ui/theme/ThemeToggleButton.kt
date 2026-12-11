package com.example.CollaporativeReading.ui.theme

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.CollaporativeReading.R

@Composable
fun ThemeToggleButton(
    darkTheme: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onToggle,
        modifier = modifier.semantics {
            contentDescription = if (darkTheme) "Switch to light mode" else "Switch to dark mode"
        }
    ) {
        Icon(
            painter = painterResource(
                if (darkTheme) R.drawable.ic_light_mode else R.drawable.ic_dark_mode
            ),
            contentDescription = null
        )
    }
}
