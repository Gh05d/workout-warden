package com.workoutwarden.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors
import java.time.LocalDate

/** Shared shell of the statistics detail routes: they read the snapshot of the shared
 * ViewModel and refresh it on entry. */
@Composable
internal fun StatsDetailFrame(modifier: Modifier = Modifier, content: @Composable ColumnScope.(StatsData, LocalDate) -> Unit) {
    val vm = statisticsViewModel()
    val s by vm.state.collectAsStateWithLifecycle()
    // Every entry, like the dashboard: a tab switch restores this route as it was, and a
    // session finished in between must show up. load() keeps the old data visible.
    LaunchedEffect(Unit) { vm.load() }
    val data = s.data
    when {
        s.error != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) { ErrorBanner("Couldn't load statistics", s.error!!) }
        data == null -> FullScreenLoading()
        else -> Column(modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content(data, s.today)
        }
    }
}

@Composable
internal fun DetailHeading(name: String, line: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(name, color = WardenColors.ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
        if (line != null) Text(line, color = WardenColors.muted, fontSize = 11.sp, letterSpacing = 1.4.sp, style = TabularNums)
    }
}

/** One exercise over its whole history: the day's best weight (or reps), per local day. */
@Composable
fun ExerciseDetailScreen(slug: String) {
    StatsDetailFrame { data, today ->
        val detail = remember(data, slug, today) { exerciseDetail(data, slug, today) }
        when {
            detail == null -> StatsMessage("No data.")
            else -> {
                DetailHeading(detail.name, detail.record)
                if (detail.series.points.isEmpty()) {
                    StatsMessage("No data recorded for this exercise yet.")
                } else {
                    StatsChart(detail.series, Modifier.weight(1f))
                }
            }
        }
    }
}
