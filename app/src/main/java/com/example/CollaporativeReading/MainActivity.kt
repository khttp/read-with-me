package com.example.CollaporativeReading

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.CollaporativeReading.ui.reader.PdfReaderScreen
import com.example.CollaporativeReading.ui.theme.CollaporativeReadingTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CollaporativeReadingTheme {
                PdfReaderScreen()
            }
        }
    }
}
