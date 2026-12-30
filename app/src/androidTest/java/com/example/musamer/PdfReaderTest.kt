package com.example.musamer

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument as PdfWriter
import android.net.Uri
import android.util.Size
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click
import androidx.core.view.children
import androidx.pdf.SandboxedPdfLoader
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.example.musamer.domain.model.FreehandStroke
import com.example.musamer.domain.model.PageComment
import com.example.musamer.domain.repository.AnnotationRepository
import com.example.musamer.domain.repository.CommentRepository
import com.example.musamer.ui.reader.CachedPdfDocument
import com.example.musamer.ui.reader.PdfDocument
import com.example.musamer.ui.reader.ReaderPdfView
import com.example.musamer.ui.reader.decodePoints
import com.example.musamer.ui.theme.AppearanceState
import com.example.musamer.ui.theme.MusamerTheme
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class PdfReaderTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val strokes = MutableStateFlow(emptyList<FreehandStroke>())
    private val annotations = object : AnnotationRepository {
        override fun observeFreehandStrokes(bookId: String, pageNumber: Int) =
            strokes.map { all -> all.filter { it.pageNumber == pageNumber } }

        override suspend fun addFreehandStroke(stroke: FreehandStroke) {
            strokes.value += stroke
        }

        override suspend fun eraseFreehandStrokes(strokeIds: List<String>) {
            strokes.value = strokes.value.filter { it.id !in strokeIds }
        }

        override suspend fun undoLastFreehandStroke(
            bookId: String, pageNumber: Int, undoneAt: Long
        ) = Unit

        override suspend fun redoLastFreehandStroke(bookId: String, pageNumber: Int) = Unit
    }
    private var comments = emptyList<PageComment>()
    private val commentRepository = object : CommentRepository {
        override fun observePageComments(
            documentUri: String, pageNumber: Int
        ): Flow<List<PageComment>> = flowOf(comments.filter { it.pageNumber == pageNumber })

        override suspend fun addPageComment(
            documentUri: String, pageNumber: Int, anchorText: String?, content: String
        ) = Unit

        override suspend fun editPageComment(
            commentId: Long, content: String, updatedAt: Long, isShared: Boolean
        ) = Unit

        override suspend fun softDeletePageComment(
            commentId: Long, deletedAt: Long, isShared: Boolean
        ) = Unit
    }

    private lateinit var file: File
    private var request by mutableIntStateOf(0)
    private var requestedPage by mutableIntStateOf(0)
    private var zoom by mutableIntStateOf(100)
    private var drawing by mutableStateOf(false)
    private var erasing by mutableStateOf(false)
    private val pages = mutableListOf<Int>()
    private var pageCount = 0
    private var taps = 0
    private var openedComments = -1
    private var quote: Pair<Int, String>? = null

    @Before
    fun writeBook() {
        file = File(compose.activity.cacheDir, "reader-test.pdf")
        val writer = PdfWriter()
        val paint = Paint().apply { textSize = 24f }
        repeat(20) { index ->
            val page = writer.startPage(PdfWriter.PageInfo.Builder(595, 842, index + 1).create())
            page.canvas.drawText("Chapter number ${index + 1}", 60f, 420f, paint)
            writer.finishPage(page)
        }
        file.outputStream().use(writer::writeTo)
        writer.close()
    }

    private fun openReader() {
        val preferences = compose.activity.getSharedPreferences("reader-test", 0)
        compose.setContent {
            MusamerTheme(remember { AppearanceState(preferences) }) {
                PdfDocument(
                    annotationRepository = annotations,
                    commentRepository = commentRepository,
                    sharedAnnotationRepository = null,
                    sharedBookId = null,
                    bookId = "book",
                    uri = Uri.fromFile(file),
                    commentDocumentUri = "book",
                    requestedPage = requestedPage,
                    pageRequestId = request,
                    zoom = zoom,
                    drawingMode = drawing,
                    showAnnotations = true,
                    highlighterMode = false,
                    eraserMode = erasing,
                    penColor = 0xFFD32F2F.toInt(),
                    highlightColor = 0,
                    modifier = Modifier.fillMaxSize().testTag("reader"),
                    onCommentOnText = { page, text -> quote = page to text },
                    onOpenTextComment = { openedComments = it },
                    onZoomTo = { zoom = Math.round(it) },
                    onScreenTap = { taps++ },
                    onPageCount = { pageCount = it },
                    onPageChanged = { pages += it }
                )
            }
        }
        compose.waitUntil(10_000) { pageCount == 20 }
        settle()
    }

    /** The viewer renders and flings outside of Compose, so Compose cannot wait for it. */
    private fun settle(millis: Long = 1_200) {
        Thread.sleep(millis)
        compose.waitForIdle()
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithTag("reader").performTouchInput(block)
    }

    private fun readerView(): ReaderPdfView {
        fun find(view: View): ReaderPdfView? = view as? ReaderPdfView
            ?: (view as? ViewGroup)?.children?.firstNotNullOfOrNull(::find)
        return checkNotNull(find(compose.activity.window.decorView))
    }

    private fun redPixels(): Int {
        val shot = InstrumentationRegistry.getInstrumentation()
            .uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        var count = 0
        for (x in 0 until shot.width step 3) for (y in 0 until shot.height step 3) {
            if (shot.getPixel(x, y) == 0xFFD32F2F.toInt()) count++
        }
        return count
    }

    @Test
    fun reopensOnTheSavedPageWithoutReportingOtherPages() {
        requestedPage = 11
        openReader()
        assertTrue("Reported $pages", pages.all { it == 11 })
        touch { swipeUp(durationMillis = 400) }
        settle()
        assertTrue("Reported $pages", pages.last() > 11)
    }

    @Test
    fun jumpsToTheLastAndFirstPage() {
        openReader()
        compose.runOnIdle { requestedPage = 19; request++ }
        settle()
        assertEquals(19, pages.last())
        compose.runOnIdle { requestedPage = 0; request++ }
        settle()
        assertEquals(0, pages.last())
    }

    @Test
    fun keepsTheSavedZoomWhenOpeningAndChangingPages() {
        zoom = 200
        requestedPage = 5
        openReader()
        assertEquals(200f, readerView().zoomPercent, 1f)
        assertTrue("Reported $pages", pages.all { it == 5 })
        compose.runOnIdle { requestedPage = 6; request++ }
        settle()
        assertEquals(6, pages.last())
        assertEquals(6, readerView().firstVisiblePage)
        assertEquals(200f, readerView().zoomPercent, 1f)
    }

    @Test
    fun pinchingZoomsAndReportsTheNewZoom() {
        openReader()
        touch {
            pinch(
                center - Offset(240f, 0f), center - Offset(440f, 0f),
                center + Offset(240f, 0f), center + Offset(440f, 0f)
            )
        }
        settle()
        assertTrue("Zoom is $zoom", zoom > 130)
        compose.runOnIdle { zoom = 100 }
        settle()
        touch { swipeUp(durationMillis = 400) }
        settle()
        assertTrue("Zoom is $zoom", zoom in 99..101)
    }

    @Test
    fun drawsWhereTheFingerMovesAndErases() {
        openReader()
        compose.runOnIdle { drawing = true }
        touch { swipe(Offset(centerX - 200f, 500f), Offset(centerX + 200f, 500f), 300) }
        settle()
        val points = decodePoints(strokes.value.single().points)
        assertEquals(0, strokes.value.single().pageNumber)
        val width = compose.onNodeWithTag("reader").fetchSemanticsNode().size.width
        assertEquals((width / 2f - 200f) / width, points.first().x, 0.02f)
        assertEquals((width / 2f + 200f) / width, points.last().x, 0.02f)
        assertTrue("The stroke is not visible", redPixels() > 50)

        compose.runOnIdle { erasing = true }
        touch { swipe(Offset(centerX, 420f), Offset(centerX, 580f), 300) }
        settle()
        assertTrue(strokes.value.isEmpty())
        assertEquals(0, redPixels())
    }

    @Test
    fun twoFingersZoomWhileDrawingWithoutLeavingAStroke() {
        openReader()
        compose.runOnIdle { drawing = true }
        touch {
            pinch(
                center - Offset(240f, 0f), center - Offset(440f, 0f),
                center + Offset(240f, 0f), center + Offset(440f, 0f)
            )
        }
        settle()
        assertTrue(strokes.value.isEmpty())
        assertTrue("Zoom is $zoom", zoom > 130)
    }

    @Test
    fun selectedTextBecomesAQuote() {
        openReader()
        // The words are written half way down the first page.
        val width = compose.onNodeWithTag("reader").fetchSemanticsNode().size.width
        val scale = width / 595f
        // The viewer times a long press with the real clock.
        touch { down(Offset(90f * scale, 412f * scale)) }
        Thread.sleep(900)
        touch { up() }
        settle()
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            .wait(Until.findObject(By.text("Comment")), 3_000).click()
        settle(300)
        assertEquals(0 to "Chapter", quote)
        assertEquals(0, taps)
    }

    @Test
    fun tappingAMarkerOpensItsPagesComments() {
        comments = listOf(PageComment(1, "book", 0, "Chapter number 1", "Hi", 0, 0, null))
        openReader()
        val width = compose.onNodeWithTag("reader").fetchSemanticsNode().size.width
        val scale = width / 595f
        val density = compose.activity.resources.displayMetrics.density
        touch { click(Offset(60f * scale - 14 * density, 402f * scale + 14 * density)) }
        settle(700)
        assertEquals(0, openedComments)
        assertEquals(0, taps)
        touch { click(Offset(300f, 300f)) }
        settle(700)
        assertEquals(1, taps)
    }

    @Test
    fun keepsRenderedPages() = runBlocking {
        val context = compose.activity
        val document = CachedPdfDocument(
            context, SandboxedPdfLoader(context).openDocument(Uri.fromFile(file))
        )
        val first = document.getPageBitmapSource(3).use { it.getBitmap(Size(540, 764)) }
        for (page in 4..12) document.prefetch(page, 1f)
        assertNotNull(document.pageSize(12))
        assertSame(first, document.getPageBitmapSource(3).use { it.getBitmap(Size(540, 764)) })
        document.close()
    }
}
