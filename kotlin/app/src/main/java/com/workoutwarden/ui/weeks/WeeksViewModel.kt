package com.workoutwarden.ui.weeks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchAllWeeks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.ZoneId
import com.workoutwarden.data.deleteWeek as deleteWeekRows

data class WeeksUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val activePlanId: Long? = null,
    val sections: List<MonthSection> = emptyList(),
    val currentWeekId: Long? = null,
    val updating: Boolean = false,
    val refreshing: Boolean = false,
    val toast: String? = null,
    val toastIsError: Boolean = false,
    val zone: ZoneId,
)

class WeeksViewModel(
    private val container: AppContainer,
    /** Asked on every reload — the zone can change while the ViewModel lives. */
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(WeeksUiState(zone = clock().zone))
    val state: StateFlow<WeeksUiState> = _state.asStateFlow()

    private suspend fun reloadWeeks() {
        val (planId, weeks) = container.withDb { db -> fetchActivePlanId(db) to fetchAllWeeks(db) }
        val zone = clock().zone
        _state.update {
            it.copy(
                activePlanId = planId,
                zone = zone,
                sections = groupWeeksByMonth(weeks, zone),
                currentWeekId = currentWeekId(weeks),
            )
        }
    }

    /** Runs a user action; a failure becomes an error toast and clears the spinners. */
    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                _state.update { it.copy(toast = msg, toastIsError = true, updating = false, refreshing = false) }
            }
        }
    }

    /** Called on every (re)entry of the tab; the spinner only shows on the first load. */
    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.sections.isEmpty() && it.activePlanId == null) }
            try {
                reloadWeeks()
                _state.update { it.copy(loading = false, loadError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, loadError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun refresh() = act {
        _state.update { it.copy(refreshing = true) }
        reloadWeeks()
        _state.update { it.copy(refreshing = false) }
    }

    fun addWeek() = act {
        val planId = _state.value.activePlanId ?: return@act
        _state.update { it.copy(updating = true) }
        container.withDb { createWeek(it, planId) }
        reloadWeeks()
        _state.update { it.copy(updating = false, toast = "Added new week", toastIsError = false) }
    }

    fun deleteWeek(id: Long) = act {
        container.withDb { deleteWeekRows(it, id) }
        reloadWeeks()
    }

    fun clearToast() = _state.update { it.copy(toast = null) }
}
