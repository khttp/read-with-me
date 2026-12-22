package com.example.musamer.ui.reader

import android.graphics.RectF
import android.graphics.Bitmap
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognizer
import io.legere.pdfiumandroid.suspend.PdfPageKt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A selectable text line positioned over its matching line in the rendered PDF page. */
internal data class PdfTextLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val lineHeight: Float
)

/**
 * Extracts selectable text lines from a PDFium page using the rect-based text API.
 *
 * PDFium groups characters into horizontal line rectangles. Each rect becomes one
 * [PdfTextLine] with page-relative coordinates (0–1 range). Works on all Android
 * versions (API 24+), handles RTL/Arabic, bidi, and multi-column layouts.
 *
 * Returns an empty list for scanned PDFs with no embedded text layer.
 *
 * @param pageWidthPt  Page width in PDF points (from [PdfPageKt.getPageWidthPoint]).
 * @param pageHeightPt Page height in PDF points (from [PdfPageKt.getPageHeightPoint]).
 */
internal suspend fun PdfPageKt.extractPdfiumText(
    pageWidthPt: Float,
    pageHeightPt: Float
): List<PdfTextLine> {
    if (pageWidthPt <= 0f || pageHeightPt <= 0f) return emptyList()

    return runCatching {
        openTextPage().use { textPage ->
            val charCount = textPage.textPageCountChars()
            if (charCount <= 0) return@runCatching emptyList()

            // Ask PDFium to group all characters into line rectangles.
            val rectCount = textPage.textPageCountRects(0, charCount)
            if (rectCount <= 0) return@runCatching emptyList()

            val lines = mutableListOf<PdfTextLine>()

            for (i in 0 until rectCount) {
                val rect: RectF = textPage.textPageGetRect(i) ?: continue
                if (rect.width() <= 0 || rect.height() <= 0) continue

                // PDFium uses bottom-left origin; convert to top-left.
                val top = pageHeightPt - rect.top
                val bottom = pageHeightPt - rect.bottom
                val lineTop = minOf(top, bottom)
                val lineBottom = maxOf(top, bottom)
                val lineHeight = lineBottom - lineTop

                val text = textPage.textPageGetBoundedText(rect, MAX_CHARS_PER_LINE)
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: continue

                lines.add(
                    PdfTextLine(
                        text = text,
                        left = (rect.left / pageWidthPt).coerceIn(0f, 1f),
                        top = (lineTop / pageHeightPt).coerceIn(0f, 1f),
                        right = (rect.right / pageWidthPt).coerceIn(0f, 1f),
                        lineHeight = (lineHeight / pageHeightPt).coerceIn(0f, 1f)
                    )
                )
            }

            lines
        }
    }.getOrDefault(emptyList())
}

internal suspend fun Bitmap.recognizeTextLines(
    recognizer: TextRecognizer
): List<PdfTextLine> {
    val result = try {
        recognizer.process(InputImage.fromBitmap(this, 0)).awaitResult()
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        Log.w("PdfTextRecognition", "On-device OCR could not read this PDF page.", error)
        return emptyList()
    }

    return result.textBlocks.flatMap { block ->
        block.lines.mapNotNull { line ->
            val bounds = line.boundingBox ?: return@mapNotNull null
            if (bounds.width() <= 0 || bounds.height() <= 0) return@mapNotNull null
            PdfTextLine(
                text = line.text,
                left = (bounds.left.toFloat() / width).coerceIn(0f, 1f),
                top = (bounds.top.toFloat() / height).coerceIn(0f, 1f),
                right = (bounds.right.toFloat() / width).coerceIn(0f, 1f),
                lineHeight = (bounds.height().toFloat() / height).coerceIn(0f, 1f)
            )
        }
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { result ->
        if (continuation.isActive) continuation.resume(result)
    }
    addOnFailureListener { error ->
        if (continuation.isActive) continuation.resumeWithException(error)
    }
    addOnCanceledListener {
        if (continuation.isActive) continuation.cancel()
    }
}

private const val MAX_CHARS_PER_LINE = 500
