package com.example.musamer.ui.reader

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.example.musamer.data.local.LocalReaderRepositories
import com.example.musamer.data.local.ReaderDatabase
import com.example.musamer.data.remote.CloudLibraryProviderFactory
import com.example.musamer.data.remote.CombinedRoomRepository
import com.example.musamer.data.remote.RoomAwareCommentRepository
import com.example.musamer.domain.model.BookReadingProgress
import com.example.musamer.domain.model.FreehandStroke
import com.example.musamer.domain.model.PageComment
import com.example.musamer.domain.model.ReadingSession
import com.example.musamer.domain.model.UserProfile
import com.example.musamer.domain.repository.AuthRepository
import com.example.musamer.ui.rooms.HomeScreen
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Local-first reader screen coordinating Home, PDF viewing, toolbars, and page comments. */
@Composable
fun PdfReaderScreen(
    profile: UserProfile? = null,
    guestMode: Boolean = false,
    onRequestSignIn: (() -> Unit)? = null,
    onUpdateDisplayName: (suspend (String) -> Unit)? = null,
    onUpdateUsername: (suspend (String) -> Unit)? = null,
    onChangePassword: (suspend (String) -> Unit)? = null,
    onSignOut: (() -> Unit)? = null,
    cloudWorkerUrl: String? = null,
    cloudAuthRepository: AuthRepository? = null
) {
    val context = LocalContext.current
    val database = remember(context) { ReaderDatabase.getInstance(context) }
    val repositories = remember(database) { LocalReaderRepositories.create(database) }
    val cloudProvider = remember(context, cloudWorkerUrl, cloudAuthRepository) {
        if (cloudWorkerUrl.isNullOrBlank() || cloudAuthRepository == null) {
            null
        } else {
            CloudLibraryProviderFactory.create(context, cloudWorkerUrl, cloudAuthRepository)
        }
    }
    val roomRepository = remember(repositories.rooms, cloudProvider, repositories.readingProgress) {
        CombinedRoomRepository(repositories.rooms, cloudProvider, repositories.readingProgress)
    }
    val readingProgressRepository = repositories.readingProgress
    val sharedAnnotationRepository = cloudProvider?.sharedAnnotations
    val annotationRepository = repositories.annotations
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { context.getSharedPreferences("app_navigation_state", Context.MODE_PRIVATE) }
    var documentUri by rememberSaveable { mutableStateOf<String?>(null) }
    var pageNumber by rememberSaveable { mutableIntStateOf(0) }
    var requestedPage by rememberSaveable { mutableIntStateOf(0) }
    var pageRequestId by rememberSaveable { mutableIntStateOf(0) }
    var pageCount by remember(documentUri) { mutableIntStateOf(0) }
    var zoom by rememberSaveable { mutableIntStateOf(100) }
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var sessionLoaded by remember { mutableStateOf(false) }
    // Holds a PDF URI picked while the system file picker was open. Stored here (always
    // composed) so the result survives activity recreation on Honor/Huawei devices.
    var pickedPdfUri by rememberSaveable { mutableStateOf<String?>(null) }
    val pdfPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickedPdfUri = uri.toString()
    }
    // Start at Home on each app launch; the saved session is opened only on request.
    var showHome by rememberSaveable { mutableStateOf(true) }
    var selectedRoomId by rememberSaveable { mutableStateOf(preferences.getString("selectedRoomId", null)) }
    LaunchedEffect(selectedRoomId) {
        preferences.edit().putString("selectedRoomId", selectedRoomId).apply()
    }
    var lastOpenedBookId by remember { mutableStateOf<String?>(null) }
    var activeBookId by remember { mutableStateOf<String?>(null) }
    var activeBookTitle by remember { mutableStateOf("") }
    var activeBookCanComment by remember { mutableStateOf(true) }
    var isOpeningBook by remember { mutableStateOf(false) }
    var commentDraft by remember { mutableStateOf("") }
    var commentAnchorText by remember { mutableStateOf<String?>(null) }
    var editingCommentId by remember { mutableStateOf<Long?>(null) }
    var editCommentDraft by remember { mutableStateOf("") }
    var commentToDelete by remember { mutableStateOf<PageComment?>(null) }
    var commentDialogVisible by remember { mutableStateOf(false) }
    var goToPageDialogVisible by rememberSaveable { mutableStateOf(false) }
    var goToPageInput by rememberSaveable { mutableStateOf("") }
    var drawingMode by remember { mutableStateOf(false) }
    var showAnnotations by rememberSaveable { mutableStateOf(true) }
    var highlighterMode by remember { mutableStateOf(false) }
    var eraserMode by remember { mutableStateOf(false) }
    var penColor by remember { mutableIntStateOf(FREEHAND_STROKE_COLOR) }
    var highlightColor by remember { mutableIntStateOf(HIGHLIGHT_YELLOW) }

    fun runReaderAction(fallbackError: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                Toast.makeText(context, error.message ?: fallbackError, Toast.LENGTH_LONG).show()
            }
        }
    }
    val sharedBookId = activeBookId
        ?.takeIf { it.startsWith(CombinedRoomRepository.SHARED_ID_PREFIX) }
        ?.removePrefix(CombinedRoomRepository.SHARED_ID_PREFIX)
    val canEditCurrentBook = sharedBookId == null || activeBookCanComment
    val commentRepository = remember(
        repositories.comments,
        sharedAnnotationRepository,
        sharedBookId
    ) {
        RoomAwareCommentRepository(
            local = repositories.comments,
            shared = sharedAnnotationRepository,
            sharedBookId = sharedBookId
        )
    }
    val commentsDocumentUri = documentUri.orEmpty()

    LaunchedEffect(readingProgressRepository, roomRepository) {
        try {
            val savedSession = readingProgressRepository.getReadingSession()
            if (savedSession != null) {
                val resumedUri = if (
                    savedSession.bookId?.startsWith(CombinedRoomRepository.SHARED_ID_PREFIX) == true
                ) {
                    // Resolve shared PDFs quietly. If the book is gone or the
                    // token is stale, skip reopening instead of showing an error.
                    try {
                        roomRepository.resolveDocumentUri(
                            "${CombinedRoomRepository.SHARED_DOCUMENT_PREFIX}${savedSession.bookId.orEmpty().removePrefix(CombinedRoomRepository.SHARED_ID_PREFIX)}"
                        )
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        null
                    }
                } else {
                    savedSession.documentUri
                }
                if (resumedUri != null) {
                    documentUri = resumedUri
                    pageNumber = savedSession.currentPage
                    requestedPage = savedSession.currentPage
                    pageRequestId += 1
                    zoom = savedSession.zoom.coerceIn(MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT)
                    lastOpenedBookId = savedSession.bookId
                }
            }
        } catch (error: Exception) {
            Toast.makeText(
                context,
                error.message ?: "The saved PDF could not be reopened.",
                Toast.LENGTH_LONG
            ).show()
        } finally {
            sessionLoaded = true
        }
    }


    LaunchedEffect(
        readingProgressRepository,
        documentUri,
        pageNumber,
        zoom,
        lastOpenedBookId,
        sessionLoaded
    ) {
        val activeUri = documentUri
        if (sessionLoaded && activeUri != null) {
            readingProgressRepository.saveReadingSession(
                ReadingSession(
                    documentUri = activeUri,
                    currentPage = pageNumber,
                    zoom = zoom,
                    bookId = lastOpenedBookId
                )
            )
        }
    }

    LaunchedEffect(
        readingProgressRepository,
        activeBookId,
        pageNumber,
        zoom,
        pageCount,
        sessionLoaded
    ) {
        val bookId = activeBookId
        if (sessionLoaded && bookId != null) {
            readingProgressRepository.saveBookReadingProgress(
                BookReadingProgress(
                    bookId = bookId,
                    currentPage = pageNumber,
                    zoom = zoom,
                    pageCount = pageCount
                )
            )
        }
    }

    val commentsFlow: Flow<List<PageComment>> =
        remember(commentRepository, commentsDocumentUri, pageNumber) {
            if (commentsDocumentUri.isBlank()) flowOf(emptyList())
            else commentRepository.observePageComments(commentsDocumentUri, pageNumber)
        }
    val commentsOnPage by commentsFlow.collectAsState(initial = emptyList())
    val freehandHistoryFlow: Flow<List<FreehandStroke>> =
        remember(
            annotationRepository,
            sharedAnnotationRepository,
            activeBookId,
            sharedBookId,
            pageNumber
        ) {
            val bookId = activeBookId
            val localStrokes: Flow<List<FreehandStroke>> = if (bookId == null) {
                flowOf(emptyList())
            } else {
                annotationRepository.observeFreehandStrokes(bookId, pageNumber)
            }
            val sharedStrokes: Flow<List<FreehandStroke>> =
                if (sharedBookId == null || sharedAnnotationRepository == null) {
                    flowOf(emptyList())
                } else {
                    sharedAnnotationRepository.observeSharedStrokes(sharedBookId, pageNumber)
                }
            combine(localStrokes, sharedStrokes) { local, shared -> local + shared }
        }
    val freehandHistory by freehandHistoryFlow.collectAsState(initial = emptyList())
    val canUndoInk = freehandHistory.any { it.undoneAt == null && it.canEdit }
    val canRedoInk = freehandHistory.any { it.undoneAt != null && it.canEdit }

    fun toggleLastStrokeUndone(undo: Boolean) {
        val bookId = activeBookId ?: return
        val stroke = freehandHistory
            .filter { (it.undoneAt == null) == undo && it.canEdit }
            .maxByOrNull(FreehandStroke::createdAt)
            ?: return
        runReaderAction(if (undo) "The stroke could not be undone." else "The stroke could not be redone.") {
            if (stroke.isShared) {
                requireNotNull(sharedAnnotationRepository)
                    .setSharedStrokeUndone(stroke.id, if (undo) System.currentTimeMillis() else null)
            } else if (undo) {
                annotationRepository.undoLastFreehandStroke(
                    bookId = bookId,
                    pageNumber = pageNumber,
                    undoneAt = System.currentTimeMillis()
                )
            } else {
                annotationRepository.redoLastFreehandStroke(bookId, pageNumber)
            }
        }
    }

    LaunchedEffect(sharedAnnotationRepository, sharedBookId, pageNumber, showHome, documentUri, profile?.username, profile?.displayName) {
        if (
            sharedAnnotationRepository != null &&
            sharedBookId != null &&
            documentUri != null &&
            !showHome
        ) {
            var errorShown = false
            while (true) {
                try {
                    sharedAnnotationRepository.refreshSharedPageComments(sharedBookId, pageNumber)
                    sharedAnnotationRepository.refreshSharedStrokes(sharedBookId, pageNumber)
                    errorShown = false
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    if (!errorShown) {
                        Toast.makeText(
                            context,
                            error.message ?: "Shared annotations could not be refreshed.",
                            Toast.LENGTH_LONG
                        ).show()
                        errorShown = true
                    }
                }
                delay(10_000)
            }
        }
    }

    // Using a toolbar button changes pageRequestId or zoom, which restarts the timer.
    LaunchedEffect(documentUri, controlsVisible, drawingMode, pageRequestId, zoom) {
        if (documentUri != null && controlsVisible && !drawingMode) {
            delay(3_000)
            controlsVisible = false
        }
    }

    BackHandler(enabled = !showHome && documentUri != null && !commentDialogVisible) {
        if (drawingMode) {
            drawingMode = false
            eraserMode = false
        } else {
            showHome = true
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = if (showHome) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surfaceDim
    ) {
        if (!showHome) {
            // Continues the reader top bar behind the status bar.
            Box(
                Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(Alignment.Top)
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            )
        }
        // The home screens place their own bars behind the system bars.
        Box(if (showHome) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding()) {
            if (showHome && !sessionLoaded) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (showHome) {
                HomeScreen(
                    repository = roomRepository,
                    lastOpenedBookId = lastOpenedBookId,
                    lastOpenedDocumentUri = documentUri,
                    profile = profile,
                    guestMode = guestMode,
                    sharedRoomsEnabled = cloudProvider != null,
                    onRequestSignIn = onRequestSignIn,
                    onUpdateDisplayName = onUpdateDisplayName,
                    onUpdateUsername = onUpdateUsername,
                    onChangePassword = onChangePassword,
                    onSignOut = onSignOut,
                    onDeleteAccount = if (cloudProvider != null && onSignOut != null) {
                        {
                            // The server removes the account and its data, then the
                            // app drops the session and returns to the sign-in screen.
                            roomRepository.deleteAccount()
                            onSignOut()
                        }
                    } else {
                        null
                    },
                    selectedRoomId = selectedRoomId,
                    onSelectedRoomIdChange = { selectedRoomId = it },
                    onOpenBook = { book ->
                        isOpeningBook = true
                        scope.launch {
                            try {
                                val resolvedUri = roomRepository.resolveDocumentUri(book.documentUri)
                                val progress = readingProgressRepository.getBookReadingProgress(book.id)
                                activeBookId = book.id
                                activeBookTitle = book.title
                                activeBookCanComment = book.canComment
                                lastOpenedBookId = book.id
                                documentUri = resolvedUri
                                pageNumber = progress?.currentPage ?: 0
                                requestedPage = progress?.currentPage ?: 0
                                pageRequestId += 1
                                zoom = progress?.zoom?.coerceIn(MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT) ?: 100
                                drawingMode = false
                                controlsVisible = true
                                showHome = false
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                Toast.makeText(context, error.message ?: "The PDF could not be opened.", Toast.LENGTH_LONG).show()
                            } finally {
                                isOpeningBook = false
                            }
                        }
                    }
                )
            } else if (!sessionLoaded || documentUri == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                PdfDocument(
                    annotationRepository = annotationRepository,
                    commentRepository = commentRepository,
                    sharedAnnotationRepository = sharedAnnotationRepository,
                    sharedBookId = sharedBookId,
                    bookId = activeBookId.orEmpty(),
                    uri = Uri.parse(documentUri),
                    commentDocumentUri = commentsDocumentUri,
                    requestedPage = requestedPage,
                    pageRequestId = pageRequestId,
                    zoom = zoom,
                    drawingMode = drawingMode && canEditCurrentBook,
                    showAnnotations = showAnnotations,
                    highlighterMode = highlighterMode,
                    eraserMode = eraserMode,
                    penColor = penColor,
                    highlightColor = highlightColor,
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceDim),
                    onCommentOnText = if (canEditCurrentBook) {
                        { selectedPage, selectedText ->
                            pageNumber = selectedPage
                            commentDraft = ""
                            commentAnchorText = selectedText
                            editingCommentId = null
                            commentDialogVisible = true
                            controlsVisible = true
                        }
                    } else {
                        null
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
                        zoom = targetZoom.roundToInt().coerceIn(MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT)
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
                    modifier = Modifier.align(Alignment.TopCenter),
                    enter = fadeIn() + slideInVertically { -it },
                    exit = fadeOut() + slideOutVertically { -it }
                ) {
                    if (drawingMode) {
                        DrawingTopBar(
                            pageNumber = pageNumber,
                            pageCount = pageCount,
                            canUndo = canUndoInk,
                            canRedo = canRedoInk,
                            onUndo = { toggleLastStrokeUndone(undo = true) },
                            onRedo = { toggleLastStrokeUndone(undo = false) },
                            onDone = {
                                drawingMode = false
                                eraserMode = false
                            }
                        )
                    } else {
                        ReaderTopBar(
                            bookTitle = activeBookTitle,
                            pageNumber = pageNumber,
                            pageCount = pageCount,
                            showAnnotations = showAnnotations,
                            onToggleAnnotations = { showAnnotations = !showAnnotations },
                            onOpenHome = {
                                drawingMode = false
                                eraserMode = false
                                showHome = true
                            },
                            onAddComment = {
                                commentDraft = ""
                                commentAnchorText = null
                                editingCommentId = null
                                commentDialogVisible = true
                            }
                        )
                    }
                }
                AnimatedVisibility(
                    visible = controlsVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn() + slideInVertically { it },
                    exit = fadeOut() + slideOutVertically { it }
                ) {
                    if (drawingMode) {
                        DrawingBottomBar(
                            highlighterMode = highlighterMode,
                            eraserMode = eraserMode,
                            penColor = penColor,
                            highlightColor = highlightColor,
                            onSelectPen = { highlighterMode = false; eraserMode = false },
                            onSelectHighlighter = { highlighterMode = true; eraserMode = false },
                            onSelectEraser = { eraserMode = true },
                            onPenColor = { penColor = it },
                            onHighlightColor = { highlightColor = it }
                        )
                    } else {
                        ReaderBottomBar(
                            pageNumber = pageNumber,
                            pageCount = pageCount,
                            canDraw = canEditCurrentBook,
                            onPrevious = {
                                requestedPage = (pageNumber - 1).coerceAtLeast(0)
                                pageRequestId += 1
                            },
                            onNext = {
                                requestedPage = (pageNumber + 1).coerceAtMost(pageCount - 1)
                                pageRequestId += 1
                            },
                            zoom = zoom,
                            onZoomOut = { zoom = (zoom - 25).coerceAtLeast(MIN_ZOOM_PERCENT) },
                            onZoomIn = { zoom = (zoom + 25).coerceAtMost(MAX_ZOOM_PERCENT) },
                            onResetZoom = { zoom = 100 },
                            onGoToPage = {
                                goToPageInput = (pageNumber + 1).toString()
                                goToPageDialogVisible = true
                            },
                            onStartDrawing = {
                                highlighterMode = false
                                eraserMode = false
                                drawingMode = true
                                controlsVisible = true
                            }
                        )
                    }
                }
            }
            if (isOpeningBook) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }

    if (commentDialogVisible && !showHome) {
        PageCommentsSheet(
            pageNumber = pageNumber,
            commentsOnPage = commentsOnPage,
            isSharedRoom = sharedBookId != null,
            canAddComment = sharedBookId == null || activeBookCanComment,
            currentUserDisplayName = profile?.displayName.orEmpty(),
            currentUserUsername = profile?.username.orEmpty(),
            commentDraft = commentDraft,
            quotedText = commentAnchorText,
            editingCommentId = editingCommentId,
            editCommentDraft = editCommentDraft,
            onCommentDraftChange = { commentDraft = it },
            onRemoveQuote = { commentAnchorText = null },
            onEditCommentDraftChange = { editCommentDraft = it },
            onStartEditing = { comment ->
                editCommentDraft = comment.content
                editingCommentId = comment.id
            },
            onCancelEditing = { editingCommentId = null },
            onSaveEdit = { comment, editedText ->
                runReaderAction("The comment could not be updated.") {
                    commentRepository.editPageComment(
                        commentId = comment.id,
                        content = editedText,
                        updatedAt = System.currentTimeMillis(),
                        isShared = comment.isShared
                    )
                    editingCommentId = null
                }
            },
            onRequestDelete = { commentToDelete = it },
            onAddComment = { newComment ->
                if (documentUri != null && newComment.isNotEmpty()) {
                    runReaderAction("The comment could not be saved.") {
                        commentRepository.addPageComment(
                            documentUri = commentsDocumentUri,
                            pageNumber = pageNumber,
                            anchorText = commentAnchorText,
                            content = newComment
                        )
                        commentDraft = ""
                        commentAnchorText = null
                    }
                }
            },
            onDismiss = {
                commentDialogVisible = false
                commentAnchorText = null
                editingCommentId = null
            }
        )
    }

    if (goToPageDialogVisible && !showHome) {
        val targetPage = goToPageInput.toIntOrNull()
        AlertDialog(
            onDismissRequest = { goToPageDialogVisible = false },
            title = { Text("Go to page") },
            text = {
                OutlinedTextField(
                    value = goToPageInput,
                    onValueChange = { input ->
                        goToPageInput = input.filter(Char::isDigit).take(pageCount.toString().length)
                    },
                    label = { Text("Page (1–$pageCount)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(
                    enabled = targetPage != null && targetPage in 1..pageCount,
                    onClick = {
                        targetPage?.let { page ->
                            requestedPage = (page - 1).coerceIn(0, pageCount - 1)
                            pageRequestId += 1
                            goToPageDialogVisible = false
                        }
                    }
                ) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { goToPageDialogVisible = false }) { Text("Cancel") }
            }
        )
    }

    commentToDelete?.let { comment ->
        DeleteCommentDialog(
            onConfirm = {
                runReaderAction("The comment could not be deleted.") {
                    commentRepository.softDeletePageComment(
                        commentId = comment.id,
                        deletedAt = System.currentTimeMillis(),
                        isShared = comment.isShared
                    )
                    if (editingCommentId == comment.id) editingCommentId = null
                    commentToDelete = null
                }
            },
            onDismiss = { commentToDelete = null }
        )
    }
}
