package com.example.musamer.ui.reader

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musamer.R
import com.example.musamer.domain.model.FreehandStroke
import com.example.musamer.domain.repository.AnnotationRepository
import com.example.musamer.domain.repository.CommentRepository
import com.example.musamer.domain.repository.SharedRoomAnnotationsRepository
import com.example.musamer.domain.repository.SharedStrokeType
import java.util.UUID
import kotlin.math.hypot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
internal fun PdfPage(
    annotationRepository: AnnotationRepository,
    commentRepository: CommentRepository,
    sharedAnnotationRepository: SharedRoomAnnotationsRepository?,
    sharedBookId: String?,
    bookId: String,
    uri: Uri,
    commentDocumentUri: String,
    pageNumber: Int,
    targetWidth: Int,
    zoom: Float,
    horizontalScroll: ScrollState,
    horizontalPanningEnabled: Boolean,
    drawingMode: Boolean,
    showAnnotations: Boolean,
    highlighterMode: Boolean,
    eraserMode: Boolean,
    penColor: Int,
    highlightColor: Int,
    session: PdfDocumentSession,
    onPageAspectRatio: (Float) -> Unit,
    onOpenTextComment: () -> Unit,
    onSelectionChanged: (String?, () -> Unit) -> Unit
) {
    val context = LocalContext.current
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
    val strokesFlow = remember(annotationRepository, bookId, pageNumber) {
        annotationRepository.observeFreehandStrokes(bookId, pageNumber)
    }
    val savedStrokes by strokesFlow.collectAsState(initial = emptyList())
    val pageCommentsFlow = remember(commentRepository, commentDocumentUri, pageNumber) {
        commentRepository.observePageComments(commentDocumentUri, pageNumber)
    }
    val pageComments by pageCommentsFlow.collectAsState(initial = emptyList())
    val sharedStrokesFlow: Flow<List<FreehandStroke>> = remember(
        sharedAnnotationRepository,
        sharedBookId,
        pageNumber
    ) {
        if (sharedAnnotationRepository == null || sharedBookId == null) {
            flowOf(emptyList())
        } else {
            sharedAnnotationRepository.observeSharedStrokes(sharedBookId, pageNumber)
        }
    }
    val sharedStrokes by sharedStrokesFlow.collectAsState(initial = emptyList())
    val allSavedStrokes = savedStrokes + sharedStrokes
    val currentSavedStrokes by rememberUpdatedState(allSavedStrokes)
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
                Modifier.horizontalScroll(
                    horizontalScroll,
                    enabled = !drawingMode && !horizontalPanningEnabled
                )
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
                                val hitStrokes = currentSavedStrokes.asSequence()
                                    .filter {
                                        it.undoneAt == null &&
                                            it.id !in erasedStrokeIds &&
                                            (!it.isShared || it.canEdit)
                                    }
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
                                    .toList()
                                if (hitStrokes.isNotEmpty()) {
                                    erasedStrokeIds.addAll(hitStrokes.map(FreehandStroke::id))
                                    scope.launch {
                                        try {
                                            val localIds = hitStrokes.filterNot(FreehandStroke::isShared)
                                                .map(FreehandStroke::id)
                                            val sharedIds = hitStrokes.filter(FreehandStroke::isShared)
                                                .map(FreehandStroke::id)
                                            if (localIds.isNotEmpty()) {
                                                annotationRepository.eraseFreehandStrokes(localIds)
                                            }
                                            if (sharedIds.isNotEmpty()) {
                                                requireNotNull(sharedAnnotationRepository)
                                                    .eraseSharedStrokes(
                                                        requireNotNull(sharedBookId),
                                                        sharedIds
                                                    )
                                            }
                                        } catch (error: Exception) {
                                            if (error is CancellationException) throw error
                                            Toast.makeText(
                                                context,
                                                error.message ?: "The stroke could not be erased.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }
                            }
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var isDrawingStroke = false
                                var shouldSaveStroke = false
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    if (event.changes.count { it.pressed } > 1) {
                                        activeStroke = emptyList()
                                        break
                                    }

                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: break
                                    val deltaX = (change.position.x - down.position.x).toDouble()
                                    val deltaY = (change.position.y - down.position.y).toDouble()
                                    if (!isDrawingStroke &&
                                        hypot(deltaX, deltaY).toFloat() > viewConfiguration.touchSlop
                                    ) {
                                        isDrawingStroke = true
                                    }

                                    if (isDrawingStroke && change.pressed) {
                                        change.consume()
                                        if (eraserMode) eraseAt(change.position)
                                        else activeStroke = activeStroke +
                                            change.position.toNormalized(canvasWidth, canvasHeight)
                                    }

                                    if (!change.pressed) {
                                        shouldSaveStroke = isDrawingStroke
                                        break
                                    }
                                }

                                val points = activeStroke
                                activeStroke = emptyList()
                                if (shouldSaveStroke && !eraserMode && points.isNotEmpty()) {
                                    scope.launch {
                                        try {
                                            val stroke = FreehandStroke(
                                                id = UUID.randomUUID().toString(),
                                                bookId = bookId,
                                                pageNumber = pageNumber,
                                                points = encodePoints(points),
                                                strokeColor = if (highlighterMode) highlightColor
                                                else penColor,
                                                strokeWidthRatio = if (highlighterMode) HIGHLIGHT_STROKE_WIDTH_RATIO
                                                else FREEHAND_STROKE_WIDTH_RATIO
                                            )
                                            if (sharedBookId != null) {
                                                requireNotNull(sharedAnnotationRepository) {
                                                    "Shared strokes are unavailable."
                                                }.addSharedStroke(
                                                    stroke,
                                                    if (highlighterMode) SharedStrokeType.HIGHLIGHTER
                                                    else SharedStrokeType.PEN
                                                )
                                            } else {
                                                annotationRepository.addFreehandStroke(stroke)
                                            }
                                        } catch (error: Exception) {
                                            if (error is CancellationException) throw error
                                            Toast.makeText(
                                                context,
                                                error.message ?: "The stroke could not be saved.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier.fillMaxSize()
                    }
                    Canvas(modifier = drawingModifier) {
                        if (showAnnotations) {
                            allSavedStrokes.filter { it.undoneAt == null }.forEach { stroke ->
                                drawFreehandStroke(
                                    points = decodePoints(stroke.points),
                                    color = stroke.strokeColor,
                                    widthRatio = stroke.strokeWidthRatio
                                )
                            }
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
                    if (showAnnotations && !drawingMode && selectableLines.isNotEmpty()) {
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
