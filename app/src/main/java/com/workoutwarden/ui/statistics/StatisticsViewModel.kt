package com.workoutwarden.ui.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.fetchStatsSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

data class StatisticsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val today: LocalDate,
    /** The whole history bucketed by local day; the detail routes derive from it too. */
    val data: StatsData? = null,
    val range: StatsRange = StatsRange.W12,
    val unit: ChartUnit = ChartUnit.HOURS,
    /** Index into dashboard.chart.bars of the tapped bar. */
    val selectedBar: Int? = null,
    val dashboard: Dashboard? = null,
    /** All-time, independent of [range]. */
    val records: List<Record> = emptyList(),
)

/** One instance for the Statistics tab and its detail routes (Activity-scoped, see
 * statisticsViewModel()): the range survives tab switches and a detail screen reads
 * the snapshot the dashboard already loaded. */
class StatisticsViewModel(
    private val container: AppContainer,
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(StatisticsUiState(today = LocalDate.now(clock())))
    val state: StateFlow<StatisticsUiState> = _state.asStateFlow()

    /** Every entry of the tab: a session or activity saved elsewhere must show up.
     * Range and unit stay; the bar selection goes (its week may have changed). */
    fun load() {
        viewModelScope.launch {
            try {
                val now = clock()
                val today = LocalDate.now(now)
                val data = statsData(container.withDb { fetchStatsSnapshot(it) }, now.zone)
                _state.update {
                    it.copy(
                        loading = false,
                        error = null,
                        today = today,
                        data = data,
                        selectedBar = null,
                        dashboard = dashboard(data, it.range, it.unit, today),
                        records = records(data, today),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun setRange(range: StatsRange) = _state.update {
        it.copy(range = range, selectedBar = null, dashboard = it.data?.let { d -> dashboard(d, range, it.unit, it.today) })
    }

    /** The bars keep their buckets, so the selection stays. */
    fun setUnit(unit: ChartUnit) = _state.update {
        it.copy(unit = unit, dashboard = it.data?.let { d -> dashboard(d, it.range, unit, it.today) })
    }

    fun toggleBar(index: Int) = _state.update { it.copy(selectedBar = if (it.selectedBar == index) null else index) }
}
