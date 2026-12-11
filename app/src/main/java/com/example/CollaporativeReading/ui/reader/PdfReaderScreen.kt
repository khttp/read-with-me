package com.example.CollaporativeReading.ui.reader

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.CollaporativeReading.R
import com.example.CollaporativeReading.data.local.BookReadingProgressEntity
import com.example.CollaporativeReading.data.local.FreehandStrokeEntity
import com.example.CollaporativeReading.data.local.LocalRoomRepository
import com.example.CollaporativeReading.data.local.PageCommentEntity
import com.example.CollaporativeReading.data.local.ReaderDatabase
import com.example.CollaporativeReading.data.local.ReadingSessionEntity
import com.example.CollaporativeReading.domain.model.UserProfile
import com.example.CollaporativeReading.domain.repository.RoomRepository
import com.example.CollaporativeReading.ui.rooms.HomeScreen
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Local-first reader UI for PDF pages, rooms, comments, and annotations. */
@Composable
fun PdfReaderScreen(
    profile: UserProfile? = null,
    guestMode: Boolean = false,
    darkTheme: Boolean = false,
    onToggleTheme: () -> Unit = {},
    onUpdateDisplayName: (suspend (String) -> Unit)? = null,
    onSignOut: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val database = remember(context) { ReaderDatabase.getInstance(context) }
    val roomRepository: RoomRepository = remember(database) {
        LocalRoomRepository(database.readerDao())
    }
    val scope = rememberCoroutineScope()
    var documentUri by rememberSaveable { mutableStateOf<String?>(null) }
    var pageNumber by rememberSaveable { mutableIntStateOf(0) }
    var requestedPage by rememberSaveable { mutableIntStateOf(0) }
    var pageCount by remember(documentUri) { mutableIntStateOf(0) }
    var zoom by rememberSaveable { mutableIntStateOf(100) }
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var sessionLoaded by remember { mutableStateOf(false) }
    // Start at Home on each app launch; the saved session is opened only on request.
    var showHome by remember { mutableStateOf(true) }
    var lastOpenedBookId by remember { mutableStateOf<String?>(null) }
    var activeBookId by remember { mutableStateOf<String?>(null) }
    var commentDraft by remember { mutableStateOf("") }
    var commentAnchorText by remember { mutableStateOf<String?>(null) }
    var editingCommentId by remember { mutableStateOf<Long?>(null) }
    var editCommentDraft by remember { mutableStateOf("") }
    var commentToDelete by remember { mutableStateOf<PageCommentEntity?>(null) }
    var commentDialogVisible by remember { mutableStateOf(false) }
    var drawingMode by remember { mutableStateOf(false) }
    var highlighterMode by remember { mutableStateOf(false) }
    var eraserMode by remember { mutableStateOf(false) }
    var penColor by remember { mutableIntStateOf(FREEHAND_STROKE_COLOR) }
    var highlightColor by remember { mutableIntStateOf(HIGHLIGHT_YELLOW) }

    LaunchedEffect(database) {
        val savedSession = database.readerDao().getReadingSession()
        if (savedSession != null) {
            documentUri = savedSession.documentUri
            pageNumber = savedSession.currentPage
            requestedPage = savedSession.currentPage
            zoom = savedSession.zoom.coerceIn(50, 250)
            lastOpenedBookId = savedSession.bookId
        }
        sessionLoaded = true
    }

    LaunchedEffect(database, documentUri, pageNumber, zoom, lastOpenedBookId, sessionLoaded) {
        val activeUri = documentUri
        if (sessionLoaded && activeUri != null) {
            database.readerDao().saveReadingSession(
                ReadingSessionEntity(
                    documentUri = activeUri,
                    currentPage = pageNumber,
                    zoom = zoom,
                    bookId = lastOpenedBookId
                )
            )
        }
    }

    LaunchedEffect(database, activeBookId, pageNumber, zoom, sessionLoaded) {
        val bookId = activeBookId
        if (sessionLoaded && bookId != null) {
            database.readerDao().saveBookReadingProgress(
                BookReadingProgressEntity(
                    bookId = bookId,
                    currentPage = pageNumber,
                    zoom = zoom
                )
            )
        }
    }

    val commentsFlow: Flow<List<PageCommentEntity>> = remember(database, documentUri, pageNumber) {
        val activeUri = documentUri
        if (activeUri == null) flowOf(emptyList())
        else database.readerDao().observePageComments(activeUri, pageNumber)
    }
    val commentsOnPage by commentsFlow.collectAsState(initial = emptyList())
    val freehandHistoryFlow: Flow<List<FreehandStrokeEntity>> =
        remember(database, activeBookId, pageNumber) {
            val bookId = activeBookId
            if (bookId == null) flowOf(emptyList())
            else database.readerDao().observeFreehandStrokes(bookId, pageNumber)
        }
    val freehandHistory by freehandHistoryFlow.collectAsState(initial = emptyList())
    val canUndoInk = freehandHistory.any { it.undoneAt == null }
    val canRedoInk = freehandHistory.any { it.undoneAt != null }
    LaunchedEffect(documentUri, controlsVisible) {
        if (documentUri != null && controlsVisible) {
            delay(3_000)
            controlsVisible = false
        }
    }

    BackHandler(enabled = !showHome && documentUri != null && !commentDialogVisible) {
        if (drawingMode) {
            drawingMode = false
        } else {
            showHome = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surfaceVariant
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            if (showHome && !sessionLoaded) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (showHome) {
                HomeScreen(
                    repository = roomRepository,
                    lastOpenedBookId = lastOpenedBookId,
                    lastOpenedDocumentUri = documentUri,
                    profile = profile,
                    guestMode = guestMode,
                    darkTheme = darkTheme,
                    onToggleTheme = onToggleTheme,
                    onUpdateDisplayName = onUpdateDisplayName,
                    onSignOut = onSignOut,
                    onOpenBook = { book ->
                        scope.launch {
                            val progress = database.readerDao()
                                .getBookReadingProgress(book.id)
                            activeBookId = book.id
                            lastOpenedBookId = book.id
                            documentUri = book.documentUri
                            pageNumber = progress?.currentPage ?: 0
                            requestedPage = progress?.currentPage ?: 0
                            zoom = progress?.zoom?.coerceIn(50, 250) ?: 100
                            drawingMode = false
                            controlsVisible = true
                            showHome = false
                        }
                    }
                )
            } else if (!sessionLoaded) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (documentUri == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                PdfDocument(
                    database = database,
                    bookId = activeBookId.orEmpty(),
                    uri = Uri.parse(documentUri),
                    requestedPage = requestedPage,
                    zoom = zoom,
                    controlsVisible = controlsVisible,
                    drawingMode = drawingMode,
                    highlighterMode = highlighterMode,
                    eraserMode = eraserMode,
                    penColor = penColor,
                    highlightColor = highlightColor,
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                    onCommentOnText = { selectedPage, selectedText ->
                        pageNumber = selectedPage
                        commentDraft = ""
                        commentAnchorText = selectedText
                        editingCommentId = null
                        commentDialogVisible = true
                        controlsVisible = true
                    },
                    onOpenTextComment = { selectedPage ->
                        pageNumber = selectedPage
                        commentDraft = ""
                        commentAnchorText = null
                        editingCommentId = null
                        commentDialogVisible = true
                        controlsVisible = true
                    },
                    onZoomTo = { targetZoom ->
                        zoom = targetZoom.roundToInt().coerceIn(50, 250)
                    },
                    onScreenTap = { controlsVisible = !controlsVisible },
                    onPageCount = { count ->
                        pageCount = count
                        pageNumber = pageNumber.coerceIn(0, count - 1)
                        requestedPage = requestedPage.coerceIn(0, count - 1)
                    },
                    onPageChanged = { pageNumber = it }
                )
                AnimatedVisibility(
                    visible = controlsVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    if (drawingMode) {
                        DrawingToolbar(
                            pageNumber = pageNumber,
                            pageCount = pageCount,
                            canUndo = canUndoInk,
                            canRedo = canRedoInk,
                            highlighterMode = highlighterMode,
                            eraserMode = eraserMode,
                            penColor = penColor,
                            highlightColor = highlightColor,
                            onSelectPen = { highlighterMode = false; eraserMode = false },
                            onSelectHighlighter = { highlighterMode = true; eraserMode = false },
                            onSelectEraser = { eraserMode = true },
                            onPenColor = { penColor = it },
                            onHighlightColor = { highlightColor = it },
                            onOpenHome = {
                                drawingMode = false
                                eraserMode = false
                                showHome = true
                            },
                            onUndo = {
                                val bookId = activeBookId
                                if (bookId != null) {
                                    scope.launch {
                                        database.readerDao().undoLastFreehandStroke(
                                            bookId = bookId,
                                            pageNumber = pageNumber,
                                            undoneAt = System.currentTimeMillis()
                                        )
                                    }
                                }
                            },
                            onRedo = {
                                val bookId = activeBookId
                                if (bookId != null) {
                                    scope.launch {
                                        database.readerDao().redoLastFreehandStroke(bookId, pageNumber)
                                    }
                                }
                            },
                            onDone = { drawingMode = false; eraserMode = false }
                        )
                    } else {
                        ReaderToolbar(
                            pageNumber = pageNumber,
                            pageCount = pageCount,
                            onPrevious = { requestedPage = (pageNumber - 1).coerceAtLeast(0) },
                            onNext = { requestedPage = (pageNumber + 1).coerceAtMost(pageCount - 1) },
                            onAddComment = {
                                commentDraft = ""
                                commentAnchorText = null
                                editingCommentId = null
                                commentDialogVisible = true
                            },
                            onOpenHome = {
                                drawingMode = false
                                showHome = true
                            },
                            onToggleDrawing = {
                                highlighterMode = false
                                eraserMode = false
                                drawingMode = true
                            },
                            zoom = zoom,
                            onZoomOut = { zoom = (zoom - 25).coerceAtLeast(50) },
                            onZoomIn = { zoom = (zoom + 25).coerceAtMost(250) }
                        )
                    }
                }
            }
        }
    }

    if (commentDialogVisible && !showHome) {
        AlertDialog(
            onDismissRequest = {
                commentDialogVisible = false
                commentAnchorText = null
                editingCommentId = null
            },
            title = { Text("Page ${pageNumber + 1} comments") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    commentsOnPage.forEachIndexed { index, comment ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${index + 1}. ${comment.content}")
                            if (editingCommentId == comment.id) {
                                OutlinedTextField(
                                    value = editCommentDraft,
                                    onValueChange = { editCommentDraft = it },
                                    label = { Text("Edit comment") },
                                    minLines = 2
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        enabled = editCommentDraft.isNotBlank(),
                                        onClick = {
                                            val editedText = editCommentDraft.trim()
                                            scope.launch {
                                                database.readerDao().editPageComment(
                                                    commentId = comment.id,
                                                    content = editedText,
                                                    updatedAt = System.currentTimeMillis()
                                                )
                                                editingCommentId = null
                                            }
                                        }
                                    ) { Text("Save") }
                                    TextButton(onClick = { editingCommentId = null }) {
                                        Text("Cancel")
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = {
                                        editCommentDraft = comment.content
                                        editingCommentId = comment.id
                                    }) { Text("Edit") }
                                    TextButton(onClick = { commentToDelete = comment }) {
                                        Text("Delete")
                                    }
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = commentDraft,
                        onValueChange = { commentDraft = it },
                        label = { Text("Comment") },
                        minLines = 3
                    )
                    Text(
                        "Comments are saved on this device.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = commentDraft.isNotBlank(),
                    onClick = {
                        val newComment = commentDraft.trim()
                        val activeUri = documentUri
                        if (activeUri != null && newComment.isNotEmpty()) {
                            scope.launch {
                                database.readerDao().addPageComment(
                                    PageCommentEntity(
                                        documentUri = activeUri,
                                        pageNumber = pageNumber,
                                        anchorText = commentAnchorText,
                                        content = newComment
                                    )
                                )
                                commentDraft = ""
                                commentAnchorText = null
                                commentDialogVisible = false
                            }
                        }
                    }
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = {
                    commentDialogVisible = false
                    commentAnchorText = null
                    editingCommentId = null
                }) { Text("Close") }
            }
        )
    }

    commentToDelete?.let { comment ->
        AlertDialog(
            onDismissRequest = { commentToDelete = null },
            title = { Text("Delete comment?") },
            text = { Text("This comment will be removed from the page.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            database.readerDao().softDeletePageComment(
                                commentId = comment.id,
                                deletedAt = System.currentTimeMillis()
                            )
                            if (editingCommentId == comment.id) editingCommentId = null
                            commentToDelete = null
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { commentToDelete = null }) { Text("Cancel") }
            }
        )
    }

}

