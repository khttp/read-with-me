package com.example.musamer.ui.reader

import android.net.Uri
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.pdf.SandboxedPdfLoader
import androidx.pdf.selection.ContextMenuComponent
import androidx.pdf.selection.SelectionMenuComponent
import androidx.pdf.selection.model.TextSelection
import androidx.pdf.view.PdfView
import com.example.musamer.R
import com.example.musamer.domain.model.FreehandStroke
import com.example.musamer.domain.repository.AnnotationRepository
import com.example.musamer.domain.repository.CommentRepository
import com.example.musamer.domain.repository.SharedRoomAnnotationsRepository
import com.example.musamer.domain.repository.SharedStrokeType
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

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
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var document by remember(uri) { mutableStateOf<CachedPdfDocument?>(null) }
    var errorMessage by remember(uri) { mutableStateOf<String?>(null) }
    var visiblePages by remember(uri) { mutableStateOf(IntRange.EMPTY) }
    // Survive a rotation, which creates a new view.
    var currentPage by rememberSaveable(uri) { mutableIntStateOf(requestedPage) }
    var handledRequest by rememberSaveable(uri) { mutableIntStateOf(pageRequestId) }
    val darkTheme = colors.surface.luminance() < 0.5f
    val pdfView = remember(uri) {
        // The viewer takes the colors of its scroll handle from a Material theme.
        ReaderPdfView(
            ContextThemeWrapper(
                context,
                if (darkTheme) R.style.Theme_Musamer_Pdf_Dark
                else R.style.Theme_Musamer_Pdf_Light
            )
        )
    }

    val currentOnCommentOnText by rememberUpdatedState(onCommentOnText)
    val currentOnZoomTo by rememberUpdatedState(onZoomTo)
    val currentOnPageCount by rememberUpdatedState(onPageCount)
    LaunchedEffect(uri) {
        try {
            val opened = CachedPdfDocument(context, SandboxedPdfLoader(context).openDocument(uri))
            if (opened.pageCount <= 0) {
                opened.close()
                error("This PDF has no pages")
            }
            document = opened
            // The first page's size decides which zoom level fits the screen.
            opened.getPageInfo(0)
            currentOnPageCount(opened.pageCount)
            if (pageRequestId != handledRequest) {
                handledRequest = pageRequestId
                currentPage = requestedPage
            }
            currentPage = currentPage.coerceIn(0, opened.pageCount - 1)
            pdfView.open(opened, currentPage, zoom)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            errorMessage = error.message ?: "Could not open this PDF"
        }
    }
    DisposableEffect(uri) { onDispose { document?.close() } }

    LaunchedEffect(pageRequestId, requestedPage) {
        if (pageRequestId != handledRequest && visiblePages != IntRange.EMPTY) {
            handledRequest = pageRequestId
            pdfView.goToPage(requestedPage)
        }
    }
    LaunchedEffect(zoom) {
        if (visiblePages != IntRange.EMPTY) pdfView.zoomToPercent(zoom)
    }

    // Prepare the next pages while the reader looks at this one.
    LaunchedEffect(document, currentPage, visiblePages) {
        val opened = document ?: return@LaunchedEffect
        if (visiblePages == IntRange.EMPTY) return@LaunchedEffect
        delay(80)
        for (page in listOf(
            visiblePages.last + 1, visiblePages.last + 2,
            visiblePages.first - 1, visiblePages.last + 3
        )) {
            try {
                opened.prefetch(page, pdfView.zoom)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
            }
        }
    }

    fun commentOnSelection() {
        val selected = pdfView.currentSelection as? TextSelection ?: return
        val quote = selected.text.toString().trim()
        val page = selected.bounds.firstOrNull()?.pageNum ?: return
        if (quote.isNotEmpty()) currentOnCommentOnText?.invoke(page, quote)
        pdfView.clearCurrentSelection()
    }

    fun runStrokeAction(fallbackError: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                pdfView.discardUnsavedStroke()
                Toast.makeText(context, error.message ?: fallbackError, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun saveStroke(page: Int, points: List<Offset>) =
        runStrokeAction("The stroke could not be saved.") {
            val stroke = FreehandStroke(
                id = UUID.randomUUID().toString(),
                bookId = bookId,
                pageNumber = page,
                points = encodePoints(points),
                strokeColor = if (highlighterMode) highlightColor else penColor,
                strokeWidthRatio = if (highlighterMode) HIGHLIGHT_STROKE_WIDTH_RATIO
                else FREEHAND_STROKE_WIDTH_RATIO
            )
            if (sharedBookId != null) {
                requireNotNull(sharedAnnotationRepository) { "Shared strokes are unavailable." }
                    .addSharedStroke(
                        stroke,
                        if (highlighterMode) SharedStrokeType.HIGHLIGHTER else SharedStrokeType.PEN
                    )
            } else {
                annotationRepository.addFreehandStroke(stroke)
            }
        }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (errorMessage != null) {
            Text(errorMessage!!, Modifier.padding(24.dp), color = colors.error)
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    pdfView.apply {
                        addSelectionMenuItemPreparer(
                            object : PdfView.SelectionMenuItemPreparer {
                                override fun onPrepareSelectionMenuItems(
                                    components: MutableList<ContextMenuComponent>
                                ) {
                                    if (currentOnCommentOnText == null) return
                                    components.add(
                                        0,
                                        SelectionMenuComponent(COMMENT_MENU_KEY, "Comment", null) {
                                            commentOnSelection()
                                            close()
                                        }
                                    )
                                }
                            }
                        )
                        addOnGestureStateChangedListener(
                            object : PdfView.OnGestureStateChangedListener {
                                override fun onGestureStateChanged(newState: Int) {
                                    if (newState == PdfView.GESTURE_STATE_IDLE) {
                                        currentOnZoomTo(zoomPercent)
                                    }
                                }
                            }
                        )
                    }
                },
                update = { view ->
                    view.drawingTool = if (!drawingMode) null else DrawingTool(
                        eraser = eraserMode,
                        color = if (highlighterMode) highlightColor else penColor,
                        widthRatio = if (highlighterMode) HIGHLIGHT_STROKE_WIDTH_RATIO
                        else FREEHAND_STROKE_WIDTH_RATIO
                    )
                    view.showAnnotations = showAnnotations
                    view.markerColor = colors.tertiaryContainer.toArgb()
                    view.markerIconColor = colors.onTertiaryContainer.toArgb()
                    view.eraserColor = colors.primary.toArgb()
                    view.onTap = onScreenTap
                    view.onOpenComments = onOpenTextComment
                    view.onVisiblePagesChanged = { visiblePages = it }
                    view.onPageChanged = {
                        currentPage = it
                        onPageChanged(it)
                    }
                    view.onStrokeFinished = ::saveStroke
                    view.onErase = { _, ids ->
                        runStrokeAction("The stroke could not be erased.") {
                            if (sharedBookId != null) {
                                requireNotNull(sharedAnnotationRepository)
                                    .eraseSharedStrokes(sharedBookId, ids)
                            } else {
                                annotationRepository.eraseFreehandStrokes(ids)
                            }
                        }
                    }
                }
            )
            if (visiblePages == IntRange.EMPTY) CircularProgressIndicator()
        }

        document?.let { opened ->
            for (page in visiblePages) key(page) {
                PageAnnotations(
                    view = pdfView,
                    document = opened,
                    page = page,
                    bookId = bookId,
                    commentDocumentUri = commentDocumentUri,
                    annotationRepository = annotationRepository,
                    commentRepository = commentRepository,
                    sharedAnnotationRepository = sharedAnnotationRepository,
                    sharedBookId = sharedBookId
                )
            }
        }
    }
}

