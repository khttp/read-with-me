package com.example.musamer.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Process-lifetime LRU cache for PDF cover bitmaps (page 0 only).
 * Uses the system PDF renderer, so the app does not have to ship its own.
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
                fd.use { fileDescriptor ->
                    PdfRenderer(fileDescriptor).use { renderer ->
                        if (renderer.pageCount == 0) return@withContext null
                        renderer.openPage(0).use { page ->
                            val height = (COVER_WIDTH_PX.toLong() * page.height / page.width)
                                .coerceIn(1L, 4000L).toInt()
                            val bitmap = Bitmap.createBitmap(
                                COVER_WIDTH_PX, height, Bitmap.Config.ARGB_8888
                            )
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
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
