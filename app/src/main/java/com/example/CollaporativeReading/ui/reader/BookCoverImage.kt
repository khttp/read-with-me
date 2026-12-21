package com.example.CollaporativeReading.ui.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign

/**
 * Loads and displays the first page of a PDF as a cover thumbnail.
 * Shows a tonal placeholder with [fallbackLetter] while loading or on error.
 */
@Composable
fun BookCoverImage(
    documentUri: String,
    fallbackLetter: String,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.small
) {
    val context = LocalContext.current
    var bitmap by remember(documentUri) { mutableStateOf<Bitmap?>(null) }

    // Seed from cache synchronously so there's no flicker on recomposition.
    // On first load, PdfCoverCache.load() renders page 0 on IO and updates state.
    LaunchedEffect(documentUri) {
        if (documentUri.startsWith("shared://")) return@LaunchedEffect
        if (bitmap != null) return@LaunchedEffect
        bitmap = PdfCoverCache.getCached(documentUri)
        if (bitmap == null) {
            bitmap = PdfCoverCache.load(context, documentUri)
        }
    }

    Surface(
        modifier = modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(
                    text = fallbackLetter,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
