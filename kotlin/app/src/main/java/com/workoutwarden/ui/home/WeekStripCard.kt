package com.workoutwarden.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.theme.diagonalBandsBrush

/** CurrentWeekStrip.tsx — renders a [StripModel] (all decisions live in stripModel()). */
@Composable
fun WeekStripCard(model: StripModel) {
    WardenCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("This week", Modifier.weight(1f))
            model.counter?.let { Text(it, color = WardenColors.muted, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (cell in model.cells) {
                    val fillBrush = diagonalBandsBrush(cell.fill)
                    val railBrush = diagonalBandsBrush(cell.rail)
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .background(cell.background)
                            .then(if (fillBrush != null) Modifier.background(fillBrush) else Modifier)
                            .border(if (cell.isToday) 1.5.dp else 1.dp, if (cell.isToday) WardenColors.ink else cell.border),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (cell.rail.isNotEmpty() || cell.mark == "✓") {
                            Box(
                                Modifier.align(Alignment.CenterStart).width(3.dp).fillMaxHeight()
                                    .background(cell.border)
                                    .then(if (railBrush != null) Modifier.background(railBrush) else Modifier),
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(cell.label, color = cell.labelColor, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
                            Text(cell.mark, color = cell.markColor, fontSize = 12.sp, lineHeight = 14.sp)
                        }
                    }
                }
            }
            model.progress?.let { pct ->
                Box(Modifier.fillMaxWidth().height(3.dp).background(WardenColors.rule)) {
                    Box(Modifier.fillMaxWidth(pct).fillMaxHeight().background(model.accent))
                }
            }
        }
    }
}
