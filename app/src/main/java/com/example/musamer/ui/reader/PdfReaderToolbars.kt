package com.example.musamer.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.musamer.R
import com.example.musamer.ui.components.AppBrandNameText
import com.example.musamer.ui.components.AppLogo

@Composable
internal fun ReaderTopBar(
    bookTitle: String,
    pageNumber: Int,
    pageCount: Int,
    showAnnotations: Boolean,
    canEdit: Boolean,
    onToggleAnnotations: () -> Unit,
    onOpenHome: () -> Unit,
    onAddComment: () -> Unit,
    onToggleDrawing: () -> Unit
) {
    val annotationVisibilityDescription = stringResource(
        if (showAnnotations) R.string.hide_annotations else R.string.show_annotations
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenHome,
                    modifier = Modifier.semantics { contentDescription = "Open home screen" }
                ) {
                    Icon(painterResource(R.drawable.ic_home), contentDescription = null)
                }
                AppLogo(Modifier.size(28.dp))
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    AppBrandNameText(
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = bookTitle.ifBlank { "Document" },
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
                if (canEdit) {
                    IconButton(
                        onClick = onAddComment,
                        modifier = Modifier.semantics { contentDescription = "Add page comment" }
                    ) {
                        Icon(painterResource(R.drawable.ic_comment), contentDescription = null)
                    }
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
                if (canEdit) {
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
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
internal fun ReaderBottomBar(
    pageNumber: Int,
    pageCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    zoom: Int,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onGoToPage: () -> Unit = {}
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        shape = CircleShape,
        shadowElevation = 6.dp,
        tonalElevation = 4.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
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
                Text(
                    text = "${pageNumber + 1} / ${pageCount.takeIf { it > 0 } ?: "…"}",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier
                        .clickable(onClick = onGoToPage)
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                        .semantics { contentDescription = "Go to page" }
                )
                IconButton(
                    onClick = onNext,
                    enabled = pageCount > 0 && pageNumber < pageCount - 1,
                    modifier = Modifier.semantics { contentDescription = "Next page" }
                ) {
                    Icon(painterResource(R.drawable.ic_arrow_forward), contentDescription = null)
                }
            }
            VerticalDivider(
                modifier = Modifier.height(24.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onZoomOut, enabled = zoom > 50) {
                    Icon(painterResource(R.drawable.ic_zoom_out), contentDescription = "Zoom out")
                }
                Text(
                    text = "$zoom%",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum"
                    )
                )
                IconButton(onClick = onZoomIn, enabled = zoom < 250) {
                    Icon(painterResource(R.drawable.ic_zoom_in), contentDescription = "Zoom in")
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppLogo(Modifier.size(28.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AppBrandNameText(
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("Drawing", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Page ${pageNumber + 1} of ${pageCount.takeIf { it > 0 } ?: "…"}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                Spacer(Modifier.width(4.dp))
                FilledTonalButton(
                    onClick = onDone,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                ) { Text("Done") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
    }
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
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 6.dp,
        tonalElevation = 4.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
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
