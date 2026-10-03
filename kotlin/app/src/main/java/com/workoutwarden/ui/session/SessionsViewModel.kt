package com.workoutwarden.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchNewestWeekId
import com.workoutwarden.data.fetchPlanDays
import com.workoutwarden.data.fetchWeekById
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

data class SessionsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val weekId: Long? = null,
    val title: String = "",
    /** Pages: the plan days of the shown week's plan. */
    val days: List<PlanDay> = emptyList(),
    val initialPage: Int = 0,
    /** Bumped on every load — the screen re-creates its pager state, so new route args win. */
    val generation: Int = 0,
)

/** The Sessions tab: which week (requested, else the newest of the active plan — created
 * when the plan has none yet, like RN), which pages, which page first. */
class SessionsViewModel(
    private val container: AppContainer,
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(SessionsUiState())
    val state: StateFlow<SessionsUiState> = _state.asStateFlow()

    fun load(requestedWeekId: Long, requestedDay: Int) {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.weekId == null) }
            try {
                val (week, days) = container.withDb { db ->
                    val week = if (requestedWeekId > 0) {
                        checkNotNull(fetchWeekById(db, requestedWeekId)) { "Week $requestedWeekId not found" }
                    } else {
                        val planId = checkNotNull(fetchActivePlanId(db)) { "No active plan" }
                        checkNotNull(fetchWeekById(db, fetchNewestWeekId(db, planId) ?: createWeek(db, planId)))
                    }
                    // Pages come from the week's own plan: a START into a week of a plan that
                    // was switched away meanwhile still shows that week's days.
                    week to fetchPlanDays(db, week.planId)
                }
                _state.update {
                    it.copy(
                        loading = false,
                        error = null,
                        weekId = week.id,
                        title = sessionWeekTitle(week, clock().zone),
                        days = days,
                        initialPage = initialDayPage(days, week, requestedDay),
                        generation = it.generation + 1,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** After a Finish/Update Day in one of the pages: the date range in the title changes;
     * pages and generation stay (the pager must not jump). */
    fun refreshTitle() {
        val weekId = _state.value.weekId ?: return
        viewModelScope.launch {
            try {
                val week = container.withDb { fetchWeekById(it, weekId) } ?: return@launch
                _state.update { it.copy(title = sessionWeekTitle(week, clock().zone)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Cosmetic refresh — the next visit reloads anyway.
            }
        }
    }
}