@Composable
private fun DrawingToolbar(
    pageNumber: Int,
    pageCount: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    highlighterMode: Boolean,
    eraserMode: Boolean,
    penColor: Int,
    highlightColor: Int,
    onSelectPen: () -> Unit,
    onSelectHighlighter: () -> Unit,
    onSelectEraser: () -> Unit,
    onPenColor: (Int) -> Unit,
    onHighlightColor: (Int) -> Unit,
    onOpenHome: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onDone: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 4.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenHome,
                modifier = Modifier.semantics { contentDescription = "Open home screen" }
            ) {
                Icon(painterResource(R.drawable.ic_home), contentDescription = null)
            }
            IconButton(
                onClick = onDone,
                modifier = Modifier.semantics { contentDescription = "Exit drawing mode" }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_draw),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.width(104.dp).padding(start = 8.dp)) {
                Text("Handwriting", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Page ${pageNumber + 1} of ${pageCount.takeIf { it > 0 } ?: "…"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onSelectPen) {
                Text(
                    "Pen",
                    color = if (highlighterMode || eraserMode) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.primary
                )
            }
            TextButton(onClick = onSelectHighlighter) {
                Text(
                    "Marker",
                    color = if (highlighterMode && !eraserMode) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onSelectEraser,
                modifier = Modifier.semantics {
                    contentDescription = "Erase pen or highlighter strokes"
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_eraser),
                    contentDescription = null,
                    tint = if (eraserMode) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface
                )
            }
            if (highlighterMode && !eraserMode) {
                HIGHLIGHT_COLORS.forEach { color ->
                    Surface(
                        modifier = Modifier.padding(horizontal = 3.dp).size(28.dp)
                            .clickable { onHighlightColor(color) },
                        shape = CircleShape,
                        color = Color(color),
                        border = BorderStroke(
                            width = if (highlightColor == color) 2.dp else 1.dp,
                            color = if (highlightColor == color) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {}
                }
            } else if (!eraserMode) {
                PEN_COLORS.forEachIndexed { index, color ->
                    Surface(
                        modifier = Modifier.padding(horizontal = 3.dp).size(28.dp)
                            .clickable { onPenColor(color) }
                            .semantics { contentDescription = "${PEN_COLOR_NAMES[index]} pen color" },
                        shape = CircleShape,
                        color = Color(color),
                        border = BorderStroke(
                            width = if (penColor == color) 2.dp else 1.dp,
                            color = if (penColor == color) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {}
                }
            }
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.semantics {
                    contentDescription = "Undo last stroke on current page"
                }
            ) {
                Icon(painterResource(R.drawable.ic_undo), contentDescription = null)
            }
            IconButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier.semantics {
                    contentDescription = "Redo stroke on current page"
                }
            ) {
                Icon(painterResource(R.drawable.ic_redo), contentDescription = null)
            }
            TextButton(onClick = onDone) { Text("Done") }
        }
    }
}

@Composable
private fun ReaderToolbar(
    pageNumber: Int,
    pageCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onAddComment: () -> Unit,
    onOpenHome: () -> Unit,
    onToggleDrawing: () -> Unit,
    zoom: Int,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 4.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPrevious,
                    enabled = pageNumber > 0,
                    modifier = Modifier.semantics { contentDescription = "Previous page" }
                ) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
                }
                Text("${pageNumber + 1}/${pageCount.takeIf { it > 0 } ?: "…"}")
                IconButton(
                    onClick = onNext,
                    enabled = pageCount > 0 && pageNumber < pageCount - 1,
                    modifier = Modifier.semantics { contentDescription = "Next page" }
                ) {
                    Icon(painterResource(R.drawable.ic_arrow_forward), contentDescription = null)
                }
            }
            IconButton(
                onClick = onOpenHome,
                modifier = Modifier.semantics { contentDescription = "Open home screen" }
            ) {
                Icon(painterResource(R.drawable.ic_home), contentDescription = null)
            }
            IconButton(
                onClick = onAddComment,
                modifier = Modifier.semantics { contentDescription = "Add page comment" }
            ) {
                Icon(painterResource(R.drawable.ic_comment), contentDescription = null)
            }
            IconButton(
                onClick = onToggleDrawing,
                modifier = Modifier.semantics {
                    contentDescription = "Open pen and highlighter tools"
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_draw),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onZoomOut, enabled = zoom > 50) {
                    Icon(painterResource(R.drawable.ic_zoom_out), contentDescription = "Zoom out")
                }
                Text("$zoom%")
                IconButton(onClick = onZoomIn, enabled = zoom < 250) {
                    Icon(painterResource(R.drawable.ic_zoom_in), contentDescription = "Zoom in")
                }
            }
        }
    }
}

