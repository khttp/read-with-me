package com.example.CollaporativeReading.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import android.util.LruCache
import io.legere.pdfiumandroid.suspend.PdfiumCoreKt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Process-lifetime LRU cache for PDF cover bitmaps (page 0 only).
 * Uses PDFium so covers render accurately on all Android versions, including Arabic/RTL fonts.
 * A new [PdfiumCoreKt] is created per load call to avoid static-init / native-library timing
 * issues; the document is closed immediately after rendering.
 */
object PdfCoverCache {

    private const val TAG = "PdfCoverCache"

    // 480 px is sharp on xxxhdpi (4×) screens at 56–72 dp display sizes.
    const val COVER_WIDTH_PX = 480

    // ~480×640 ARGB_8888 ≈ 1.2 MB per entry; 20 entries ≈ 24 MB max.
    private val cache = object : LruCache<String, Bitmap>(20) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    fun getCached(documentUri: String): Bitmap? = cache.get(documentUri)

    suspend fun load(context: Context, documentUri: String): Bitmap? =
        withContext(Dispatchers.IO) {
            cache.get(documentUri)?.let { return@withContext it }

            try {
                val fd = context.contentResolver.openFileDescriptor(Uri.parse(documentUri), "r")
                    ?: return@withContext null

                // Create PdfiumCoreKt here (not at class-init time) so the native
                // library is guaranteed to be loaded before construction.
                val core = PdfiumCoreKt(Dispatchers.IO)

                fd.use { fileDescriptor ->
                    core.newDocument(fileDescriptor).use { doc ->
                        if (doc.getPageCount() == 0) return@withContext null

                        val page = doc.openPage(0) ?: return@withContext null
                        page.use {
                            val w = COVER_WIDTH_PX
                            val pageW = page.getPageWidthPoint()
                            val pageH = page.getPageHeightPoint()
                            val h = if (pageW > 0) {
                                (w.toLong() * pageH / pageW).coerceIn(1L, 4000L).toInt()
                            } else w

                            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.renderPageBitmap(bitmap, 0, 0, w, h, false, false, 72)
                            cache.put(documentUri, bitmap)
                            bitmap
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load cover for $documentUri", e)
                null
            }
        }

    fun evict(documentUri: String) { cache.remove(documentUri) }
    fun evictAll() { cache.evictAll() }
}
