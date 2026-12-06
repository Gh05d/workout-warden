package com.workoutwarden.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.ui.theme.WardenColors

/** Every all-time record, in the dashboard card's order and row layout. */
@Composable
fun RecordsScreen(openExercise: (String) -> Unit, openActivity: (String) -> Unit) {
    val vm = statisticsViewModel()
    val s by vm.state.collectAsStateWithLifecycle()
    StatsDetailFrame { _, _ ->
        if (s.records.isEmpty()) {
            StatsMessage("No records yet.")
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
            ) {
                itemsIndexed(s.records, key = { _, r -> r.title }) { i, r -> RecordRow(r, first = i == 0, openExercise, openActivity) }
            }
        }
    }
}