@Composable
private fun PdfDocument(
    database: ReaderDatabase,
    bookId: String,
    uri: Uri,
    requestedPage: Int,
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
    val textRecognizer = remember(uri) {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    DisposableEffect(textRecognizer) {
        onDispose { textRecognizer.close() }
    }
    var pageCount by remember(uri) { mutableIntStateOf(0) }
    var errorMessage by remember(uri) { mutableStateOf<String?>(null) }
    var selectedQuote by remember(uri) { mutableStateOf<String?>(null) }
    var selectedQuotePage by remember(uri) { mutableIntStateOf(-1) }
    var clearSelection by remember(uri) { mutableStateOf<(() -> Unit)?>(null) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = requestedPage)
    val horizontalScroll = remember(uri) { ScrollState(0) }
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
    val currentZoom by rememberUpdatedState(zoom)
    val touchModifier = tapModifier.pointerInput(Unit) {
        awaitEachGesture {
            var previousSpan = 0f
            var previousCentroidY: Float? = null
            var gestureStartSpan = 0f
            var gestureStartCentroidY = 0f
            var gestureMode = 0 // 0 = not decided, 1 = pinch zoom, 2 = two-finger scroll
            var pinchZoom = currentZoom.toFloat()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressedPointers = event.changes.filter { it.pressed }
                if (pressedPointers.size >= 2) {
                    val first = pressedPointers[0].position
                    val second = pressedPointers[1].position
                    val deltaX = (first.x - second.x).toDouble()
                    val deltaY = (first.y - second.y).toDouble()
                    val span = hypot(deltaX, deltaY).toFloat()
                    val centroidY = pressedPointers.map { it.position.y }.average().toFloat()
                    if (previousSpan == 0f) {
                        gestureStartSpan = span
                        gestureStartCentroidY = centroidY
                    } else if (span > 0f) {
                        if (gestureMode == 0) {
                            val spanMovement = abs(span - gestureStartSpan)
                            val verticalMovement = abs(centroidY - gestureStartCentroidY)
                            if (maxOf(spanMovement, verticalMovement) > viewConfiguration.touchSlop) {
                                gestureMode = if (spanMovement > verticalMovement) 1 else 2
                            }
                        }
                        if (gestureMode == 1) {
                            pinchZoom = (pinchZoom * span / previousSpan).coerceIn(50f, 250f)
                            currentOnZoomTo(pinchZoom)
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
                    previousSpan = 0f
                    previousCentroidY = null
                    gestureMode = 0
                }
            } while (event.changes.any { it.pressed })
        }
    }

    LaunchedEffect(uri) {
        try {
            pageCount = withContext(Dispatchers.IO) {
                val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: error("Cannot open this PDF")
                descriptor.use { file -> PdfRenderer(file).use { it.pageCount } }
            }
            if (pageCount <= 0) error("This PDF has no pages")
            onPageCount(pageCount)
        } catch (exception: Exception) {
            errorMessage = exception.message ?: "Could not open this PDF"
        }
    }

    LaunchedEffect(requestedPage, pageCount) {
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
        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val singlePageHeight = (maxHeight - 32.dp).coerceAtLeast(0.dp)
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
                            zoom = zoom,
                            horizontalScroll = horizontalScroll,
                            drawingMode = drawingMode,
                            highlighterMode = highlighterMode,
                            eraserMode = eraserMode,
                            penColor = penColor,
                            highlightColor = highlightColor,
                            textRecognizer = textRecognizer,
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
            if (!drawingMode && !selectedQuote.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(
                        start = 16.dp,
                        top = 16.dp,
                        end = 16.dp,
                        bottom = if (controlsVisible) 88.dp else 16.dp
                    ),
                    shape = MaterialTheme.shapes.medium,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    TextButton(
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
                        Icon(painterResource(R.drawable.ic_comment), contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Comment on selection")
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPage(
    database: ReaderDatabase,
    bookId: String,
    uri: Uri,
    pageNumber: Int,
    zoom: Int,
    horizontalScroll: ScrollState,
    drawingMode: Boolean,
    highlighterMode: Boolean,
    eraserMode: Boolean,
    penColor: Int,
    highlightColor: Int,
    textRecognizer: TextRecognizer,
    onOpenTextComment: () -> Unit,
    onSelectionChanged: (String?, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember(uri, pageNumber) { mutableStateOf<Bitmap?>(null) }
    var selectableLines by remember(uri, pageNumber) { mutableStateOf<List<PdfTextLine>>(emptyList()) }
    var errorMessage by remember(uri, pageNumber) { mutableStateOf<String?>(null) }
    var loading by remember(uri, pageNumber) { mutableStateOf(true) }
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
        val targetWidth = with(androidx.compose.ui.platform.LocalDensity.current) {
            maxWidth.toPx().toInt().coerceAtLeast(1).coerceAtMost(1800)
        }
        LaunchedEffect(uri, pageNumber, targetWidth) {
            try {
                val (renderedBitmap, textLines) = withContext(Dispatchers.IO) {
                    val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: error("Cannot open this PDF")
                    descriptor.use { file ->
                        PdfRenderer(file).use { renderer ->
                            renderer.openPage(pageNumber).use { page ->
                                val width = targetWidth
                                val height = (width.toLong() * page.height / page.width)
                                    .coerceAtMost(12_000L).toInt()
                                val rendered = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { image ->
                                    image.eraseColor(android.graphics.Color.WHITE)
                                    page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                                val embeddedText = page.extractEmbeddedText()
                                val textLines = if (embeddedText.isNotEmpty()) embeddedText
                                else runCatching { rendered.recognizeText(textRecognizer) }
                                    .getOrDefault(emptyList())
                                rendered to textLines
                            }
                        }
                    }
                }
                bitmap = renderedBitmap
                selectableLines = textLines
            } catch (exception: Exception) {
                errorMessage = exception.message ?: "Could not render this page"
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
                        .shadow(4.dp, shape = MaterialTheme.shapes.small, clip = true)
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
