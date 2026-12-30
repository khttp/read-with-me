package com.example.musamer.ui.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.core.content.ContextCompat
import androidx.pdf.PdfPoint
import androidx.pdf.view.PdfView
import com.example.musamer.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A stroke in page coordinates, where both axes go from 0 to 1. */
internal class PageStroke(
    val id: String,
    val points: List<Offset>,
    val color: Int,
    val widthRatio: Float,
    val canErase: Boolean = false
) {
    val path: Path = Path().apply {
        points.forEachIndexed { index, point ->
            if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
        }
        // A path with a single point draws nothing, even with round caps.
        if (points.size == 1) lineTo(points[0].x + 0.0001f, points[0].y)
    }
}

internal data class DrawingTool(val eraser: Boolean, val color: Int, val widthRatio: Float)

/**
 * The AndroidX PDF viewer with Musamer's drawings and comment markers painted on its pages.
 *
 * Drawings are painted in the same pass as the page, so they cannot lag behind it while the
 * reader scrolls or zooms.
 */
@SuppressLint("ViewConstructor")
internal class ReaderPdfView(context: Context) : PdfView(context) {

    var onPageChanged: (Int) -> Unit = {}
    var onVisiblePagesChanged: (IntRange) -> Unit = {}
    var onZoomChanged: (Float) -> Unit = {}
    var onTap: () -> Unit = {}
    var onOpenComments: (Int) -> Unit = {}
    var onStrokeFinished: (Int, List<Offset>) -> Unit = { _, _ -> }
    var onErase: (Int, List<String>) -> Unit = { _, _ -> }

    /** The active drawing tool, or null while reading. */
    var drawingTool: DrawingTool? = null
        set(value) {
            if (field == value) return
            field = value
            cancelStroke()
        }
    var showAnnotations = true
        set(value) {
            field = value
            invalidate()
        }
    var markerColor = 0
    var markerIconColor = 0
    var eraserColor = 0

    private val strokes = mutableMapOf<Int, List<PageStroke>>()
    private val markers = mutableMapOf<Int, List<RectF>>()

    private var cachedDocument: CachedPdfDocument? = null
    private var opening: (() -> Unit)? = null
    private var pinnedPage: Int? = null
    private var reportedPage = -1
    private var reportedVisible = IntRange.EMPTY

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markerIcon = ContextCompat.getDrawable(context, R.drawable.ic_comment)?.mutate()
    private val pageMatrix = Matrix()
    private val scaledPath = Path()

    init {
        addOnViewportChangedListener(object : OnViewportChangedListener {
            override fun onViewportChanged(
                firstVisiblePage: Int,
                visiblePagesCount: Int,
                pageLocations: android.util.SparseArray<RectF>,
                zoomLevel: Float
            ) = reportViewport(firstVisiblePage, visiblePagesCount, pageLocations)
        })
    }

    // ---- Document, page and zoom ----

