package com.workoutwarden.ui.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors
import java.time.LocalDate
import kotlin.math.min

/** Hand-drawn chart (spec: Canvas, no chart library): bars per training day in primary,
 * an ink line + dots across their tops, y from 0 with round ticks, x by elapsed time. */
@Composable
fun StatsChart(series: ChartSeries, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = WardenColors.muted, fontSize = 10.sp)
    val points = series.points
    val first = points.first().date
    val last = points.last().date
    val ticks = yTicks(points.maxOf { it.value }, wholeSteps = series.metric == Metric.REPS)
    val gap = minGapFraction(points)
    val top = ticks.last()
    Canvas(modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(12.dp)) {
        val yLabels = ticks.map { measurer.measure(yLabel(it, series.metric), labelStyle) }
        val axisWidth = yLabels.maxOf { it.size.width } + 8.dp.toPx()
        val edge = 16.dp.toPx() // keeps the first/last bar off the axis and the border
        val plotLeft = axisWidth + edge
        val plotRight = size.width - edge
        val plotTop = 8.dp.toPx()
        val plotBottom = size.height - 20.dp.toPx()
        fun y(v: Double) = plotBottom - (v / top).toFloat() * (plotBottom - plotTop)
        fun x(d: LocalDate) = plotLeft + xFraction(d, first, last) * (plotRight - plotLeft)

        ticks.forEachIndexed { i, t ->
            val ty = y(t)
            drawLine(WardenColors.rule, Offset(axisWidth, ty), Offset(size.width, ty), strokeWidth = 1.dp.toPx())
            val label = yLabels[i]
            drawText(label, topLeft = Offset(axisWidth - 8.dp.toPx() - label.size.width, ty - label.size.height / 2f))
        }
        // Narrower than the closest two training days, or neighbours merge into one block.
        val closest = (gap ?: 1f) * (plotRight - plotLeft)
        val barWidth = min(14.dp.toPx(), closest * 0.6f).coerceAtLeast(2.dp.toPx())
        for (p in points) {
            val by = y(p.value)
            drawRect(WardenColors.primary, topLeft = Offset(x(p.date) - barWidth / 2, by), size = Size(barWidth, plotBottom - by))
        }
        if (points.size > 1) {
            val path = Path()
            points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.date), y(p.value)) else path.lineTo(x(p.date), y(p.value)) }
            drawPath(path, WardenColors.ink, style = Stroke(width = 2.dp.toPx()))
        }
        for (p in points) drawCircle(WardenColors.ink, radius = 3.dp.toPx(), center = Offset(x(p.date), y(p.value)))
        for (d in xLabelDates(points)) {
            val label = measurer.measure(formatXLabel(d, first, last), labelStyle)
            val lx = (x(d) - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
            drawText(label, topLeft = Offset(lx, plotBottom + 4.dp.toPx()))
        }
    }
}
