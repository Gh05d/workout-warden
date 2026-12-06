package com.workoutwarden.ui.statistics

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors

/** The Statistics ViewModel, scoped to the Activity instead of the nav entry: the
 * dashboard and its detail routes are different back-stack entries and must share one
 * snapshot, and the chosen range has to survive tab switches. */
@Composable
fun statisticsViewModel(): StatisticsViewModel {
    val container = LocalAppContainer.current
    val owner = checkNotNull(LocalActivity.current as? ComponentActivity) { "Statistics needs a ComponentActivity" }
    return viewModel(viewModelStoreOwner = owner) { StatisticsViewModel(container) }
}

@Composable
fun StatsMessage(text: String) {
    Text(text, color = WardenColors.muted, fontSize = 12.sp, letterSpacing = 1.4.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))
}

/** Dashboard: range switch, four tiles with the change against the period before,
 * stacked bars over plans and activities, all-time records, and one row per activity
 * and exercise leading to its detail route. */
@Composable
fun StatisticsScreen(openExercise: (String) -> Unit, openActivity: (String) -> Unit, openRecords: () -> Unit) {
    val vm = statisticsViewModel()
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val dash = s.dashboard
    when {
        s.error != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) { ErrorBanner("Couldn't load statistics", s.error!!) }
        s.loading || dash == null -> FullScreenLoading()
        else -> Column(
            Modifier.fillMaxSize().background(WardenColors.cream).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RangeSwitch(s.range, vm::setRange)
            if (s.data?.isEmpty != false) {
                StatsMessage("Nothing logged yet.")
            } else {
                TilesGrid(dash.tiles)
                ChartCard(dash.chartTitle, dash.chart, s.unit, s.selectedBar, vm::setUnit, vm::toggleBar)
                if (s.records.isNotEmpty()) RecordsCard(s.records, openExercise, openActivity, openRecords)
                if (dash.activities.isNotEmpty()) ActivitiesCard(dash.activities, openActivity)
                if (dash.exercises.isNotEmpty()) ExercisesCard(dash.exercises, openExercise)
            }
        }
    }
}
