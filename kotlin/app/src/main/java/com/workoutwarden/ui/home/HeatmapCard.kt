package com.workoutwarden.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.domain.WEEKDAY_LABELS
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.theme.diagonalBandsBrush

private val GAP = 2.dp
private val AXIS_WIDTH = 20.dp
private val AXIS_GAP = 6.dp

/** HeatmapCard.tsx — renders a [HeatmapModel]. The cell size comes from the measured
 * inner width (BoxWithConstraints), so no chrome constant can be forgotten. The RN
 * left-to-right stagger is one shared progress clock instead of 112 animations. */
@Composable
fun HeatmapCard(model: HeatmapModel) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(model.rows.first().first().key) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(675, easing = LinearEasing))
    }
    WardenCard {
        SectionLabel("Activity")
        if (model.isEmpty) {
            Text(
                "No training logged yet — your heatmap will grow as you go.",
                color = WardenColors.muted,
                fontSize = 13.sp,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        } else {
            Row(Modifier.fillMaxWidth()) {
                Stat("Current streak", "${model.streak} ${if (model.streak == 1) "week" else "weeks"}", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(40.dp).background(WardenColors.rule))
                Stat("Last 30 days", "${model.last30} / 30", Modifier.weight(1f).padding(start = 12.dp))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cell = ((maxWidth - AXIS_WIDTH - AXIS_GAP - GAP * (HEATMAP_WEEKS - 1)) / HEATMAP_WEEKS).coerceAtLeast(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(AXIS_GAP)) {
                Column(Modifier.width(AXIS_WIDTH), verticalArrangement = Arrangement.spacedBy(GAP)) {
                    for (label in WEEKDAY_LABELS) {
                        Box(Modifier.size(AXIS_WIDTH, cell), contentAlignment = Alignment.CenterEnd) {
                            Text(label, color = WardenColors.faint, fontSize = 8.sp, letterSpacing = 0.5.sp)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                    model.rows.forEachIndexed { rowIdx, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                            row.forEachIndexed { weekIdx, c ->
                                val delay = weekIdx * 25f + rowIdx * 3f
                                val brush = diagonalBandsBrush(c.colors)
                                Box(
                                    Modifier
                                        .size(cell)
                                        // Read in the draw phase: the 675 ms fade-in redraws, it doesn't recompose 112 cells.
                                        .graphicsLayer { alpha = ((progress.value * 675f - delay) / 280f).coerceIn(0f, 1f) }
                                        .then(
                                            when {
                                                c.isFuture -> Modifier
                                                brush != null -> Modifier.background(c.colors.first()).background(brush)
                                                else -> Modifier.background(c.colors.firstOrNull() ?: HEAT_EMPTY)
                                            },
                                        )
                                        .then(if (c.isToday) Modifier.border(1.5.dp, WardenColors.ink) else Modifier),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (model.legend.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                for (e in model.legend) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(12.dp).background(e.color))
                        Text(e.name, color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label.uppercase(), color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
        Text(value, color = WardenColors.ink, fontSize = 22.sp, letterSpacing = 0.5.sp, fontWeight = FontWeight.Bold)
    }
}
