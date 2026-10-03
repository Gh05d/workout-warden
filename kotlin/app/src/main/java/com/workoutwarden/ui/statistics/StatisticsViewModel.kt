package com.workoutwarden.ui.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.ExerciseRef
import com.workoutwarden.data.KcalTotals
import com.workoutwarden.data.fetchAllExerciseSlugs
import com.workoutwarden.data.fetchExerciseStats
import com.workoutwarden.data.fetchKcalTotals
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StatisticsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val exercises: List<ExerciseRef> = emptyList(),
    val kcal: KcalTotals? = null,
    val selected: ExerciseRef? = null,
    val series: ChartSeries? = null,
)

class StatisticsViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(StatisticsUiState())
    val state: StateFlow<StatisticsUiState> = _state.asStateFlow()

    private fun guarded(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Every entry: kcal totals change whenever a session/activity is saved (RN refreshed
     * them on focus for exactly that reason); the selected chart is re-read too. */
    fun load() = guarded {
        val selected = _state.value.selected
        val (exercises, kcal, stats) = container.withDb { db ->
            Triple(fetchAllExerciseSlugs(db), fetchKcalTotals(db), selected?.let { fetchExerciseStats(db, it.slug) })
        }
        _state.update { it.copy(loading = false, error = null, exercises = exercises, kcal = kcal, series = stats?.let(::chartSeries) ?: it.series) }
    }

    fun select(ref: ExerciseRef) = guarded {
        val stats = container.withDb { fetchExerciseStats(it, ref.slug) }
        _state.update { it.copy(selected = ref, series = chartSeries(stats)) }
    }
}
