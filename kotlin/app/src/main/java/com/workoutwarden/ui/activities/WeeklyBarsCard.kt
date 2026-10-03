package com.workoutwarden.ui.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.domain.WeekBar
import com.workoutwarden.domain.activityColor
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors
import java.util.Locale

private val BAR_AREA = 96.dp

/** ActivityWeeklyBars.tsx: last 8 ISO weeks, stacked minutes per activity (coloured by
 * slug), timed hours above, "W30" below. Untimed sessions add a plinth (weeklyBarData). */
@Composable
fun WeeklyBarsCard(bars: List<WeekBar>, slugOf: (Long) -> String?) {
    val max = maxOf(bars.maxOfOrNull { it.totalMinutes } ?: 0, 1)
    WardenCard {
        SectionLabel("Hours / week")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            for (bar in bars) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.BottomCenter) {
                        if (bar.timedMinutes > 0) {
                            Text(String.format(Locale.ROOT, "%.1f", bar.timedMinutes / 60.0), fontSize = 9.sp, color = WardenColors.muted, style = TabularNums)
                        }
                    }
                    Column(Modifier.fillMaxWidth().height(BAR_AREA), verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.Bottom)) {
                        val heights = stackedHeights(bar.segments.map { it.minutes }, max, BAR_AREA.value)
                        bar.segments.forEachIndexed { i, seg ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(heights[i].dp)
                                    .background(activityColor(slugOf(seg.activityId)).fg),
                            )
                        }
                    }
                    Text(bar.label, fontSize = 8.sp, color = WardenColors.faint, letterSpacing = 0.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
