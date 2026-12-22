package com.example.musamer

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.musamer.ui.auth.AuthGate
import com.example.musamer.ui.theme.MusamerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val preferences = remember {
                getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
            }
            val systemDarkTheme = isSystemInDarkTheme()
            var savedDarkTheme by remember {
                mutableStateOf<Boolean?>(
                    if (preferences.contains("dark_theme")) {
                        preferences.getBoolean("dark_theme", systemDarkTheme)
                    } else null
                )
            }
            val darkTheme = savedDarkTheme ?: systemDarkTheme
            MusamerTheme(darkTheme = darkTheme) {
                AuthGate(
                    darkTheme = darkTheme,
                    onToggleTheme = {
                        val nextTheme = !darkTheme
                        savedDarkTheme = nextTheme
                        preferences.edit().putBoolean("dark_theme", nextTheme).apply()
                    }
                )
            }
        }
    }
}
