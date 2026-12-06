package com.workoutwarden.ui.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors

/** One activity over its whole history: totals, a chart with a metric switch that only
 * offers what has data, and the most visited spots. */
@Composable
fun ActivityDetailScreen(slug: String) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    StatsDetailFrame(Modifier.verticalScroll(rememberScrollState())) { data, _ ->
        val detail = remember(data, slug) { activityDetail(data, slug) }
        if (detail == null) {
            StatsMessage("No data.")
            return@StatsDetailFrame
        }
        DetailHeading(detail.name, detail.header)
        val metric = detail.metrics.firstOrNull { it.name == chosen } ?: detail.metrics.firstOrNull()
        if (metric != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (m in detail.metrics) StatsChip(m.label, on = m == metric) { chosen = m.name }
            }
            val series = remember(data, slug, metric) { activitySeries(data, slug, metric) }
            if (series.points.isNotEmpty()) StatsChart(series, Modifier.height(260.dp))
        }
        if (detail.spots.isNotEmpty()) {
            WardenCard(padding = 12.dp, gap = 8.dp) {
                SectionLabel("Spots")
                for (spot in detail.spots) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(spot.name, color = WardenColors.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${spot.count}×", color = WardenColors.muted, fontSize = 12.sp, style = TabularNums)
                        if (spot.rating != null) Text(spot.rating, color = WardenColors.muted, fontSize = 12.sp, style = TabularNums)
                    }
                }
            }
        }
    }
}
