package com.example.CollaporativeReading.ui.reader

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/** A selectable text line positioned over its matching line in the rendered PDF page. */
internal data class PdfTextLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val lineHeight: Float
)

/** Reads embedded PDF text on Android 15+, returning no lines when the page has none. */
internal fun PdfRenderer.Page.extractEmbeddedText(): List<PdfTextLine> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return emptyList()
    if (width <= 0 || height <= 0) return emptyList()

    return runCatching {
        textContents.flatMap { content ->
            val bounds = content.bounds
            if (content.text.isBlank() || bounds.isEmpty()) {
                emptyList()
            } else {
                val lines = splitPdfTextIntoLines(content.text, bounds.map { it.width() })
                bounds.mapIndexedNotNull { index, lineBounds ->
                    val line = lines.getOrNull(index)?.takeIf(String::isNotBlank)
                        ?: return@mapIndexedNotNull null
                    PdfTextLine(
                        text = line,
                        left = lineBounds.left / width,
                        top = lineBounds.top / height,
                        right = lineBounds.right / width,
                        lineHeight = lineBounds.height() / height
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}

/** Uses the bundled on-device Latin recognizer to read text from a rendered page bitmap. */
internal suspend fun Bitmap.recognizeText(recognizer: TextRecognizer): List<PdfTextLine> {
    val result = suspendCancellableCoroutine<Text> { continuation ->
        recognizer.process(InputImage.fromBitmap(this, 0))
            .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
            .addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
    }

    return result.textBlocks.flatMap { block ->
        block.lines.mapNotNull { line ->
            val bounds = line.boundingBox ?: return@mapNotNull null
            if (line.text.isBlank() || bounds.width() <= 0 || bounds.height() <= 0) {
                null
            } else {
                PdfTextLine(
                    text = line.text,
                    left = bounds.left.toFloat() / width,
                    top = bounds.top.toFloat() / height,
                    right = bounds.right.toFloat() / width,
                    lineHeight = bounds.height().toFloat() / height
                )
            }
        }
    }
}

private fun splitPdfTextIntoLines(text: String, lineWidths: List<Float>): List<String> {
    val explicitLines = text.replace("\r", "").split('\n')
    if (explicitLines.size == lineWidths.size) return explicitLines
    if (lineWidths.size <= 1) return listOf(text.replace('\n', ' ').trim())

    val normalized = text.replace('\r', ' ').replace('\n', ' ').trim()
    if (normalized.isEmpty()) return emptyList()
    val totalWidth = lineWidths.sum().takeIf { it > 0f } ?: return listOf(normalized)
    val result = mutableListOf<String>()
    var start = 0
    var accumulatedWidth = 0f
    lineWidths.dropLast(1).forEach { width ->
        accumulatedWidth += width
        val target = (normalized.length * accumulatedWidth / totalWidth).roundToInt()
            .coerceIn(start, normalized.length)
        val boundary = (target until normalized.length).firstOrNull { normalized[it].isWhitespace() }
            ?: target
        result += normalized.substring(start, boundary).trim()
        start = boundary
    }
    result += normalized.substring(start).trim()
    return result
}
