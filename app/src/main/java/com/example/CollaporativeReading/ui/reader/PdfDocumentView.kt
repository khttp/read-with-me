package com.example.CollaporativeReading.ui.reader

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.CollaporativeReading.R
import com.example.CollaporativeReading.data.local.FreehandStrokeEntity
import com.example.CollaporativeReading.data.local.ReaderDatabase
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private data class ZoomAnchor(
    val pageIndex: Int,
    val normalizedX: Float,
    val normalizedY: Float,
    val targetScreenX: Float,
    val targetScreenY: Float
)

@Composable
internal fun PdfDocument(
    database: ReaderDatabase,
    bookId: String,
    uri: Uri,
    requestedPage: Int,
    pageRequestId: Int,
    zoom: Int,
    controlsVisible: Boolean,
    drawingMode: Boolean,
    highlighterMode: Boolean,
    eraserMode: Boolean,
    penColor: Int,
    highlightColor: Int,
    modifier: Modifier,
    onCommentOnText: (Int, String) -> Unit,
    onOpenTextComment: (Int) -> Unit,
    onZoomTo: (Float) -> Unit,
    onScreenTap: () -> Unit,
    onPageCount: (Int) -> Unit,
    onPageChanged: (Int) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val session = remember(uri) { PdfDocumentSession(context, uri) }
    DisposableEffect(session) {
        onDispose { session.close() }
    }
    var pageCount by remember(uri) { mutableIntStateOf(0) }
    var errorMessage by remember(uri) { mutableStateOf<String?>(null) }
    var selectedQuote by remember(uri) { mutableStateOf<String?>(null) }
    var selectedQuotePage by remember(uri) { mutableIntStateOf(-1) }
    var clearSelection by remember(uri) { mutableStateOf<(() -> Unit)?>(null) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = requestedPage)
    val horizontalScroll = remember(uri) { ScrollState(0) }
    val pageAspectRatios = remember(uri) { mutableStateMapOf<Int, Float>() }
    val horizontalPaddingPx = with(density) { 12.dp.toPx() }
    val verticalPaddingPx = with(density) { 16.dp.toPx() }
    var containerWidthPx by remember(uri) { mutableFloatStateOf(0f) }
    var containerHeightPx by remember(uri) { mutableFloatStateOf(0f) }
    var effectiveZoom by remember(uri) { mutableFloatStateOf(zoom.toFloat()) }
    var isPinching by remember(uri) { mutableStateOf(false) }
    var zoomAnchor by remember(uri) { mutableStateOf<ZoomAnchor?>(null) }
    var zoomApplyToken by remember(uri) { mutableIntStateOf(0) }
    var lastReportedZoomInt by remember(uri) { mutableIntStateOf(zoom) }

    fun captureZoomAnchor(screenX: Float, screenY: Float): ZoomAnchor? {
        val viewportWidthPx = (containerWidthPx - 2f * horizontalPaddingPx).coerceAtLeast(1f)
        val singlePageHeightPx = (containerHeightPx - 2f * verticalPaddingPx).coerceAtLeast(0f)
        val layoutInfo = listState.layoutInfo
        val visibleItems = layoutInfo.visibleItemsInfo
        if (visibleItems.isEmpty()) return null

        val anchorItem = visibleItems.minByOrNull { item ->
            val top = item.offset - layoutInfo.viewportStartOffset
            val bottom = top + item.size
            when {
                screenY < top -> top - screenY
                screenY > bottom -> screenY - bottom
                else -> 0f
            }
        } ?: return null

        val pageWidthPx = viewportWidthPx * (effectiveZoom / 100f)
        val sideInsetPx = ((viewportWidthPx - pageWidthPx) / 2f).coerceAtLeast(0f)
        val localX = screenX - horizontalPaddingPx
        val normalizedX = ((localX - sideInsetPx + horizontalScroll.value) / pageWidthPx)
            .coerceIn(0f, 1f)

        val itemTopOnScreen = anchorItem.offset - layoutInfo.viewportStartOffset
        val aspectRatio = pageAspectRatios[anchorItem.index]
        val renderedPageHeight = if (aspectRatio != null) {
            pageWidthPx * aspectRatio
        } else {
            anchorItem.size.toFloat()
        }
        val pageTopInItem = if (pageCount == 1 && renderedPageHeight < singlePageHeightPx) {
            (singlePageHeightPx - renderedPageHeight) / 2f
        } else {
            0f
        }
        val normalizedY = ((screenY - (itemTopOnScreen + pageTopInItem)) / renderedPageHeight.coerceAtLeast(1f))
            .coerceIn(0f, 1f)

        return ZoomAnchor(
            pageIndex = anchorItem.index,
            normalizedX = normalizedX,
            normalizedY = normalizedY,
            targetScreenX = screenX,
            targetScreenY = screenY
        )
    }

    // Handle external zoom changes (toolbar zoom buttons) around the viewport center.
    LaunchedEffect(zoom) {
        if (!isPinching && zoom != lastReportedZoomInt) {
            lastReportedZoomInt = zoom
            if (containerWidthPx > 0f && containerHeightPx > 0f && pageCount > 0) {
                zoomAnchor = captureZoomAnchor(containerWidthPx / 2f, containerHeightPx / 2f)
                effectiveZoom = zoom.toFloat()
                zoomApplyToken += 1
            } else {
                effectiveZoom = zoom.toFloat()
            }
        }
    }

    // Keep the touched point anchored after Compose lays out the new zoom level.
    LaunchedEffect(uri) {
        var lastAppliedToken = 0
        snapshotFlow { zoomApplyToken }
            .distinctUntilChanged()
            .conflate()
            .collect { token ->
                if (token <= 0 || token == lastAppliedToken) return@collect
                val latestToken = zoomApplyToken
                val anchor = zoomAnchor ?: return@collect
                val currentScale = effectiveZoom
                val viewportWidthPx = (containerWidthPx - 2f * horizontalPaddingPx).coerceAtLeast(1f)
                val singlePageHeightPx = (containerHeightPx - 2f * verticalPaddingPx).coerceAtLeast(0f)
                val pageWidthPx = viewportWidthPx * (currentScale / 100f)
                val sideInsetPx = ((viewportWidthPx - pageWidthPx) / 2f).coerceAtLeast(0f)
                val maxScrollX = (pageWidthPx - viewportWidthPx).coerceAtLeast(0f)
                val aspectRatio = pageAspectRatios[anchor.pageIndex]
                val expectedRenderedHeight = aspectRatio?.let { pageWidthPx * it }
                val expectedItemHeight = expectedRenderedHeight?.let { rendered ->
                    if (pageCount == 1) maxOf(singlePageHeightPx, rendered) else rendered
                }

                // Wait until horizontalScroll.maxValue and the anchor item reflect the new zoom layout.
                withTimeoutOrNull(48L) {
                    snapshotFlow {
                        val maxMatches = abs(horizontalScroll.maxValue - maxScrollX) <= 3f
                        val itemSize = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == anchor.pageIndex }?.size
                        val heightMatches = expectedItemHeight == null || itemSize == null ||
                            abs(itemSize - expectedItemHeight) <= 3f
                        maxMatches && heightMatches
                    }.first { it }
                }

                val targetLocalX = anchor.targetScreenX - horizontalPaddingPx
                val targetScrollX = (sideInsetPx + anchor.normalizedX * pageWidthPx - targetLocalX)
                    .coerceIn(0f, maxScrollX)
                val deltaX = targetScrollX - horizontalScroll.value
                if (abs(deltaX) > 0.5f) {
                    horizontalScroll.dispatchRawDelta(deltaX)
                }

                val layoutInfo = listState.layoutInfo
                val anchorItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == anchor.pageIndex }
                if (anchorItem != null) {
                    val itemTopOnScreen = anchorItem.offset - layoutInfo.viewportStartOffset
                    val renderedPageHeight = expectedRenderedHeight ?: anchorItem.size.toFloat()
                    val pageTopInItem = if (pageCount == 1 && renderedPageHeight < singlePageHeightPx) {
                        (singlePageHeightPx - renderedPageHeight) / 2f
                    } else {
                        0f
                    }
                    val currentAnchorY = itemTopOnScreen + pageTopInItem + anchor.normalizedY * renderedPageHeight
                    val deltaY = currentAnchorY - anchor.targetScreenY
                    if (abs(deltaY) > 0.5f) {
                        listState.dispatchRawDelta(deltaY)
                    }
                }
                lastAppliedToken = latestToken
            }
    }

    val tapModifier = modifier.pointerInput(onScreenTap) {
        awaitEachGesture {
            val down = awaitFirstDown(
                pass = PointerEventPass.Initial,
                requireUnconsumed = false
            )
            var isTap = true
            var sawMultiplePointers = false
            var isReleased = false
            while (!isReleased) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1) sawMultiplePointers = true
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val deltaX = (change.position.x - down.position.x).toDouble()
                val deltaY = (change.position.y - down.position.y).toDouble()
                if (hypot(deltaX, deltaY).toFloat() > viewConfiguration.touchSlop) isTap = false
                if (!change.pressed) {
                    val duration = change.uptimeMillis - down.uptimeMillis
                    if (isTap && !sawMultiplePointers && duration < viewConfiguration.longPressTimeoutMillis) {
                        onScreenTap()
                    }
                    isReleased = true
                }
            }
        }
    }
    val currentOnZoomTo by rememberUpdatedState(onZoomTo)
    val touchModifier = tapModifier.pointerInput(uri) {
        awaitEachGesture {
            var previousSpan = 0f
            var previousCentroidY: Float? = null
            var gestureStartSpan = 0f
            var gestureStartCentroidY = 0f
            var gestureMode = 0 // 0 = not decided, 1 = pinch zoom, 2 = two-finger scroll
            var pinchZoom = effectiveZoom
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressedPointers = event.changes.filter { it.pressed }
                if (pressedPointers.size >= 2) {
                    val first = pressedPointers[0].position
                    val second = pressedPointers[1].position
                    val deltaX = (first.x - second.x).toDouble()
                    val deltaY = (first.y - second.y).toDouble()
                    val span = hypot(deltaX, deltaY).toFloat()
                    val centroidX = pressedPointers.map { it.position.x }.average().toFloat()
                    val centroidY = pressedPointers.map { it.position.y }.average().toFloat()
                    if (previousSpan == 0f) {
                        gestureStartSpan = span
                        gestureStartCentroidY = centroidY
                        pinchZoom = effectiveZoom
                    } else if (span > 0f) {
                        if (gestureMode == 0) {
                            val spanMovement = abs(span - gestureStartSpan)
                            val verticalMovement = abs(centroidY - gestureStartCentroidY)
                            if (maxOf(spanMovement, verticalMovement) > viewConfiguration.touchSlop) {
                                gestureMode = if (spanMovement > verticalMovement) 1 else 2
                                if (gestureMode == 1) {
                                    isPinching = true
                                    zoomAnchor = captureZoomAnchor(centroidX, centroidY)
                                }
                            }
                        }
                        if (gestureMode == 1) {
                            pinchZoom = (pinchZoom * span / previousSpan).coerceIn(50f, 250f)
                            effectiveZoom = pinchZoom
                            zoomAnchor = zoomAnchor?.copy(
                                targetScreenX = centroidX,
                                targetScreenY = centroidY
                            ) ?: captureZoomAnchor(centroidX, centroidY)
                            zoomApplyToken += 1
                            val roundedZoom = pinchZoom.roundToInt().coerceIn(50, 250)
                            if (roundedZoom != lastReportedZoomInt) {
                                lastReportedZoomInt = roundedZoom
                                currentOnZoomTo(pinchZoom)
                            }
                        } else if (gestureMode == 2) {
                            previousCentroidY?.let { previousY ->
                                listState.dispatchRawDelta(-(centroidY - previousY))
                            }
                        }
                    }
                    previousSpan = span
                    previousCentroidY = centroidY
                    pressedPointers.forEach { it.consume() }
                } else {
                    if (isPinching) {
                        isPinching = false
                        val finalRounded = effectiveZoom.roundToInt().coerceIn(50, 250)
                        lastReportedZoomInt = finalRounded
                        currentOnZoomTo(effectiveZoom)
                    }
                    previousSpan = 0f
                    previousCentroidY = null
                    gestureMode = 0
                }
            } while (event.changes.any { it.pressed })
            if (isPinching) {
                isPinching = false
                val finalRounded = effectiveZoom.roundToInt().coerceIn(50, 250)
                lastReportedZoomInt = finalRounded
                currentOnZoomTo(effectiveZoom)
            }
        }
    }

    LaunchedEffect(session) {
        try {
            pageCount = session.getPageCount()
            if (pageCount <= 0) error("This PDF has no pages")
            onPageCount(pageCount)
        } catch (exception: Exception) {
            errorMessage = exception.message ?: "Could not open this PDF"
        }
    }

    LaunchedEffect(requestedPage, pageRequestId, pageCount) {
        if (pageCount > 0) {
            listState.animateScrollToItem(requestedPage.coerceIn(0, pageCount - 1))
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { onPageChanged(it.coerceAtLeast(0)) }
    }

    when {
        errorMessage != null -> Box(touchModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(errorMessage!!, color = MaterialTheme.colorScheme.error)
        }
        pageCount == 0 -> Box(touchModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        else -> BoxWithConstraints(
            Modifier.fillMaxSize().onSizeChanged { size ->
                containerWidthPx = size.width.toFloat()
                containerHeightPx = size.height.toFloat()
            }
        ) {
            val singlePageHeight = (maxHeight - 32.dp).coerceAtLeast(0.dp)
            val targetWidthPx = with(density) {
                (maxWidth - 24.dp).toPx().toInt()
                    .coerceIn(1, PdfDocumentSession.MAX_RENDER_WIDTH_PX)
            }
            LaunchedEffect(session, pageCount, targetWidthPx) {
                snapshotFlow { listState.firstVisibleItemIndex }
                    .distinctUntilChanged()
                    .collectLatest { index ->
                        delay(120)
                        for (neighbor in listOf(index + 1, index - 1)) {
                            if (neighbor in 0 until pageCount &&
                                (session.getCachedBitmap(neighbor, targetWidthPx) == null ||
                                    session.getCachedText(neighbor) == null)
                            ) {
                                runCatching { session.renderPage(neighbor, targetWidthPx) }
                            }
                        }
                    }
            }
            LazyColumn(
                state = listState,
                modifier = touchModifier.fillMaxSize(),
                userScrollEnabled = !drawingMode,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(count = pageCount, key = { it }) { index ->
                    val pageModifier = if (pageCount == 1) {
                        Modifier.fillMaxWidth().heightIn(min = singlePageHeight)
                    } else Modifier.fillMaxWidth()
                    Box(
                        modifier = pageModifier,
                        contentAlignment = if (pageCount == 1) Alignment.Center else Alignment.TopCenter
                    ) {
                        PdfPage(
                            database = database,
                            bookId = bookId,
                            uri = uri,
                            pageNumber = index,
                            targetWidth = targetWidthPx,
                            zoom = effectiveZoom,
                            horizontalScroll = horizontalScroll,
                            drawingMode = drawingMode,
                            highlighterMode = highlighterMode,
                            eraserMode = eraserMode,
                            penColor = penColor,
                            highlightColor = highlightColor,
                            session = session,
                            onPageAspectRatio = { ratio -> pageAspectRatios[index] = ratio },
                            onOpenTextComment = { onOpenTextComment(index) },
                            onSelectionChanged = { quote, clear ->
                                if (quote != null) {
                                    selectedQuote = quote
                                    selectedQuotePage = index
                                    clearSelection = clear
                                } else if (selectedQuotePage == index) {
                                    selectedQuote = null
                                    selectedQuotePage = -1
                                    clearSelection = null
                                }
                            }
                        )
                    }
                }
            }
            if (!drawingMode && pageCount > 1) {
                PdfPageScrubber(
                    listState = listState,
                    pageCount = pageCount,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)
                )
            }
            if (!drawingMode && !selectedQuote.isNullOrBlank()) {
                FilledTonalButton(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(
                        start = 16.dp,
                        top = 16.dp,
                        end = 16.dp,
                        bottom = if (controlsVisible) 88.dp else 20.dp
                    ),
                    shape = CircleShape,
                    onClick = {
                        selectedQuote?.let { quote ->
                            onCommentOnText(selectedQuotePage, quote)
                        }
                        clearSelection?.invoke()
                        selectedQuote = null
                        selectedQuotePage = -1
                        clearSelection = null
                    }
                ) {
                    Icon(
                        painterResource(R.drawable.ic_comment),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Comment on selection")
                }
            }
        }
    }
}

@Composable
private fun PdfPageScrubber(
    listState: androidx.compose.foundation.lazy.LazyListState,
    pageCount: Int,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentPage = listState.firstVisibleItemIndex.coerceIn(0, pageCount - 1)
    val progress = currentPage.toFloat() / (pageCount - 1)
    val thumbHeight = 32.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight(0.82f)
            .width(32.dp)
            .pointerInput(pageCount) {
                val maxTravelPx = (size.height - with(density) { thumbHeight.toPx() })
                    .coerceAtLeast(1f)
                var lastRequestedPage = -1
                fun seekTo(y: Float) {
                    val targetPage = (
                        ((y - with(density) { thumbHeight.toPx() } / 2f) / maxTravelPx)
                            .coerceIn(0f, 1f) * (pageCount - 1)
                        ).roundToInt()
                    if (targetPage != lastRequestedPage) {
                        lastRequestedPage = targetPage
                        scope.launch { listState.scrollToItem(targetPage) }
                    }
                }

                detectDragGestures(
                    onDragStart = { seekTo(it.y) },
                    onDragEnd = { lastRequestedPage = -1 },
                    onDragCancel = { lastRequestedPage = -1 }
                ) { change, _ ->
                    change.consume()
                    seekTo(change.position.y)
                }
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
                    CircleShape
                )
        )
        Box(
            Modifier
                .offset {
                    IntOffset(
                        x = 0,
                        y = (with(density) { (maxHeight - thumbHeight).roundToPx() }
                            .coerceAtLeast(0) * progress).roundToInt()
                    )
                }
                .size(width = 8.dp, height = thumbHeight)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
        )
    }
}

