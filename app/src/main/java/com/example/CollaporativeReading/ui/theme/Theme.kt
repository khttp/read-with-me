package com.example.CollaporativeReading.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = Forest,
    onPrimary = Color.White,
    primaryContainer = Leaf,
    onPrimaryContainer = ForestDark,
    secondary = Terracotta,
    onSecondary = Color.White,
    secondaryContainer = TerracottaPale,
    onSecondaryContainer = Color(0xFF4B2518),
    tertiary = Color(0xFF816117),
    onTertiary = Color.White,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Stone,
    onSurfaceVariant = MutedInk,
    surfaceContainerLowest = PaperCard,
    surfaceContainerLow = Color(0xFFF9F6EE),
    surfaceContainer = Color(0xFFF0ECE2),
    surfaceContainerHigh = Stone,
    surfaceContainerHighest = Color(0xFFE1DDD2),
    outline = MutedInk,
    outlineVariant = Line,
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = Mint,
    onPrimary = ForestDark,
    primaryContainer = Forest,
    onPrimaryContainer = Color(0xFFD9EEE1),
    secondary = Color(0xFFE6A184),
    onSecondary = Color(0xFF462417),
    secondaryContainer = Color(0xFF653A2B),
    onSecondaryContainer = Color(0xFFFFDBCC),
    tertiary = Color(0xFFE8C879),
    onTertiary = Color(0xFF3E2E00),
    background = Night,
    onBackground = NightInk,
    surface = Night,
    onSurface = NightInk,
    surfaceVariant = NightRaised,
    onSurfaceVariant = NightMuted,
    surfaceContainerLowest = Color(0xFF0D1511),
    surfaceContainerLow = Color(0xFF16201B),
    surfaceContainer = NightCard,
    surfaceContainerHigh = Color(0xFF222E27),
    surfaceContainerHighest = NightRaised,
    outline = NightMuted,
    outlineVariant = Color(0xFF3C4A40),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CollaporativeReadingTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
