package dev.trophy.app.ui.exercises

import dev.trophy.app.data.WeightUnit
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.trophy.app.data.ProgressPoint
import dev.trophy.app.ui.common.Format
import dev.trophy.app.ui.common.LocalWeightUnit
import dev.trophy.app.ui.theme.LocalDarkTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Chart roles. Series slots 1 (blue) and 2 (orange), each stepped for its surface. */
private data class ChartColors(
    val topSet: Color,
    val e1rm: Color,
    val grid: Color,
    val axis: Color,
    val ink: Color,
    val inkMuted: Color,
)

private val LightChart = ChartColors(
    topSet = Color(0xFF257DE0),
    e1rm = Color(0xFFF47230),
    grid = Color(0xFFE7E7E7),
    axis = Color(0xFFC2C2C2),
    ink = Color(0xFF191919),
    inkMuted = Color(0xFF666666),
)

private val DarkChart = ChartColors(
    topSet = Color(0xFF338CED),
    e1rm = Color(0xFFE76624),
    grid = Color(0xFF303030),
    axis = Color(0xFF474747),
    ink = Color(0xFFEFEFEF),
    inkMuted = Color(0xFF9C9C9C),
)

/**
 * Top-set weight and estimated 1RM per session, both on one shared axis in the user's unit.
 * Tap or drag to inspect a session; the readout lists both series.
 */
@Composable
fun ProgressChart(points: List<ProgressPoint>, modifier: Modifier = Modifier) {
    val colors = if (LocalDarkTheme.current) DarkChart else LightChart
    val unit = LocalWeightUnit.current
    val measurer = rememberTextMeasurer()
    val surface = MaterialTheme.colorScheme.background
    var selected by remember(points) { mutableStateOf(points.lastIndex) }
    val selectedPoint = points.getOrNull(selected)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendItem("Top set", colors.topSet)
            LegendItem("Est. 1RM", colors.e1rm)
        }
        Text(
            selectedPoint?.let {
                "${Format.date(it.startedAt)}: top set ${Format.weightWithUnit(it.topWeightKg, unit)} · e1RM ${Format.weightWithUnit(it.bestE1rmKg, unit)}"
            } ?: "",
            style = MaterialTheme.typography.bodyMedium,
        )
        val description = "Progress chart over ${points.size} sessions. " + (
            selectedPoint?.let { "Latest top set ${Format.weightWithUnit(points.last().topWeightKg, unit)}." } ?: ""
            )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .semantics { contentDescription = description }
                .pointerInput(points) {
                    detectTapGestures { offset -> selected = nearestIndex(offset.x, points.size, size.width.toFloat()) }
                }
                .pointerInput(points) {
                    detectDragGestures { change, _ ->
                        selected = nearestIndex(change.position.x, points.size, size.width.toFloat())
                    }
                },
        ) {
            drawChart(points, selected, unit, colors, surface, measurer)
        }
    }
}

@Composable
private fun LegendItem(label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val LEFT_GUTTER = 44f
private const val BOTTOM_GUTTER = 8f

private fun plotX(index: Int, count: Int, width: Float): Float {
    val plotWidth = width - LEFT_GUTTER - 12f
    return if (count <= 1) LEFT_GUTTER + plotWidth / 2 else LEFT_GUTTER + plotWidth * index / (count - 1)
}

private fun nearestIndex(x: Float, count: Int, width: Float): Int =
    (0 until count).minByOrNull { abs(plotX(it, count, width) - x) } ?: 0

/** Rounds the axis to a step of 5, 10, 20, 25, 50 or 100 (kg or lb) so ticks are readable. */
internal fun axisRange(values: List<Double>): Triple<Double, Double, Double> {
    val min = values.min()
    val max = values.max()
    val span = (max - min).coerceAtLeast(10.0)
    val step = listOf(5.0, 10.0, 20.0, 25.0, 50.0, 100.0).first { span / it <= 4 }
    val low = (floor(min / step) * step - if (min == max) step else 0.0).coerceAtLeast(0.0)
    val high = ceil(max / step) * step + if (min == max) step else 0.0
    return Triple(low, high, step)
}

private fun DrawScope.drawChart(
    points: List<ProgressPoint>,
    selected: Int,
    unit: WeightUnit,
    colors: ChartColors,
    surface: Color,
    measurer: TextMeasurer,
) {
    if (points.isEmpty()) return
    // Plot in the display unit so the axis steps are round numbers in that unit.
    val topSets = points.map { unit.fromKg(it.topWeightKg) }
    val e1rms = points.map { unit.fromKg(it.bestE1rmKg) }
    val values = topSets + e1rms
    val (low, high, step) = axisRange(values)
    val top = 8f
    val bottom = size.height - BOTTOM_GUTTER
    fun y(v: Double) = (bottom - (v - low) / (high - low) * (bottom - top)).toFloat()
    val tickStyle = TextStyle(color = colors.inkMuted, fontSize = 11.sp)

    // Recessive grid with tick labels; the baseline is slightly stronger.
    var tick = low
    while (tick <= high + 1e-6) {
        val ty = y(tick)
        drawLine(if (tick == low) colors.axis else colors.grid, Offset(LEFT_GUTTER, ty), Offset(size.width, ty), strokeWidth = 1f)
        val label = measurer.measure(Format.weight(unit.toKg(tick), unit), tickStyle)
        drawText(label, topLeft = Offset(LEFT_GUTTER - 6f - label.size.width, ty - label.size.height / 2f))
        tick += step
    }

    // Crosshair on the selected session.
    val sx = plotX(selected, points.size, size.width)
    drawLine(colors.axis, Offset(sx, top), Offset(sx, bottom), strokeWidth = 1.5f)

    drawSeries(e1rms, colors.e1rm, surface, ::y, selected)
    drawSeries(topSets, colors.topSet, surface, ::y, selected)
}

private fun DrawScope.drawSeries(values: List<Double>, color: Color, ring: Color, y: (Double) -> Float, selected: Int) {
    val path = Path()
    values.forEachIndexed { i, v ->
        val x = plotX(i, values.size, size.width)
        if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
    }
    if (values.size > 1) {
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    values.forEachIndexed { i, v ->
        val center = Offset(plotX(i, values.size, size.width), y(v))
        val radius = if (i == selected || values.size == 1) 5.dp.toPx() else 0f
        if (radius > 0f) {
            drawCircle(ring, radius + 2.dp.toPx(), center)
            drawCircle(color, radius, center)
        }
    }
}
