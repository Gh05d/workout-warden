package com.workoutwarden.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.domain.formatKcal
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors

/** Statistics.tsx: exercise picker, kcal totals card, chart of max weight (or reps). */
@Composable
fun StatisticsScreen() {
    val container = LocalAppContainer.current
    val vm: StatisticsViewModel = viewModel { StatisticsViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.load() }
    when {
        s.loading -> FullScreenLoading()
        s.error != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) { ErrorBanner("Couldn't load statistics", s.error!!) }
        else -> Column(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).clickable { picking = true }.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    s.selected?.name ?: "SELECT AN EXERCISE",
                    color = if (s.selected == null) WardenColors.faint else WardenColors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = if (s.selected == null) 1.4.sp else 0.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Icon(painterResource(R.drawable.ic_expand_more), contentDescription = "Choose exercise", tint = WardenColors.primary, modifier = Modifier.size(20.dp))
            }
            s.kcal?.takeIf { it.total > 0 }?.let { k ->
                Column(Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("TOTAL BURNED", fontSize = 11.sp, letterSpacing = 2.sp, color = WardenColors.faint, modifier = Modifier.weight(1f))
                        Text("~${formatKcal(k.total)} KCAL", fontSize = 13.sp, letterSpacing = 1.4.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold, style = TabularNums)
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text("TRAINING ~${formatKcal(k.training)}", fontSize = 10.sp, letterSpacing = 1.sp, color = WardenColors.muted, style = TabularNums, modifier = Modifier.weight(1f))
                        Text("ACTIVITIES ~${formatKcal(k.activities)}", fontSize = 10.sp, letterSpacing = 1.sp, color = WardenColors.muted, style = TabularNums)
                    }
                }
            }
            val series = s.series
            when {
                s.chartError != null -> ErrorBanner("Couldn't load the chart", s.chartError!!)
                series != null && series.points.isEmpty() -> Text(
                    "No data recorded for this exercise yet.",
                    color = WardenColors.muted,
                    fontSize = 12.sp,
                    letterSpacing = 1.4.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                )
                series != null && series.points.isNotEmpty() -> StatsChart(series, Modifier.weight(1f))
            }
        }
    }
    if (picking) {
        ExercisePickerSheet(
            exercises = s.exercises,
            selected = s.selected,
            onSelect = {
                vm.select(it)
                picking = false
            },
            onClose = { picking = false },
        )
    }
}
