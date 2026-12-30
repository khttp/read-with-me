package com.example.musamer.ui.reader

import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.example.musamer.R
import com.example.musamer.domain.model.PageComment
import com.example.musamer.ui.components.InitialsAvatar
import com.example.musamer.ui.theme.OnQuoteHighlightDark
import com.example.musamer.ui.theme.OnQuoteHighlightLight
import com.example.musamer.ui.theme.QuoteHighlightDark
import com.example.musamer.ui.theme.QuoteHighlightLight
import kotlinx.coroutines.launch

/** The longest comment the server accepts in a shared room. */
private const val MAX_SHARED_COMMENT_LENGTH = 2000
private const val COLLAPSED_COMMENT_LINES = 6
/** Saving a new comment sets both dates, a few milliseconds apart. */
private const val EDITED_AFTER_MS = 1000L
private const val MAX_SHEET_HEIGHT_FRACTION = 0.85f

/**
 * Absorbs what is left of an upward scroll when the list reaches its end. Without this, the bottom
 * sheet receives the leftover speed and bounces without settling. Scrolling down is not affected,
 * so the sheet can still be dragged closed.
 */
private object KeepSheetStillAtListEnd : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0f) Offset(0f, available.y) else Offset.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (available.y < 0f) Velocity(0f, available.y) else Velocity.Zero
}

/** Comments on one page. The list scrolls and the input stays at the bottom of the sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageCommentsSheet(
    pageNumber: Int,
    commentsOnPage: List<PageComment>,
    isSharedRoom: Boolean,
    canAddComment: Boolean,
    currentUserDisplayName: String,
    currentUserUsername: String,
    commentDraft: String,
    quotedText: String?,
    editingCommentId: Long?,
    editCommentDraft: String,
    onCommentDraftChange: (String) -> Unit,
    onRemoveQuote: () -> Unit,
    onEditCommentDraftChange: (String) -> Unit,
    onStartEditing: (PageComment) -> Unit,
    onCancelEditing: () -> Unit,
    onSaveEdit: (PageComment, String) -> Unit,
    onRequestDelete: (PageComment) -> Unit,
    onAddComment: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val previewedAuthor = remember { mutableStateOf<CommentAuthorPreview?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val maxLength = if (isSharedRoom) MAX_SHARED_COMMENT_LENGTH else Int.MAX_VALUE

    // Show a comment that was just added.
    var shownCount by remember { mutableIntStateOf(commentsOnPage.size) }
    LaunchedEffect(commentsOnPage.size) {
        if (commentsOnPage.size > shownCount) {
            listState.animateScrollToItem(commentsOnPage.lastIndex)
        }
        shownCount = commentsOnPage.size
    }
    // Keep the last visible comment above the keyboard and the growing input. An open editor
    // scrolls itself into view.
    val isEditing by rememberUpdatedState(editingCommentId != null)
    LaunchedEffect(listState) {
        var lastHeight = 0
        snapshotFlow { listState.layoutInfo.viewportSize.height }.collect { height ->
            if (lastHeight > 0 && height > 0 && !isEditing) {
                listState.dispatchRawDelta((lastHeight - height).toFloat())
            }
            lastHeight = height
        }
    }
    val authors = commentsOnPage.map { it.authorUsername }.distinct()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        // As tall as its comments, up to most of the screen. Then the list scrolls.
        val maxHeight = with(LocalDensity.current) {
            (LocalWindowInfo.current.containerSize.height * MAX_SHEET_HEIGHT_FRACTION).toDp()
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .imePadding()
                .nestedScroll(KeepSheetStillAtListEnd)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Page ${pageNumber + 1} comments",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDismiss) { Text("Close") }
            }
            if (commentsOnPage.isEmpty()) {
                Text(
                    text = "No comments on this page yet.",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(commentsOnPage, key = { _, comment -> comment.id }) { index, comment ->
                        val author = CommentAuthorPreview(
                            displayName = comment.authorDisplayName.ifBlank {
                                currentUserDisplayName.ifBlank { "You" }
                            },
                            username = comment.authorUsername.ifBlank {
                                if (comment.isShared) "" else currentUserUsername
                            }
                        )
                        CommentRow(
                            comment = comment,
                            author = author,
                            avatarColorIndex = authors.indexOf(comment.authorUsername),
                            editDraft = editCommentDraft.takeIf { editingCommentId == comment.id },
                            maxLength = maxLength,
                            onAuthorClick = { previewedAuthor.value = author },
                            onEditDraftChange = onEditCommentDraftChange,
                            onStartEditing = { onStartEditing(comment) },
                            onCancelEditing = onCancelEditing,
                            onSaveEdit = { onSaveEdit(comment, it) },
                            onRequestDelete = { onRequestDelete(comment) },
                            onCollapse = { scope.launch { listState.scrollToItem(index) } }
                        )
                    }
                }
            }
            // While a comment is being edited, its own field is the only input.
            if (editingCommentId == null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (canAddComment) {
                    CommentComposer(
                        draft = commentDraft,
                        quotedText = quotedText,
                        supportingText = if (isSharedRoom) "Shared with this room" else "Saved on this device",
                        maxLength = maxLength,
                        onDraftChange = onCommentDraftChange,
                        onRemoveQuote = onRemoveQuote,
                        onAdd = onAddComment
                    )
                } else {
                    Text(
                        text = "You can view comments here. Adding comments requires edit permission.",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    previewedAuthor.value?.let { author ->
        AlertDialog(
            onDismissRequest = { previewedAuthor.value = null },
            title = { Text("User profile") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    InitialsAvatar(
                        name = author.displayName,
                        size = 64.dp,
                        textStyle = MaterialTheme.typography.headlineSmall
                    )
                    Text(author.displayName, style = MaterialTheme.typography.titleMedium)
                    if (author.username.isNotBlank()) {
                        Text(
                            text = "@${author.username}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { previewedAuthor.value = null }) { Text("Close") }
            }
        )
    }
}

/**
 * A chat bubble. Only authors can edit a comment, so editable comments are the reader's own:
 * they sit on the right, and holding one opens its menu.
 */
