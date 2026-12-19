package com.example.CollaporativeReading.ui.reader

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class CachedPdfPage(
    val bitmap: Bitmap,
    val textLines: List<PdfTextLine>
)

private data class BitmapCacheKey(
    val pageNumber: Int,
    val targetWidth: Int
)

/**
 * Owns one thread-safe [PdfRenderer] session plus byte-sized LRU caches for a single open PDF.
 * Keeping the renderer open and caching recent pages avoids re-opening the file descriptor,
 * re-rendering bitmaps, and re-running OCR when scrolling back to recently viewed pages.
 */
internal class PdfDocumentSession(
    context: Context,
    private val uri: Uri
) {
    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver
    private val renderMutex = Mutex()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var textRecognizer: TextRecognizer? = null
    @Volatile
    private var isClosed = false

    private val maxBitmapCacheBytes: Int = computeBitmapCacheBudgetBytes(appContext)
    private val bitmapCache = object : LruCache<BitmapCacheKey, Bitmap>(maxBitmapCacheBytes) {
        override fun sizeOf(key: BitmapCacheKey, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }
    private val textCache = LruCache<Int, List<PdfTextLine>>(TEXT_CACHE_MAX_PAGES)

    private val trimCallbacks = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(newConfig: Configuration) = Unit

        @Suppress("OVERRIDE_DEPRECATION")
        override fun onLowMemory() {
            bitmapCache.evictAll()
        }

        override fun onTrimMemory(level: Int) {
            when {
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> bitmapCache.evictAll()
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                    bitmapCache.trimToSize(maxBitmapCacheBytes / 2)
                }
            }
        }
    }

    init {
        appContext.registerComponentCallbacks(trimCallbacks)
    }

    fun getCachedPage(pageNumber: Int, targetWidth: Int): CachedPdfPage? {
        val bitmap = bitmapCache.get(BitmapCacheKey(pageNumber, targetWidth)) ?: return null
        val textLines = textCache.get(pageNumber).orEmpty()
        return CachedPdfPage(bitmap = bitmap, textLines = textLines)
    }

    fun getCachedBitmap(pageNumber: Int, targetWidth: Int): Bitmap? =
        bitmapCache.get(BitmapCacheKey(pageNumber, targetWidth))

    fun getCachedText(pageNumber: Int): List<PdfTextLine>? = textCache.get(pageNumber)

    suspend fun getPageCount(): Int = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            check(!isClosed) { "PDF session is closed" }
            ensureRendererLocked().pageCount
        }
    }

    suspend fun renderPage(pageNumber: Int, targetWidth: Int): CachedPdfPage =
        withContext(Dispatchers.IO) {
            val safeWidth = targetWidth.coerceIn(1, MAX_RENDER_WIDTH_PX)
            val key = BitmapCacheKey(pageNumber, safeWidth)
            val (rendered, cachedText) = renderMutex.withLock {
                check(!isClosed) { "PDF session is closed" }
                val existingBitmap = bitmapCache.get(key)
                val existingText = textCache.get(pageNumber)
                if (existingBitmap != null && existingText != null) {
                    return@withContext CachedPdfPage(existingBitmap, existingText)
                }
                if (existingBitmap != null) {
                    existingBitmap to null
                } else {
                    val activeRenderer = ensureRendererLocked()
                    activeRenderer.openPage(pageNumber).use { page ->
                        val height = (safeWidth.toLong() * page.height / page.width)
                            .coerceIn(1L, MAX_RENDER_HEIGHT_PX.toLong())
                            .toInt()
                        val bitmap = Bitmap.createBitmap(safeWidth, height, Bitmap.Config.ARGB_8888)
                            .also { image ->
                                image.eraseColor(Color.WHITE)
                                page.render(
                                    image,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                )
                            }
                        bitmapCache.put(key, bitmap)
                        val extracted = existingText ?: page.extractEmbeddedText()
                            .takeIf { it.isNotEmpty() }
                        if (extracted != null) {
                            textCache.put(pageNumber, extracted)
                        }
                        bitmap to extracted
                    }
                }
            }

            if (cachedText != null) {
                return@withContext CachedPdfPage(rendered, cachedText)
            }

            // Run OCR outside the renderer mutex so other pages can render in parallel.
            val ocrLines = runCatching {
                val recognizer = ensureRecognizer() ?: return@runCatching emptyList()
                rendered.recognizeText(recognizer)
            }.getOrDefault(emptyList())
            if (!isClosed) {
                textCache.put(pageNumber, ocrLines)
            }
            CachedPdfPage(rendered, ocrLines)
        }

    fun close() {
        if (isClosed) return
        isClosed = true
        appContext.unregisterComponentCallbacks(trimCallbacks)
        bitmapCache.evictAll()
        textCache.evictAll()
        cleanupScope.launch {
            renderMutex.withLock {
                runCatching { renderer?.close() }
                runCatching { descriptor?.close() }
                runCatching { textRecognizer?.close() }
                renderer = null
                descriptor = null
                textRecognizer = null
            }
            cleanupScope.cancel()
        }
    }

    private fun ensureRendererLocked(): PdfRenderer {
        renderer?.let { return it }
        val fileDescriptor = contentResolver.openFileDescriptor(uri, "r")
            ?: error("Cannot open this PDF")
        val pdfRenderer = PdfRenderer(fileDescriptor)
        descriptor = fileDescriptor
        renderer = pdfRenderer
        return pdfRenderer
    }

    private suspend fun ensureRecognizer(): TextRecognizer? = renderMutex.withLock {
        if (isClosed) return@withLock null
        textRecognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            .also { textRecognizer = it }
    }

    companion object {
        internal const val MAX_RENDER_WIDTH_PX = 1800
        private const val MAX_RENDER_HEIGHT_PX = 12_000
        private const val TEXT_CACHE_MAX_PAGES = 100
        private const val MIN_CACHE_BYTES = 24L * 1024L * 1024L
        private const val MAX_CACHE_BYTES = 96L * 1024L * 1024L

        private fun computeBitmapCacheBudgetBytes(context: Context): Int {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memoryClassMb = activityManager?.memoryClass ?: 128
            // Reserve 1/6 of the app's heap class, bounded between 24 MB and 96 MB.
            return (memoryClassMb * 1024L * 1024L / 6L)
                .coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES)
                .toInt()
        }
    }
}
