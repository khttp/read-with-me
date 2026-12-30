package com.example.musamer.ui.theme

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

/** The user's theme choices. Reads and saves them in [preferences]. */
@Stable
class AppearanceState(private val preferences: SharedPreferences) {
    var themeMode by mutableStateOf(loadThemeMode(preferences))
        private set

    /** Use the phone's wallpaper colors instead of the Evergreen palette. */
    var wallpaperColors by mutableStateOf(preferences.getBoolean(KEY_WALLPAPER_COLORS, false))
        private set

    val isDark: Boolean
        @Composable get() = when (themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }

    fun selectThemeMode(mode: ThemeMode) {
        themeMode = mode
        preferences.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun useWallpaperColors(enabled: Boolean) {
        wallpaperColors = enabled
        preferences.edit().putBoolean(KEY_WALLPAPER_COLORS, enabled).apply()
    }

    companion object {
        /** Android offers wallpaper colors from version 12. */
        val supportsWallpaperColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_WALLPAPER_COLORS = "wallpaper_colors"
        /** Written by versions that had only a light/dark toggle. */
        private const val KEY_OLD_DARK_THEME = "dark_theme"

        internal fun loadThemeMode(preferences: SharedPreferences): ThemeMode {
            val saved = preferences.getString(KEY_THEME_MODE, null)
            return when {
                saved != null -> ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM
                !preferences.contains(KEY_OLD_DARK_THEME) -> ThemeMode.SYSTEM
                preferences.getBoolean(KEY_OLD_DARK_THEME, false) -> ThemeMode.DARK
                else -> ThemeMode.LIGHT
            }
        }
    }
}

val LocalAppearance = staticCompositionLocalOf<AppearanceState> {
    error("MusamerTheme provides the appearance.")
}