    /** Opens [document] at [page]. A [zoomPercent] of 100 fits the page to the screen's width. */
    fun open(document: CachedPdfDocument, page: Int, zoomPercent: Int) {
        if (cachedDocument === document) return
        cachedDocument = document
        pinnedPage = page
        reportedPage = page
        val start = {
            pdfDocument = document
            updateZoomLimits()
            zoom = (fitZoom() * zoomPercent / 100f).coerceIn(minZoom, maxZoom)
            showPage(page)
        }
        if (width > 0) start() else opening = start
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0) return
        updateZoomLimits()
        opening?.let { start ->
            opening = null
            post(start)
        }
    }

    fun goToPage(page: Int) {
        val document = cachedDocument ?: return
        val target = page.coerceIn(0, document.pageCount - 1)
        pinnedPage = target
        // Not opened yet: the opening step scrolls to its own page first.
        if (pdfDocument == null) post { if (pdfDocument != null) showPage(target) }
        else showPage(target)
        reportPage(target)
    }

    /**
     * Shows [page] at the current zoom. [scrollToPage] would reset the zoom to the page's width.
     * A page that fits is centered. A taller one starts at its top.
     */
    private fun showPage(page: Int) {
        val size = cachedDocument?.let { it.pageSize(page) ?: it.pageSize(0) } ?: return
        val middle = minOf(size.height.toFloat(), height / zoom) / 2f
        scrollToPosition(PdfPoint(page, size.width / 2f, middle))
    }

    val zoomPercent: Float get() = zoom / fitZoom() * 100f

    /** Zooms around the middle of the screen. */
    fun zoomToPercent(percent: Int) {
        if (pdfDocument == null || abs(percent - zoomPercent) < 1f) return
        val oldZoom = zoom
        val newZoom = (fitZoom() * percent / 100f).coerceIn(minZoom, maxZoom)
        val ratio = newZoom / oldZoom
        val x = ((scrollX + width / 2f) * ratio - width / 2f).roundToInt()
        val y = ((scrollY + height / 2f) * ratio - height / 2f).roundToInt()
        zoom = newZoom
        scrollTo(x, y)
        invalidate()
    }

    private fun fitZoom(): Float {
        val pageWidth = cachedDocument?.pageSize(0)?.width?.takeIf { it > 0 } ?: return 1f
        val available = width - paddingLeft - paddingRight
        return if (available > 0) available.toFloat() / pageWidth else 1f
    }

    private fun updateZoomLimits() {
        val fit = fitZoom()
        minZoom = (fit * MIN_ZOOM_PERCENT / 100f).coerceIn(LOWEST_ZOOM, HIGHEST_ZOOM)
        maxZoom = (fit * MAX_ZOOM_PERCENT / 100f).coerceIn(LOWEST_ZOOM, HIGHEST_ZOOM)
    }

    private fun reportViewport(
        firstPage: Int,
        count: Int,
        locations: android.util.SparseArray<RectF>
    ) {
        if (count <= 0 || pdfDocument == null) return
        val visible = firstPage until firstPage + count
        if (visible != reportedVisible) {
            reportedVisible = visible
            onVisiblePagesChanged(visible)
        }
        onZoomChanged(zoomPercent)
        // After a jump the target counts as the current page until the reader scrolls. Short
        // pages near the start or end of a book cannot always reach the middle of the screen.
        if (pinnedPage != null) return
        val middle = height / 2f
        val page = visible.minByOrNull { page ->
            val location = locations.get(page) ?: return@minByOrNull Float.MAX_VALUE
            when {
                middle < location.top -> location.top - middle
                middle > location.bottom -> middle - location.bottom
                else -> 0f
            }
        } ?: return
        reportPage(page)
    }

    private fun reportPage(page: Int) {
        if (page == reportedPage) return
        reportedPage = page
        onPageChanged(page)
    }

    // ---- Drawings and markers ----

    fun setStrokes(page: Int, pageStrokes: List<PageStroke>) {
        strokes[page] = pageStrokes
        if (savingStroke?.first == page) savingStroke = null
        invalidate()
    }

    fun setMarkers(page: Int, positions: List<RectF>) {
        markers[page] = positions
        invalidate()
    }

    fun discardUnsavedStroke() {
        savingStroke = null
        invalidate()
    }

    /** The page's rectangle in view coordinates. */
    private fun pageRect(page: Int): RectF? {
        val size = cachedDocument?.pageSize(page) ?: return null
        val corner = pdfToViewPoint(PdfPoint(page, 0f, 0f)) ?: return null
        return RectF(
            corner.x, corner.y,
            corner.x + size.width * zoom, corner.y + size.height * zoom
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pdfDocument == null) return
        for (page in firstVisiblePage until firstVisiblePage + visiblePagesCount) {
            val rect = pageRect(page) ?: continue
            // The canvas is already moved by the scroll position.
            rect.offset(scrollX.toFloat(), scrollY.toFloat())
            canvas.save()
            canvas.clipRect(rect)
            if (showAnnotations) strokes[page]?.forEach { drawStroke(canvas, rect, it) }
            savingStroke?.takeIf { it.first == page }?.let { drawStroke(canvas, rect, it.second) }
            if (page == strokePage) drawActiveStroke(canvas, rect)
            canvas.restore()
            if (showAnnotations && drawingTool == null) {
                markers[page]?.forEach { drawMarker(canvas, markerRect(rect, it)) }
            }
        }
    }

    private fun drawStroke(canvas: Canvas, page: RectF, stroke: PageStroke) {
        pageMatrix.setScale(page.width(), page.height())
        pageMatrix.postTranslate(page.left, page.top)
        stroke.path.transform(pageMatrix, scaledPath)
        strokePaint.color = stroke.color
        strokePaint.strokeWidth = (page.width() * stroke.widthRatio).coerceAtLeast(2f)
        canvas.drawPath(scaledPath, strokePaint)
    }

    private fun drawActiveStroke(canvas: Canvas, page: RectF) {
        val tool = drawingTool ?: return
        val last = strokePoints.lastOrNull() ?: return
        if (tool.eraser) {
            strokePaint.color = eraserColor
            strokePaint.strokeWidth = 2f
            canvas.drawCircle(
                page.left + last.x * page.width(),
                page.top + last.y * page.height(),
                page.width() * ERASER_RADIUS_RATIO,
                strokePaint
            )
        } else {
            drawStroke(canvas, page, PageStroke("", strokePoints, tool.color, tool.widthRatio))
        }
    }

    /** Beside the start of the quote, but always inside the page. */
    private fun markerRect(page: RectF, quote: RectF): RectF {
        val size = MARKER_SIZE_DP * density
        val left = (page.left + quote.left * zoom - size).coerceAtLeast(page.left)
        val top = page.top + quote.top * zoom
        return RectF(left, top, left + size, top + size)
    }

    private fun drawMarker(canvas: Canvas, rect: RectF) {
        markerPaint.color = markerColor
        canvas.drawCircle(rect.centerX(), rect.centerY(), rect.width() / 2f, markerPaint)
        val inset = (rect.width() * 0.24f).roundToInt()
        markerIcon?.apply {
            setTint(markerIconColor)
            setBounds(
                rect.left.roundToInt() + inset, rect.top.roundToInt() + inset,
                rect.right.roundToInt() - inset, rect.bottom.roundToInt() - inset
            )
            draw(canvas)
        }
    }

    private fun markedPageAt(x: Float, y: Float): Int? {
        if (!showAnnotations) return null
        return (firstVisiblePage until firstVisiblePage + visiblePagesCount).firstOrNull { page ->
            val rect = pageRect(page) ?: return@firstOrNull false
            markers[page].orEmpty().any { quote ->
                markerRect(rect, quote).apply { inset(-8 * density, -8 * density) }.contains(x, y)
            }
        }
    }

    // ---- Touch ----

    private var hadSelectionOnDown = false
    private val tapDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                hadSelectionOnDown = currentSelection != null
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val page = markedPageAt(e.x, e.y)
                when {
                    page != null -> onOpenComments(page)
                    // The first tap only clears the selected text.
                    !hadSelectionOnDown -> onTap()
                }
                return true
            }
        }
    )

    private var strokeDown: MotionEvent? = null
    private var strokePage = -1
    private var strokePoints = emptyList<Offset>()
    private var strokeMoved = false
    private var passToViewer = false
    private var savingStroke: Pair<Int, PageStroke>? = null
    private val erasedIds = mutableSetOf<String>()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (event == null) return super.onTouchEvent(null)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val pinned = pinnedPage
            if (pinned != null &&
                pinned in firstVisiblePage until firstVisiblePage + visiblePagesCount
            ) {
                pinnedPage = null
            }
        }
        val tool = drawingTool
        if (tool == null) {
            tapDetector.onTouchEvent(event)
            return super.onTouchEvent(event)
        }
        return draw(event, tool)
    }

    /** One finger draws. A second finger ends the stroke and moves or zooms the page instead. */
    private fun draw(event: MotionEvent, tool: DrawingTool): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                cancelStroke()
                strokeDown = MotionEvent.obtain(event)
                strokePage = (firstVisiblePage until firstVisiblePage + visiblePagesCount)
                    .firstOrNull { pageRect(it)?.contains(event.x, event.y) == true } ?: -1
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val down = strokeDown
                if (!passToViewer && down != null) {
                    clearActiveStroke()
                    passToViewer = true
                    super.onTouchEvent(down)
                }
                super.onTouchEvent(event)
            }

            MotionEvent.ACTION_MOVE -> if (passToViewer) super.onTouchEvent(event) else {
                val down = strokeDown ?: return true
                if (!strokeMoved &&
                    hypot(event.x - down.x, event.y - down.y) > touchSlop
                ) {
                    strokeMoved = true
                    addPoint(down.x, down.y, tool)
                }
                if (strokeMoved) {
                    for (index in 0 until event.historySize) {
                        addPoint(event.getHistoricalX(index), event.getHistoricalY(index), tool)
                    }
                    addPoint(event.x, event.y, tool)
                    invalidate()
                }
            }

            MotionEvent.ACTION_UP -> {
                if (passToViewer) super.onTouchEvent(event)
                else if (!strokeMoved) onTap()
                else if (!tool.eraser && strokePage >= 0 && strokePoints.isNotEmpty()) {
                    // Stays visible until the saved stroke arrives.
                    savingStroke = strokePage to
                        PageStroke("", strokePoints, tool.color, tool.widthRatio)
                    onStrokeFinished(strokePage, strokePoints)
                }
                cancelStroke()
            }

            else -> {
                if (passToViewer) super.onTouchEvent(event)
                if (event.actionMasked == MotionEvent.ACTION_CANCEL) cancelStroke()
            }
        }
        return true
    }

    private fun addPoint(x: Float, y: Float, tool: DrawingTool) {
        val rect = pageRect(strokePage.takeIf { it >= 0 } ?: return) ?: return
        val point = Offset(
            ((x - rect.left) / rect.width()).coerceIn(0f, 1f),
            ((y - rect.top) / rect.height()).coerceIn(0f, 1f)
        )
        strokePoints = if (tool.eraser) listOf(point) else strokePoints + point
        if (tool.eraser) eraseAt(rect, point)
    }

    private fun eraseAt(page: RectF, point: Offset) {
        val hits = strokes[strokePage].orEmpty().filter { stroke ->
            stroke.canErase && stroke.id !in erasedIds && isNearStroke(
                position = Offset(point.x * page.width(), point.y * page.height()),
                normalizedPoints = stroke.points,
                canvasWidth = page.width(),
                canvasHeight = page.height(),
                eraserRadiusPx = page.width() * ERASER_RADIUS_RATIO,
                strokeWidthRatio = stroke.widthRatio
            )
        }.map(PageStroke::id)
        if (hits.isEmpty()) return
        erasedIds += hits
        onErase(strokePage, hits)
    }

    private fun clearActiveStroke() {
        strokePage = -1
        strokePoints = emptyList()
        strokeMoved = false
        invalidate()
    }

    private fun cancelStroke() {
        clearActiveStroke()
        strokeDown?.recycle()
        strokeDown = null
        passToViewer = false
        erasedIds.clear()
    }

    private companion object {
        const val MARKER_SIZE_DP = 28
        // The viewer accepts zoom levels in this range only.
        const val LOWEST_ZOOM = 0.5f
        const val HIGHEST_ZOOM = 25f
    }
}

internal const val MIN_ZOOM_PERCENT = 50
internal const val MAX_ZOOM_PERCENT = 500
