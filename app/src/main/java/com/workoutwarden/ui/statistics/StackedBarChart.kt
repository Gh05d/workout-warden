package com.workoutwarden.ui.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.domain.activityColor
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.theme.WardenColors
import kotlin.math.min

/** One colour per source, never blended: plans warm, activities cool (Palette.kt). */
fun sourceColor(source: Source): Color = when (source) {
    is Source.PlanSource -> planColor(source.planId).fg
    is Source.ActivitySource -> activityColor(source.slug).fg
}

private const val DIMMED = 0.3f

/** Hand-drawn stacked bars (Canvas, no chart library): one slot per bar, oldest left,
 * hard-edged segments bottom-up in the model's order. A tap anywhere in a slot selects
 * its bar; while one is selected the others dim. */
@Composable
fun StackedBarChart(chart: StackChart, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = WardenColors.faint, fontSize = 9.sp, letterSpacing = 1.sp)
    val count = chart.bars.size
    val select by rememberUpdatedState(onSelect)
    Canvas(
        modifier.fillMaxWidth().pointerInput(count) {
            detectTapGestures { pos -> if (count > 0) select((pos.x / (size.width.toFloat() / count)).toInt().coerceIn(0, count - 1)) }
        },
    ) {
        if (count == 0) return@Canvas
        val labelHeight = 16.dp.toPx()
        val plotBottom = size.height - labelHeight
        val slot = size.width / count
        val barWidth = min(slot * 0.7f, 28.dp.toPx()).coerceAtLeast(1.dp.toPx())
        drawLine(WardenColors.rule, Offset(0f, plotBottom), Offset(size.width, plotBottom), strokeWidth = 1.dp.toPx())
        val step = barLabelStep(count)
        chart.bars.forEachIndexed { i, bar ->
            val alpha = if (selected == null || selected == i) 1f else DIMMED
            val left = slot * i + (slot - barWidth) / 2
            var y = plotBottom
            if (chart.max > 0) {
                for (segment in bar.segments) {
                    val h = (segment.value / chart.max).toFloat() * plotBottom
                    y -= h
                    drawRect(sourceColor(segment.source), topLeft = Offset(left, y), size = Size(barWidth, h), alpha = alpha)
                }
            }
            if ((count - 1 - i) % step == 0) {
                val label = measurer.measure(bar.label, labelStyle)
                val lx = (slot * i + (slot - label.size.width) / 2).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f))
                drawText(label, topLeft = Offset(lx, plotBottom + 4.dp.toPx()), alpha = alpha)
            }
        }
    }
}
