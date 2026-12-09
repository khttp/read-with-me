package com.example.CollaporativeReading.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

internal const val FREEHAND_STROKE_COLOR = 0xFF1565C0.toInt()
internal const val FREEHAND_STROKE_WIDTH_RATIO = 0.005f
internal const val HIGHLIGHT_STROKE_WIDTH_RATIO = 0.035f
internal const val HIGHLIGHT_YELLOW = 0x66FFE16A
internal const val HIGHLIGHT_MINT = 0x6656C99A
internal const val HIGHLIGHT_PINK = 0x66F48FB1
internal val PEN_COLORS = listOf(
    FREEHAND_STROKE_COLOR,
    0xFF212121.toInt(),
    0xFFD32F2F.toInt(),
    0xFF388E3C.toInt(),
    0xFF7B1FA2.toInt(),
    0xFFEF6C00.toInt()
)
internal val PEN_COLOR_NAMES = listOf("Blue", "Black", "Red", "Green", "Purple", "Orange")
internal val HIGHLIGHT_COLORS = listOf(HIGHLIGHT_YELLOW, HIGHLIGHT_MINT, HIGHLIGHT_PINK)

internal fun Offset.toNormalized(width: Int, height: Int) = Offset(
    x = (x / width.toFloat()).coerceIn(0f, 1f),
    y = (y / height.toFloat()).coerceIn(0f, 1f)
)

internal fun encodePoints(points: List<Offset>): String =
    points.joinToString(";") { "${it.x},${it.y}" }

internal fun decodePoints(serialized: String): List<Offset> =
    serialized.split(';').mapNotNull { point ->
        val coordinates = point.split(',')
        if (coordinates.size != 2) return@mapNotNull null
        val x = coordinates[0].toFloatOrNull() ?: return@mapNotNull null
        val y = coordinates[1].toFloatOrNull() ?: return@mapNotNull null
        Offset(x, y)
    }

internal fun DrawScope.drawFreehandStroke(points: List<Offset>, color: Int, widthRatio: Float) {
    if (points.isEmpty()) return
    val scaledPoints = points.map { Offset(it.x * size.width, it.y * size.height) }
    val lineWidth = (size.width * widthRatio).coerceAtLeast(2f)
    if (scaledPoints.size == 1) {
        drawCircle(Color(color), radius = lineWidth / 2, center = scaledPoints.first())
        return
    }
    val path = Path().apply {
        moveTo(scaledPoints.first().x, scaledPoints.first().y)
        scaledPoints.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(
        path = path,
        color = Color(color),
        style = Stroke(width = lineWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}
