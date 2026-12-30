package com.example.musamer.ui.reader

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import android.util.Size
import androidx.pdf.PdfDocument
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private data class PageImageKey(val page: Int, val width: Int, val height: Int, val tile: Rect?)

/**
 * Keeps rendered pages after they leave the screen.
 *
 * The viewer drops a page once it is more than two pages away. Without this cache every page is
 * rendered again when the reader scrolls back to it.
 */
internal class CachedPdfDocument(
    context: Context,
    private val document: PdfDocument
) : PdfDocument by document {

    private val appContext = context.applicationContext
    private val tilingThreshold = appContext.resources.displayMetrics
        .let { maxOf(it.widthPixels, it.heightPixels) }
    private val renderMutex = Mutex()
    private val pageSizes = ConcurrentHashMap<Int, Size>()
    private val images = object : LruCache<PageImageKey, Bitmap>(cacheBudgetBytes(appContext)) {
        override fun sizeOf(key: PageImageKey, value: Bitmap) =
            value.allocationByteCount.coerceAtLeast(1)
    }

    private val memoryCallbacks = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(newConfig: Configuration) = Unit

        @Suppress("OVERRIDE_DEPRECATION")
        override fun onLowMemory() = images.evictAll()

        override fun onTrimMemory(level: Int) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) images.evictAll()
            else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                images.trimToSize(images.maxSize() / 2)
            }
        }
    }

    init {
        appContext.registerComponentCallbacks(memoryCallbacks)
    }

    /** Page size in PDF points, or null until the page has been measured. */
    fun pageSize(page: Int): Size? = pageSizes[page]

    override suspend fun getPageInfo(pageNumber: Int): PdfDocument.PageInfo =
        document.getPageInfo(pageNumber).also(::rememberSize)

    override suspend fun getPageInfo(pageNumber: Int, pageInfoFlags: Long): PdfDocument.PageInfo =
        document.getPageInfo(pageNumber, pageInfoFlags).also(::rememberSize)

    override suspend fun getPageInfos(pageRange: IntRange): List<PdfDocument.PageInfo> =
        document.getPageInfos(pageRange).onEach(::rememberSize)

    override suspend fun getPageInfos(
        pageRange: IntRange,
        pageInfoFlags: Long
    ): List<PdfDocument.PageInfo> =
        document.getPageInfos(pageRange, pageInfoFlags).onEach(::rememberSize)

    override fun getPageBitmapSource(pageNumber: Int): PdfDocument.BitmapSource {
        val source = document.getPageBitmapSource(pageNumber)
        return object : PdfDocument.BitmapSource {
            override val pageNumber = pageNumber

            override suspend fun getBitmap(scaledPageSizePx: Size, tileRegion: Rect?): Bitmap {
                val key = PageImageKey(
                    pageNumber,
                    scaledPageSizePx.width,
                    scaledPageSizePx.height,
                    tileRegion?.let(::Rect)
                )
                images.get(key)?.let { return it }
                return renderMutex.withLock {
                    images.get(key) ?: source.getBitmap(scaledPageSizePx, tileRegion)
                        .also { images.put(key, it) }
                }
            }

            override fun close() = source.close()
        }
    }

    /** Renders [page] ahead of time, at the size the viewer will ask for at this [zoom]. */
    suspend fun prefetch(page: Int, zoom: Float) {
        if (page !in 0 until pageCount) return
        val size = pageSize(page) ?: getPageInfo(page).let { Size(it.width, it.height) }
        val width = (size.width * zoom).roundToInt()
        val height = (size.height * zoom).roundToInt()
        // Above this size the viewer draws tiles, and only for the part on the screen.
        if (width !in 1 until tilingThreshold || height !in 1 until tilingThreshold) return
        getPageBitmapSource(page).use { it.getBitmap(Size(width, height)) }
    }

    /** Where [quote] starts on [page], in PDF points, or null if it cannot be found. */
    suspend fun findQuote(page: Int, quote: String): RectF? {
        val query = quoteSearchText(quote) ?: return null
        return try {
            document.searchDocument(query, page..page)[page]
                ?.firstOrNull()?.bounds?.firstOrNull()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            // Text search needs Android 11 with recent system updates.
            null
        }
    }

    override fun close() {
        appContext.unregisterComponentCallbacks(memoryCallbacks)
        images.evictAll()
        document.close()
    }

    private fun rememberSize(info: PdfDocument.PageInfo) {
        pageSizes[info.pageNum] = Size(info.width, info.height)
    }

    private companion object {
        const val MIN_CACHE_BYTES = 48L * 1024 * 1024
        const val MAX_CACHE_BYTES = 256L * 1024 * 1024

        /** Page images live outside the Java heap, so the budget follows the device's memory. */
        fun cacheBudgetBytes(context: Context): Int {
            val memory = ActivityManager.MemoryInfo()
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                .getMemoryInfo(memory)
            return (memory.totalMem / 32).coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES).toInt()
        }
    }
}

/** The start of the first line of a quote. A search does not match across line breaks. */
internal fun quoteSearchText(quote: String): String? {
    val line = quote.lineSequence().map(String::trim).firstOrNull { it.length >= 4 } ?: return null
    if (line.length <= MAX_QUOTE_SEARCH_CHARS) return line
    val cut = line.take(MAX_QUOTE_SEARCH_CHARS)
    return cut.substringBeforeLast(' ', cut).trim()
}

private const val MAX_QUOTE_SEARCH_CHARS = 40