/** Keeps the drawings and comment markers of one visible page up to date. Shows nothing itself. */
@Composable
private fun PageAnnotations(
    view: ReaderPdfView,
    document: CachedPdfDocument,
    page: Int,
    bookId: String,
    commentDocumentUri: String,
    annotationRepository: AnnotationRepository,
    commentRepository: CommentRepository,
    sharedAnnotationRepository: SharedRoomAnnotationsRepository?,
    sharedBookId: String?
) {
    val local by remember(annotationRepository, bookId, page) {
        annotationRepository.observeFreehandStrokes(bookId, page)
    }.collectAsState(initial = null)
    val shared by remember(sharedAnnotationRepository, sharedBookId, page) {
        if (sharedAnnotationRepository == null || sharedBookId == null) flowOf(emptyList())
        else sharedAnnotationRepository.observeSharedStrokes(sharedBookId, page)
    }.collectAsState(initial = emptyList())
    val comments by remember(commentRepository, commentDocumentUri, page) {
        commentRepository.observePageComments(commentDocumentUri, page)
    }.collectAsState(initial = emptyList())

    LaunchedEffect(view, local, shared) {
        val saved = local ?: return@LaunchedEffect
        view.setStrokes(
            page,
            (saved + shared).filter { it.undoneAt == null }.map {
                PageStroke(
                    id = it.id,
                    points = decodePoints(it.points),
                    color = it.strokeColor,
                    widthRatio = it.strokeWidthRatio,
                    canErase = !it.isShared || it.canEdit
                )
            }.filter { it.points.isNotEmpty() }
        )
    }

    val quotes = comments.mapNotNull { it.anchorText }.distinct()
    LaunchedEffect(view, document, quotes) {
        view.setMarkers(page, quotes.mapNotNull { document.findQuote(page, it) })
    }
}

private const val COMMENT_MENU_KEY = "musamer-comment"