@Composable
private fun PdfPage(
    database: ReaderDatabase,
    bookId: String,
    uri: Uri,
    pageNumber: Int,
    targetWidth: Int,
    zoom: Float,
    horizontalScroll: ScrollState,
    drawingMode: Boolean,
    highlighterMode: Boolean,
    eraserMode: Boolean,
    penColor: Int,
    highlightColor: Int,
    session: PdfDocumentSession,
    onPageAspectRatio: (Float) -> Unit,
    onOpenTextComment: () -> Unit,
    onSelectionChanged: (String?, () -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    val initialCached = remember(session, pageNumber, targetWidth) {
        session.getCachedPage(pageNumber, targetWidth)
    }
    var bitmap by remember(session, pageNumber, targetWidth) { mutableStateOf(initialCached?.bitmap) }
    var selectableLines by remember(session, pageNumber) {
        mutableStateOf(initialCached?.textLines ?: session.getCachedText(pageNumber).orEmpty())
    }
    var errorMessage by remember(session, pageNumber) { mutableStateOf<String?>(null) }
    var loading by remember(session, pageNumber, targetWidth) {
        mutableStateOf(initialCached == null)
    }
    var activeStroke by remember(bookId, pageNumber) { mutableStateOf(emptyList<Offset>()) }
    val strokesFlow = remember(database, bookId, pageNumber) {
        database.readerDao().observeFreehandStrokes(bookId, pageNumber)
    }
    val savedStrokes by strokesFlow.collectAsState(initial = emptyList())
    val currentSavedStrokes by rememberUpdatedState(savedStrokes)
    val pageCommentsFlow = remember(database, uri, pageNumber) {
        database.readerDao().observePageComments(uri.toString(), pageNumber)
    }
    val pageComments by pageCommentsFlow.collectAsState(initial = emptyList())
    val selectionState = rememberSelectionState()
    val eraserCursorColor = MaterialTheme.colorScheme.primary
    val selectedQuote = selectionState.selectedTexts.joinToString(" ") { it.text }.trim()
    val currentOnSelectionChanged by rememberUpdatedState(onSelectionChanged)

    LaunchedEffect(selectedQuote, drawingMode) {
        currentOnSelectionChanged(
            selectedQuote.takeIf { it.isNotBlank() && !drawingMode },
            selectionState::clear
        )
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val pageWidth = maxWidth * (zoom / 100f)
        val sideInset = ((maxWidth - pageWidth) / 2).coerceAtLeast(0.dp)
        LaunchedEffect(session, pageNumber, targetWidth) {
            val cachedBitmap = session.getCachedBitmap(pageNumber, targetWidth)
            val cachedText = session.getCachedText(pageNumber)
            if (cachedBitmap != null && cachedText != null) {
                bitmap = cachedBitmap
                selectableLines = cachedText
                onPageAspectRatio(cachedBitmap.height.toFloat() / cachedBitmap.width.toFloat())
                loading = false
                return@LaunchedEffect
            }
            if (cachedBitmap != null) {
                bitmap = cachedBitmap
                onPageAspectRatio(cachedBitmap.height.toFloat() / cachedBitmap.width.toFloat())
                loading = false
            }
            try {
                val rendered = session.renderPage(pageNumber, targetWidth)
                bitmap = rendered.bitmap
                selectableLines = rendered.textLines
                onPageAspectRatio(rendered.bitmap.height.toFloat() / rendered.bitmap.width.toFloat())
            } catch (exception: Exception) {
                if (bitmap == null) {
                    errorMessage = exception.message ?: "Could not render this page"
                }
            } finally {
                loading = false
            }
        }

        when {
            bitmap != null -> Row(
                Modifier.horizontalScroll(horizontalScroll, enabled = !drawingMode)
            ) {
                if (sideInset > 0.dp) Spacer(Modifier.width(sideInset))
                BoxWithConstraints(
                    modifier = Modifier
                        .width(pageWidth)
                        .aspectRatio(bitmap!!.width.toFloat() / bitmap!!.height.toFloat())
                        .shadow(2.dp, shape = RectangleShape)
                ) {
                    Image(
                        bitmap = bitmap!!.asImageBitmap(),
                        contentDescription = "PDF page ${pageNumber + 1}",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                    val drawingModifier = if (drawingMode) {
                        Modifier.fillMaxSize().pointerInput(
                            bookId, pageNumber, drawingMode, highlighterMode, eraserMode,
                            penColor, highlightColor
                        ) {
                            val canvasWidth = size.width
                            val canvasHeight = size.height
                            val erasedStrokeIds = mutableSetOf<String>()
                            fun eraseAt(position: Offset) {
                                activeStroke = listOf(position.toNormalized(canvasWidth, canvasHeight))
                                val hitIds = currentSavedStrokes.asSequence()
                                    .filter { it.undoneAt == null && it.id !in erasedStrokeIds }
                                    .filter { stroke ->
                                        isNearStroke(
                                            position = position,
                                            normalizedPoints = decodePoints(stroke.points),
                                            canvasWidth = canvasWidth.toFloat(),
                                            canvasHeight = canvasHeight.toFloat(),
                                            eraserRadiusPx = canvasWidth * ERASER_RADIUS_RATIO,
                                            strokeWidthRatio = stroke.strokeWidthRatio
                                        )
                                    }
                                    .map { it.id }
                                    .toList()
                                if (hitIds.isNotEmpty()) {
                                    erasedStrokeIds.addAll(hitIds)
                                    scope.launch {
                                        database.readerDao().eraseFreehandStrokes(hitIds)
                                    }
                                }
                            }
                            detectDragGestures(
                                onDragStart = { position ->
                                    if (eraserMode) eraseAt(position)
                                    else activeStroke = listOf(position.toNormalized(size.width, size.height))
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (eraserMode) eraseAt(change.position)
                                    else activeStroke = activeStroke + change.position.toNormalized(
                                        size.width, size.height
                                    )
                                },
                                onDragEnd = {
                                    val points = activeStroke
                                    activeStroke = emptyList()
                                    if (!eraserMode && points.isNotEmpty()) {
                                        scope.launch {
                                            database.readerDao().addFreehandStroke(
                                                FreehandStrokeEntity(
                                                    id = UUID.randomUUID().toString(),
                                                    bookId = bookId,
                                                    pageNumber = pageNumber,
                                                    points = encodePoints(points),
                                                    strokeColor = if (highlighterMode) highlightColor
                                                    else penColor,
                                                    strokeWidthRatio = if (highlighterMode) HIGHLIGHT_STROKE_WIDTH_RATIO
                                                    else FREEHAND_STROKE_WIDTH_RATIO
                                                )
                                            )
                                        }
                                    }
                                },
                                onDragCancel = { activeStroke = emptyList() }
                            )
                        }
                    } else {
                        Modifier.fillMaxSize()
                    }
                    Canvas(modifier = drawingModifier) {
                        savedStrokes.filter { it.undoneAt == null }.forEach { stroke ->
                            drawFreehandStroke(
                                points = decodePoints(stroke.points),
                                color = stroke.strokeColor,
                                widthRatio = stroke.strokeWidthRatio
                            )
                        }
                        if (eraserMode) {
                            activeStroke.forEach { point ->
                                drawCircle(
                                    color = eraserCursorColor,
                                    radius = size.width * ERASER_RADIUS_RATIO,
                                    center = Offset(point.x * size.width, point.y * size.height),
                                    style = Stroke(width = 2f)
                                )
                            }
                        } else {
                            drawFreehandStroke(
                                points = activeStroke,
                                color = if (highlighterMode) highlightColor else penColor,
                                widthRatio = if (highlighterMode) HIGHLIGHT_STROKE_WIDTH_RATIO
                                else FREEHAND_STROKE_WIDTH_RATIO
                            )
                        }
                    }
                    if (!drawingMode && selectableLines.isNotEmpty()) {
                        SelectionContainer(state = selectionState) {
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                selectableLines.forEach { line ->
                                    val left = line.left.coerceIn(0f, 1f)
                                    val top = line.top.coerceIn(0f, 1f)
                                    val right = line.right.coerceIn(left, 1f)
                                    val textHeight = (maxHeight * line.lineHeight).coerceAtLeast(4.dp)
                                    Text(
                                        text = line.text,
                                        color = Color.Transparent,
                                        fontSize = (textHeight.value * 0.78f).coerceAtLeast(6f).sp,
                                        lineHeight = textHeight.value.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .offset(x = maxWidth * left, y = maxHeight * top)
                                            .width((maxWidth * (right - left)).coerceAtLeast(2.dp))
                                    )
                                }
                            }
                        }
                    }
                    if (!drawingMode && selectableLines.isNotEmpty()) {
                        pageComments.forEach { comment ->
                            val quoteStart = comment.anchorText
                                ?.normalizedForMatching()
                                ?.takeIf { it.length >= 4 }
                                ?: return@forEach
                            val matchingLine = selectableLines.firstOrNull { line ->
                                val normalizedLine = line.text.normalizedForMatching()
                                val prefixLength = minOf(18, quoteStart.length, normalizedLine.length)
                                prefixLength >= 4 && normalizedLine.contains(quoteStart.take(prefixLength))
                            } ?: return@forEach
                            IconButton(
                                onClick = onOpenTextComment,
                                modifier = Modifier
                                    .offset(
                                        x = (maxWidth * matchingLine.left - 34.dp).coerceAtLeast(0.dp),
                                        y = maxHeight * matchingLine.top
                                    )
                                    .size(32.dp)
                                    .background(
                                        MaterialTheme.colorScheme.tertiaryContainer,
                                        CircleShape
                                    )
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_comment),
                                    contentDescription = "Open comment on ${comment.anchorText}",
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }
                if (sideInset > 0.dp) Spacer(Modifier.width(sideInset))
            }
            loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> Text(
                text = errorMessage ?: "Could not render this page",
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

private fun String.normalizedForMatching(): String =
    lowercase().filter { it.isLetterOrDigit() }