@Composable
private fun CommentRow(
    comment: PageComment,
    author: CommentAuthorPreview,
    avatarColorIndex: Int,
    editDraft: String?,
    maxLength: Int,
    onAuthorClick: () -> Unit,
    onEditDraftChange: (String) -> Unit,
    onStartEditing: () -> Unit,
    onCancelEditing: () -> Unit,
    onSaveEdit: (String) -> Unit,
    onRequestDelete: () -> Unit,
    onCollapse: () -> Unit
) {
    val quote = comment.anchorText?.takeIf(String::isNotBlank)
    if (editDraft != null) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            quote?.let { QuotedText(it) }
            CommentEditor(editDraft, maxLength, onEditDraftChange, onCancelEditing, onSaveEdit)
        }
        return
    }

    val isOwn = comment.canEdit
    val date = commentDateLabel(comment)
    Row(
        // Leaves a gap on the left of long comments, so they still read as the reader's own.
        modifier = Modifier.fillMaxWidth().padding(start = if (isOwn) 40.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (isOwn) Alignment.End else Alignment.Start)
    ) {
        if (!isOwn) {
            val (avatarColor, avatarContentColor) = avatarColors(avatarColorIndex)
            InitialsAvatar(
                name = author.displayName,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClickLabel = "View profile", onClick = onAuthorClick),
                size = 32.dp,
                textStyle = MaterialTheme.typography.titleSmall,
                containerColor = avatarColor,
                contentColor = avatarContentColor
            )
        }
        Column(
            modifier = Modifier.weight(1f, fill = false).widthIn(max = 320.dp),
            horizontalAlignment = if (isOwn) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CommentBubble(isOwn, onEdit = onStartEditing, onDelete = onRequestDelete) {
                quote?.let { QuotedText(it) }
                CommentText(comment.content, onCollapse)
            }
            Text(
                text = if (isOwn) date else "${author.displayName} · $date",
                modifier = Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CommentBubble(
    isOwn: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    var pressPosition by remember { mutableStateOf(IntOffset.Zero) }
    // The small corner points at the author's side.
    val shape = if (isOwn) {
        RoundedCornerShape(20.dp, 4.dp, 20.dp, 20.dp)
    } else {
        RoundedCornerShape(4.dp, 20.dp, 20.dp, 20.dp)
    }
    val holdForMenu = if (isOwn) {
        Modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { position ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        pressPosition = position.round()
                        menuExpanded = true
                    }
                )
            }
            // Screen readers announce and trigger the same action.
            .semantics(mergeDescendants = true) {
                onLongClick(label = "Edit or delete") {
                    menuExpanded = true
                    true
                }
            }
    } else {
        Modifier
    }
    Surface(
        shape = shape,
        color = if (isOwn) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (isOwn) colors.onPrimaryContainer else colors.onSurface
    ) {
        Box(holdForMenu) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    // As wide as the longest line, so right-to-left text can start at the right edge.
                    .width(IntrinsicSize.Max),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content
            )
            // Opens at the finger, because a long comment can be taller than the screen.
            Box(Modifier.offset { pressPosition }) {
                CommentMenu(
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    onEdit = onEdit,
                    onDelete = onDelete
                )
            }
        }
    }
}

