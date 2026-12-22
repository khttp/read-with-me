package com.example.musamer.ui.reader

import android.net.Uri
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.musamer.R
import com.example.musamer.domain.repository.AnnotationRepository
import com.example.musamer.domain.repository.CommentRepository
import com.example.musamer.domain.repository.SharedRoomAnnotationsRepository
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
    annotationRepository: AnnotationRepository,
    commentRepository: CommentRepository,
    sharedAnnotationRepository: SharedRoomAnnotationsRepository?,
    sharedBookId: String?,
    bookId: String,
    uri: Uri,
    commentDocumentUri: String,
    requestedPage: Int,
    pageRequestId: Int,
    zoom: Int,
    controlsVisible: Boolean,
    drawingMode: Boolean,
    showAnnotations: Boolean,
    highlighterMode: Boolean,
    eraserMode: Boolean,
    penColor: Int,
    highlightColor: Int,
    modifier: Modifier,
    onCommentOnText: ((Int, String) -> Unit)?,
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
            val top = item.offset.toFloat()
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

        val itemTopOnScreen = anchorItem.offset.toFloat()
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
        snapshotFlow { zoomApplyToken }
            .distinctUntilChanged()
            .conflate()
            .collect { token ->
                if (token <= 0) return@collect
                val pendingAnchor = zoomAnchor ?: return@collect
                val viewportWidthPx = (containerWidthPx - 2f * horizontalPaddingPx).coerceAtLeast(1f)
                val singlePageHeightPx = (containerHeightPx - 2f * verticalPaddingPx).coerceAtLeast(0f)

                // Avoid applying scroll corrections against measurements from the previous zoom.
                withTimeoutOrNull(250L) {
                    snapshotFlow {
                        val pageWidthPx = viewportWidthPx * (effectiveZoom / 100f)
                        val maxScrollX = (pageWidthPx - viewportWidthPx).coerceAtLeast(0f)
                        val expectedRenderedHeight = pageAspectRatios[pendingAnchor.pageIndex]
                            ?.let { pageWidthPx * it }
                        val expectedItemHeight = expectedRenderedHeight?.let { rendered ->
                            if (pageCount == 1) maxOf(singlePageHeightPx, rendered) else rendered
                        }
                        val maxMatches = abs(horizontalScroll.maxValue - maxScrollX) <= 1f
                        val itemSize = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == pendingAnchor.pageIndex }?.size
                        val heightMatches = expectedItemHeight == null || itemSize == null ||
                            abs(itemSize - expectedItemHeight) <= 1f
                        maxMatches && heightMatches
                    }.first { it }
                } ?: return@collect

                val anchor = zoomAnchor ?: return@collect
                val pageWidthPx = viewportWidthPx * (effectiveZoom / 100f)
                val sideInsetPx = ((viewportWidthPx - pageWidthPx) / 2f).coerceAtLeast(0f)
                val maxScrollX = (pageWidthPx - viewportWidthPx).coerceAtLeast(0f)
                val expectedRenderedHeight = pageAspectRatios[anchor.pageIndex]
                    ?.let { pageWidthPx * it }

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
                    val itemTopOnScreen = anchorItem.offset.toFloat()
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
    val touchModifier = tapModifier.pointerInput(uri, drawingMode) {
        awaitEachGesture {
            var previousSpan = 0f
            var previousCentroidX = 0f
            var gestureStartSpan = 0f
            var gestureStartCentroidX = 0f
            var gestureStartCentroidY = 0f
            var gestureMode = 0 // 0 = undecided, 1 = pinch zoom, 2 = two-finger scroll
            var pinchZoom = effectiveZoom
            val pinchStepThresholdPx = with(density) { 0.5.dp.toPx() }
            val pinchIntentMinimumPx = with(density) { 1.dp.toPx() }
            var panPointerId: PointerId? = null
            var panStartPosition: Offset? = null
            var panStartTime: Long? = null
            var previousPanPosition: Offset? = null
            var isOneFingerPanning = false
            var panCanStart = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressedPointers = event.changes.filter { it.pressed }
                if (pressedPointers.size >= 2) {
                    panPointerId = null
                    panStartPosition = null
                    panStartTime = null
                    previousPanPosition = null
                    isOneFingerPanning = false
                    panCanStart = false
                    val first = pressedPointers[0].position
                    val second = pressedPointers[1].position
                    val deltaX = (first.x - second.x).toDouble()
                    val deltaY = (first.y - second.y).toDouble()
                    val span = hypot(deltaX, deltaY).toFloat()
                    val centroidX = pressedPointers.map { it.position.x }.average().toFloat()
                    val centroidY = pressedPointers.map { it.position.y }.average().toFloat()
                    if (previousSpan == 0f) {
                        previousSpan = span
                        previousCentroidX = centroidX
                        gestureStartSpan = span
                        gestureStartCentroidX = centroidX
                        gestureStartCentroidY = centroidY
                        pinchZoom = effectiveZoom
                        zoomAnchor = null
                    } else if (span > 0f) {
                        if (gestureMode == 0) {
                            val spanMovement = abs(span - gestureStartSpan)
                            val centroidMovement = hypot(
                                (centroidX - gestureStartCentroidX).toDouble(),
                                (centroidY - gestureStartCentroidY).toDouble()
                            ).toFloat()
                            val pinchIntentThreshold = maxOf(
                                pinchIntentMinimumPx,
                                gestureStartSpan * 0.01f
                            )
                            gestureMode = when {
                                centroidMovement > viewConfiguration.touchSlop -> 2
                                spanMovement >= pinchIntentThreshold -> 1
                                else -> 0
                            }
                            if (gestureMode == 1) {
                                zoomAnchor = captureZoomAnchor(centroidX, centroidY)
                                pinchZoom = effectiveZoom
                            }
                        }
                        if (gestureMode == 1) {
                            var zoomChanged = false
                            if (abs(span - previousSpan) >= pinchStepThresholdPx) {
                                val spanScale = span / previousSpan
                                val nextZoom = (pinchZoom * spanScale).coerceIn(50f, 250f)
                                previousSpan = span
                                if (nextZoom != pinchZoom) {
                                    pinchZoom = nextZoom
                                    zoomChanged = true
                                }
                            }
                            val anchor = zoomAnchor
                            val anchorMoved = anchor != null &&
                                (abs(anchor.targetScreenX - centroidX) > 0.5f ||
                                    abs(anchor.targetScreenY - centroidY) > 0.5f)
                            if (anchorMoved) {
                                zoomAnchor = anchor?.copy(
                                    targetScreenX = centroidX,
                                    targetScreenY = centroidY
                                )
                            } else if (zoomChanged && anchor == null) {
                                zoomAnchor = captureZoomAnchor(centroidX, centroidY)
                            }
                            if (zoomChanged || anchorMoved) {
                                isPinching = true
                                effectiveZoom = pinchZoom
                                zoomApplyToken += 1
                            }
                        }
                    }
                    if (gestureMode == 2 && effectiveZoom > 100f) {
                        horizontalScroll.dispatchRawDelta(-(centroidX - previousCentroidX))
                    }
                    previousCentroidX = centroidX
                    if (gestureMode == 1) {
                        pressedPointers.forEach { it.consume() }
                    }
                } else {
                    if (isPinching) {
                        isPinching = false
                        val finalRounded = effectiveZoom.roundToInt().coerceIn(50, 250)
                        if (finalRounded != lastReportedZoomInt) {
                            lastReportedZoomInt = finalRounded
                            currentOnZoomTo(effectiveZoom)
                        }
                    }
                    previousSpan = 0f
                    gestureMode = 0

                    val pointer = pressedPointers.singleOrNull()
                    if (pointer == null) {
                        panPointerId = null
                        panStartPosition = null
                        panStartTime = null
                        previousPanPosition = null
                        isOneFingerPanning = false
                        panCanStart = false
                    } else if (pointer.id != panPointerId) {
                        panPointerId = pointer.id
                        panStartPosition = pointer.position
                        panStartTime = pointer.uptimeMillis
                        previousPanPosition = pointer.position
                        isOneFingerPanning = false
                        val scrubberWidthPx = with(density) { 40.dp.toPx() }
                        panCanStart = pageCount <= 1 ||
                            pointer.position.x < containerWidthPx - scrubberWidthPx
                    } else {
                        val start = panStartPosition ?: pointer.position
                        val previous = previousPanPosition ?: pointer.position
                        val panStart = panStartTime ?: pointer.uptimeMillis
                        val zoomedPanEnabled = effectiveZoom > 100f && !drawingMode && panCanStart
                        val wasPanning = isOneFingerPanning
                        val canStartPan = zoomedPanEnabled &&
                            pointer.uptimeMillis - panStart < viewConfiguration.longPressTimeoutMillis
                        if (!wasPanning && canStartPan &&
                            hypot(
                                (pointer.position.x - start.x).toDouble(),
                                (pointer.position.y - start.y).toDouble()
                            ).toFloat() > viewConfiguration.touchSlop
                        ) {
                            isOneFingerPanning = true
                        }
                        if (isOneFingerPanning && zoomedPanEnabled) {
                            val delta = if (wasPanning) {
                                pointer.position - previous
                            } else {
                                pointer.position - start
                            }
                            listState.dispatchRawDelta(-delta.y)
                            horizontalScroll.dispatchRawDelta(-delta.x)
                            pointer.consume()
                        }
                        previousPanPosition = pointer.position
                    }
                }
            } while (event.changes.any { it.pressed })
            if (isPinching) {
                isPinching = false
                val finalRounded = effectiveZoom.roundToInt().coerceIn(50, 250)
                if (finalRounded != lastReportedZoomInt) {
                    lastReportedZoomInt = finalRounded
                    currentOnZoomTo(effectiveZoom)
                }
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
            val zoomedPanEnabled = effectiveZoom > 100f && !drawingMode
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
                userScrollEnabled = true,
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
                            annotationRepository = annotationRepository,
                            commentRepository = commentRepository,
                            sharedAnnotationRepository = sharedAnnotationRepository,
                            sharedBookId = sharedBookId,
                            bookId = bookId,
                            uri = uri,
                            commentDocumentUri = commentDocumentUri,
                            pageNumber = index,
                            targetWidth = targetWidthPx,
                            zoom = effectiveZoom,
                            horizontalScroll = horizontalScroll,
                            horizontalPanningEnabled = zoomedPanEnabled,
                            drawingMode = drawingMode,
                            showAnnotations = showAnnotations,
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
            if (!drawingMode && onCommentOnText != null && !selectedQuote.isNullOrBlank()) {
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
                            onCommentOnText.invoke(selectedQuotePage, quote)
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
