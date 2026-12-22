package com.example.musamer.ui.reader

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.LruCache
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.legere.pdfiumandroid.suspend.PdfiumCoreKt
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

private data class BitmapCacheKey(val pageNumber: Int, val targetWidth: Int)

/**
 * Owns one thread-safe PDFium document session plus LRU caches for a single open PDF.
 * Uses [PdfiumCoreKt] (coroutine-based PDFium wrapper) for rendering and text extraction.
 */
internal class PdfDocumentSession(context: Context, private val uri: Uri) {

    private val appContext = context.applicationContext
    private val renderMutex = Mutex()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pdfiumCore by lazy { PdfiumCoreKt(Dispatchers.IO) }
    private var pdfDocument: io.legere.pdfiumandroid.suspend.PdfDocumentKt? = null
    private var textRecognizer: TextRecognizer? = null

    @Volatile private var isClosed = false

    private val maxBitmapCacheBytes = computeBitmapCacheBudgetBytes(appContext)
    private val bitmapCache = object : LruCache<BitmapCacheKey, Bitmap>(maxBitmapCacheBytes) {
        override fun sizeOf(key: BitmapCacheKey, value: Bitmap) =
            value.allocationByteCount.coerceAtLeast(1)
    }
    private val textCache = LruCache<Int, List<PdfTextLine>>(TEXT_CACHE_MAX_PAGES)

    private val trimCallbacks = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onLowMemory() { bitmapCache.evictAll() }
        override fun onTrimMemory(level: Int) {
            when {
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> bitmapCache.evictAll()
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ->
                    bitmapCache.trimToSize(maxBitmapCacheBytes / 2)
            }
        }
    }

    init { appContext.registerComponentCallbacks(trimCallbacks) }

    fun getCachedPage(pageNumber: Int, targetWidth: Int): CachedPdfPage? {
        val bitmap = bitmapCache.get(BitmapCacheKey(pageNumber, targetWidth)) ?: return null
        return CachedPdfPage(bitmap, textCache.get(pageNumber).orEmpty())
    }

    fun getCachedBitmap(pageNumber: Int, targetWidth: Int): Bitmap? =
        bitmapCache.get(BitmapCacheKey(pageNumber, targetWidth))

    fun getCachedText(pageNumber: Int): List<PdfTextLine>? = textCache.get(pageNumber)

    suspend fun getPageCount(): Int = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            check(!isClosed) { "PDF session is closed" }
            ensureDocumentLocked().getPageCount()
        }
    }

    suspend fun renderPage(pageNumber: Int, targetWidth: Int): CachedPdfPage =
        withContext(Dispatchers.IO) {
            val safeWidth = targetWidth.coerceIn(1, MAX_RENDER_WIDTH_PX)
            val key = BitmapCacheKey(pageNumber, safeWidth)

            // Fast path: both cached.
            val cachedBitmap = bitmapCache.get(key)
            val cachedText = textCache.get(pageNumber)
            if (cachedBitmap != null && cachedText != null) {
                return@withContext CachedPdfPage(cachedBitmap, cachedText)
            }

            renderMutex.withLock {
                check(!isClosed) { "PDF session is closed" }
                val bmpAfterLock = bitmapCache.get(key)
                val txtAfterLock = textCache.get(pageNumber)
                if (bmpAfterLock != null && txtAfterLock != null) {
                    return@withLock CachedPdfPage(bmpAfterLock, txtAfterLock)
                }

                val doc = ensureDocumentLocked()
                val page = doc.openPage(pageNumber) ?: error("Could not open page $pageNumber")
                page.use {
                    // getPageWidthPoint / getPageHeightPoint return PDF points (no screenDpi needed)
                    val pageW = page.getPageWidthPoint()
                    val pageH = page.getPageHeightPoint()

                    val bitmap = if (bmpAfterLock == null) {
                        val h = if (pageW > 0) {
                            (safeWidth.toLong() * pageH / pageW)
                                .coerceIn(1L, MAX_RENDER_HEIGHT_PX.toLong()).toInt()
                        } else safeWidth
                        val bmp = Bitmap.createBitmap(safeWidth, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        // renderPageBitmap(bitmap, startX, startY, drawSizeX, drawSizeY,
                        //                  renderAnnot=false, textMask=false, screenDpi=72)
                        page.renderPageBitmap(bmp, 0, 0, safeWidth, h, false, false, 72)
                        bitmapCache.put(key, bmp)
                        bmp
                    } else bmpAfterLock

                    val textLines = if (txtAfterLock == null) {
                        val embeddedLines = page.extractPdfiumText(pageW.toFloat(), pageH.toFloat())
                        val lines = embeddedLines.ifEmpty {
                            val recognizer = textRecognizer ?: TextRecognition
                                .getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                                .also { textRecognizer = it }
                            bitmap.recognizeTextLines(recognizer)
                        }
                        textCache.put(pageNumber, lines)
                        lines
                    } else txtAfterLock

                    CachedPdfPage(bitmap, textLines)
                }
            }
        }

    fun close() {
        if (isClosed) return
        isClosed = true
        appContext.unregisterComponentCallbacks(trimCallbacks)
        bitmapCache.evictAll()
        textCache.evictAll()
        cleanupScope.launch {
            renderMutex.withLock {
                runCatching { pdfDocument?.close() }
                pdfDocument = null
                textRecognizer?.close()
                textRecognizer = null
            }
            cleanupScope.cancel()
        }
    }

    private suspend fun ensureDocumentLocked(): io.legere.pdfiumandroid.suspend.PdfDocumentKt {
        pdfDocument?.let { return it }
        val fd = appContext.contentResolver.openFileDescriptor(uri, "r")
            ?: error("Cannot open this PDF")
        return pdfiumCore.newDocument(fd).also { pdfDocument = it }
    }

    companion object {
        internal const val MAX_RENDER_WIDTH_PX = 1800
        private const val MAX_RENDER_HEIGHT_PX = 12_000
        private const val TEXT_CACHE_MAX_PAGES = 100
        private const val MIN_CACHE_BYTES = 24L * 1024L * 1024L
        private const val MAX_CACHE_BYTES = 96L * 1024L * 1024L

        private fun computeBitmapCacheBudgetBytes(context: Context): Int {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memMb = am?.memoryClass ?: 128
            return (memMb * 1024L * 1024L / 6L).coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES).toInt()
        }
    }
}