@Composable
private fun commentDateLabel(comment: PageComment): String {
    val context = LocalContext.current
    return remember(comment.createdAt, comment.updatedAt) {
        val added = commentDate(
            createdAt = comment.createdAt,
            now = System.currentTimeMillis(),
            timeFormat = AndroidDateFormat.getTimeFormat(context)
        )
        if (comment.updatedAt - comment.createdAt > EDITED_AFTER_MS) "$added · Edited" else added
    }
}

@Composable
private fun CommentMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Edit") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_draw), contentDescription = null) },
            onClick = {
                onDismiss()
                onEdit()
            }
        )
        DropdownMenuItem(
            text = { Text("Delete") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
            colors = MenuDefaults.itemColors(
                textColor = MaterialTheme.colorScheme.error,
                leadingIconColor = MaterialTheme.colorScheme.error
            ),
            onClick = {
                onDismiss()
                onDelete()
            }
        )
    }
}

/** Shows the first lines of a long comment until the reader asks for the rest. */
@Composable
private fun CommentText(content: String, onCollapse: () -> Unit) {
    var expanded by rememberSaveable(content) { mutableStateOf(false) }
    var isLong by remember(content) { mutableStateOf(false) }
    Text(
        text = content,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodyMedium.inContentDirection(),
        maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_COMMENT_LINES,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) isLong = it.hasVisualOverflow }
    )
    if (isLong || expanded) {
        Text(
            text = if (expanded) "Show less" else "Show more",
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button) {
                    expanded = !expanded
                    if (!expanded) onCollapse()
                }
                .padding(vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Lays out Arabic and other right-to-left text correctly, whatever the app language is. */
private fun TextStyle.inContentDirection(): TextStyle = copy(textDirection = TextDirection.Content)

/** Text from the page, on a highlighter background. */
@Composable
private fun QuotedText(text: String, modifier: Modifier = Modifier) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Text(
        text = "“${text.trim()}”",
        modifier = modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(if (isDark) QuoteHighlightDark else QuoteHighlightLight)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic
        ).inContentDirection(),
        color = if (isDark) OnQuoteHighlightDark else OnQuoteHighlightLight,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun CommentEditor(
    draft: String,
    maxLength: Int,
    onDraftChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: (String) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val tooLong = draft.trim().length > maxLength
    OutlinedTextField(
        value = draft,
        onValueChange = onDraftChange,
        textStyle = LocalTextStyle.current.inContentDirection(),
        label = { Text("Edit comment") },
        maxLines = 6,
        isError = tooLong,
        supportingText = if (tooLong) {
            { Text(lengthMessage(draft, maxLength)) }
        } else {
            null
        },
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
    ) {
        TextButton(onClick = onCancel) { Text("Cancel") }
        FilledTonalButton(
            enabled = draft.isNotBlank() && !tooLong,
            onClick = { onSave(draft.trim()) }
        ) { Text("Save") }
    }
}

@Composable
private fun CommentComposer(
    draft: String,
    quotedText: String?,
    supportingText: String,
    maxLength: Int,
    onDraftChange: (String) -> Unit,
    onRemoveQuote: () -> Unit,
    onAdd: (String) -> Unit
) {
    val tooLong = draft.trim().length > maxLength
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (!quotedText.isNullOrBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { QuotedText(quotedText) }
                TextButton(onClick = onRemoveQuote) { Text("Remove") }
            }
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                textStyle = LocalTextStyle.current.inContentDirection(),
                placeholder = { Text("Add a comment") },
                maxLines = 5,
                isError = tooLong,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = draft.isNotBlank() && !tooLong,
                onClick = { onAdd(draft.trim()) },
                modifier = Modifier.height(56.dp)
            ) { Text("Add") }
        }
        Text(
            text = if (tooLong) lengthMessage(draft, maxLength) else supportingText,
            modifier = Modifier.padding(start = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (tooLong) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

private fun lengthMessage(draft: String, maxLength: Int): String =
    "Too long: ${draft.trim().length} of $maxLength characters"

/** People on the same page get different colors, until the three container colors run out. */
@Composable
private fun avatarColors(index: Int): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (index.mod(3)) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.secondaryContainer to colors.onSecondaryContainer
    }
}

private data class CommentAuthorPreview(
    val displayName: String,
    val username: String
)

@Composable
internal fun DeleteCommentDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete comment?") },
        text = { Text("This comment will be removed from the page.") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
