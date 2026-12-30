package com.example.musamer.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.musamer.R

@Composable
internal fun ReaderTopBar(
    bookTitle: String,
    pageNumber: Int,
    pageCount: Int,
    showAnnotations: Boolean,
    onToggleAnnotations: () -> Unit,
    onOpenHome: () -> Unit,
    onAddComment: () -> Unit
) {
    val annotationVisibilityDescription = stringResource(
        if (showAnnotations) R.string.hide_annotations else R.string.show_annotations
    )

    ReaderTopBarContainer(
        title = bookTitle.ifBlank { "Document" },
        pageNumber = pageNumber,
        pageCount = pageCount,
        rowPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        leadingContent = {
            IconButton(
                onClick = onOpenHome,
                modifier = Modifier.semantics { contentDescription = "Close book" }
            ) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
            }
        },
        titlePadding = PaddingValues(horizontal = 4.dp),
        trailingContent = {
            IconButton(
                onClick = onAddComment,
                modifier = Modifier.semantics { contentDescription = "Open page comments" }
            ) {
                Icon(painterResource(R.drawable.ic_comment), contentDescription = null)
            }
            IconButton(
                onClick = onToggleAnnotations,
                modifier = Modifier.semantics {
                    contentDescription = annotationVisibilityDescription
                }
            ) {
                Icon(
                    painter = painterResource(
                        if (showAnnotations) R.drawable.ic_visibility
                        else R.drawable.ic_visibility_off
                    ),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    )
}

@Composable
internal fun ReaderBottomBar(
    pageNumber: Int,
    pageCount: Int,
    canDraw: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    zoom: Int,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onResetZoom: () -> Unit,
    onGoToPage: () -> Unit,
    onStartDrawing: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (zoom != 100) {
            Surface(
                onClick = onResetZoom,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                shadowElevation = 3.dp,
                modifier = Modifier.semantics { contentDescription = "Reset zoom to 100%" }
            ) {
                Text(
                    text = "$zoom% · Reset",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
        ReaderFloatingPill(shape = CircleShape) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrevious, enabled = pageNumber > 0) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Previous page")
                }
                Text(
                    text = "${pageNumber + 1} / ${pageCount.takeIf { it > 0 } ?: "…"}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable(onClickLabel = "Go to page", onClick = onGoToPage)
                        .padding(vertical = 14.dp)
                )
                IconButton(
                    onClick = onNext,
                    enabled = pageCount > 0 && pageNumber < pageCount - 1
                ) {
                    Icon(painterResource(R.drawable.ic_arrow_forward), contentDescription = "Next page")
                }
                IconButton(onClick = onZoomOut, enabled = zoom > MIN_ZOOM_PERCENT) {
                    Icon(painterResource(R.drawable.ic_zoom_out), contentDescription = "Zoom out")
                }
                IconButton(onClick = onZoomIn, enabled = zoom < MAX_ZOOM_PERCENT) {
                    Icon(painterResource(R.drawable.ic_zoom_in), contentDescription = "Zoom in")
                }
                if (canDraw) {
                    FilledIconButton(
                        onClick = onStartDrawing,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_draw),
                            contentDescription = "Open pen and highlighter tools"
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DrawingTopBar(
    pageNumber: Int,
    pageCount: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onDone: () -> Unit
) {
    ReaderTopBarContainer(
        title = "Drawing",
        pageNumber = pageNumber,
        pageCount = pageCount,
        rowPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        leadingContent = {
        },
        titlePadding = PaddingValues(0.dp),
        trailingContent = {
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
            Spacer(Modifier.width(4.dp))
            FilledTonalButton(
                onClick = onDone,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
            ) { Text("Done") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DrawingBottomBar(
    highlighterMode: Boolean,
    eraserMode: Boolean,
    penColor: Int,
    highlightColor: Int,
    onSelectPen: () -> Unit,
    onSelectHighlighter: () -> Unit,
    onSelectEraser: () -> Unit,
    onPenColor: (Int) -> Unit,
    onHighlightColor: (Int) -> Unit
) {
    ReaderFloatingPill(shape = RoundedCornerShape(28.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val selectedIndex = when {
                eraserMode -> 2
                highlighterMode -> 1
                else -> 0
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedIndex == 0,
                    onClick = onSelectPen,
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                    label = { Text("Pen") }
                )
                SegmentedButton(
                    selected = selectedIndex == 1,
                    onClick = onSelectHighlighter,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                    label = { Text("Marker") }
                )
                SegmentedButton(
                    selected = selectedIndex == 2,
                    onClick = onSelectEraser,
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                    modifier = Modifier.semantics {
                        contentDescription = "Erase pen or highlighter strokes"
                    },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_eraser),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Eraser") }
                )
            }
            if (eraserMode) {
                Text(
                    text = "Drag across a stroke to erase it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            } else if (highlighterMode) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HIGHLIGHT_COLORS.forEach { color ->
                        ColorSwatch(
                            color = color,
                            selected = highlightColor == color,
                            onClick = { onHighlightColor(color) }
                        )
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PEN_COLORS.forEachIndexed { index, color ->
                        ColorSwatch(
                            color = color,
                            selected = penColor == color,
                            onClick = { onPenColor(color) },
                            modifier = Modifier.semantics {
                                contentDescription = "${PEN_COLOR_NAMES[index]} pen color"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderTopBarContainer(
    title: String,
    pageNumber: Int,
    pageCount: Int,
    rowPadding: PaddingValues,
    titlePadding: PaddingValues,
    leadingContent: @Composable RowScope.() -> Unit,
    trailingContent: @Composable RowScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(rowPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leadingContent()
            Column(modifier = Modifier.weight(1f).padding(titlePadding)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Page ${pageNumber + 1} of ${pageCount.takeIf { it > 0 } ?: "…"}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            trailingContent()
        }
    }
}

@Composable
private fun ReaderFloatingPill(
    shape: Shape,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        shape = shape,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        content = { Column(content = content) }
    )
}

@Composable
private fun ColorSwatch(
    color: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.size(34.dp).clickable(onClick = onClick),
        shape = CircleShape,
        color = Color.Transparent,
        border = if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(if (selected) 4.dp else 2.dp),
            shape = CircleShape,
            color = Color(color)
        ) {}
    }
}
