package com.workoutwarden.ui.home

import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.celebration.SOUND_SETTING_KEY
import com.workoutwarden.celebration.soundEnabledFromSetting
import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.HomeSummary
import com.workoutwarden.data.Plan
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivities
import com.workoutwarden.data.fetchActivityHeatmapData
import com.workoutwarden.data.fetchHeatmapData
import com.workoutwarden.data.fetchHomeSummary
import com.workoutwarden.data.fetchPlanDays
import com.workoutwarden.data.fetchPlans
import com.workoutwarden.data.fetchProfile
import com.workoutwarden.data.fetchTodayKcal
import com.workoutwarden.data.getSetting
import com.workoutwarden.data.setActivePlanId
import com.workoutwarden.data.setSetting
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.completedScheduledWeekdays
import com.workoutwarden.domain.weekdaySetFromLabels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.Year
import com.workoutwarden.data.saveProfile as saveProfileRows

data class HomeUiState(
    val loading: Boolean = true,
    /** Banner text: load failure or "no active plan". */
    val error: String? = null,
    val summary: HomeSummary? = null,
    val plans: List<Plan> = emptyList(),
    val heat: Map<String, HeatmapDatum> = emptyMap(),
    val planDays: List<PlanDay> = emptyList(),
    val activityHeat: Map<String, List<ActivityDayEntry>> = emptyMap(),
    val activities: List<Activity> = emptyList(),
    val profile: UserProfile? = null,
    val todayKcal: Int = 0,
    val soundOn: Boolean = true,
    val today: LocalDate,
    val zone: ZoneId,
    val scheduledWeekdays: Set<Int> = emptySet(),
    val completedWeekdays: Set<Int> = emptySet(),
    val busy: Boolean = false,
    val toast: String? = null,
    val toastIsError: Boolean = false,
    val profileError: String? = null,
) {
    /** Built once per state, not on every read during recomposition. */
    val slugOf: (Long) -> String? = activities.associate { it.id to it.slug }::get
}

sealed interface HomeEvent {
    data class OpenSessions(val weekId: Long, val dayIndex: Int) : HomeEvent

    data object ProfileSaved : HomeEvent

    data object PlanSwitched : HomeEvent
}

private const val NO_PLAN =
    "No active plan found. The database might be missing its 'active_plan_id' setting — " +
        "try re-importing your data below, or close and re-open the app to re-seed."

class HomeViewModel(
    private val container: AppContainer,
    /** Asked on every load: the ViewModel outlives a timezone change (the user travels),
     * and SQLite's 'localtime' already follows the new zone. */
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(clock().let { HomeUiState(today = LocalDate.now(it), zone = it.zone) })
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val _events = Channel<HomeEvent>(Channel.BUFFERED)
    val events: Flow<HomeEvent> = _events.receiveAsFlow()

    private data class Snapshot(
        val summary: HomeSummary?,
        val plans: List<Plan>,
        val heat: Map<String, HeatmapDatum>,
        val activityHeat: Map<String, List<ActivityDayEntry>>,
        val activities: List<Activity>,
        val profile: UserProfile?,
        val todayKcal: Int,
        val planDays: List<PlanDay>,
        val soundOn: Boolean,
    )

    private fun read(db: SQLiteDatabase, today: LocalDate): Snapshot {
        val from = heatmapFrom(today).toString()
        val summary = fetchHomeSummary(db)
        return Snapshot(
            summary = summary,
            plans = fetchPlans(db),
            heat = fetchHeatmapData(db, from),
            activityHeat = fetchActivityHeatmapData(db, from),
            activities = fetchActivities(db),
            profile = fetchProfile(db),
            todayKcal = fetchTodayKcal(db, today.toString()),
            planDays = summary?.let { fetchPlanDays(db, it.activePlan.id) }.orEmpty(),
            soundOn = soundEnabledFromSetting(getSetting(db, SOUND_SETTING_KEY)),
        )
    }

    /** The one Home fetch — also the self-heal path: an imported DB missing its
     * active_plan_id or seeds gets initDB re-run once, then is read again. */
    fun load() {
        viewModelScope.launch {
            val clock = clock()
            val today = LocalDate.now(clock)
            _state.update { it.copy(loading = it.summary == null, today = today, zone = clock.zone) }
            try {
                var snap = container.withDb { read(it, today) }
                if (snap.summary == null) {
                    container.reinitialize()
                    snap = container.withDb { read(it, today) }
                }
                val scheduled = weekdaySetFromLabels(snap.planDays.map { it.weekdayLabel })
                val completed = completedScheduledWeekdays(snap.summary?.currentWeek?.sessions.orEmpty(), snap.planDays, today, clock.zone)
                _state.update {
                    it.copy(
                        loading = false,
                        error = if (snap.summary == null) NO_PLAN else null,
                        summary = snap.summary,
                        plans = snap.plans,
                        heat = snap.heat,
                        planDays = snap.planDays,
                        activityHeat = snap.activityHeat,
                        activities = snap.activities,
                        profile = snap.profile,
                        todayKcal = snap.todayKcal,
                        soundOn = snap.soundOn,
                        scheduledWeekdays = scheduled,
                        completedWeekdays = completed,
                    )
                }
                // An imported DB can carry another switch value than the one applied at start.
                container.celebrationAudio.setEnabled(snap.soundOn)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = "Couldn't load Home: ${e.message}") }
            }
        }
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.message ?: e.javaClass.simpleName, toastIsError = true, busy = false) }
            }
        }
    }

    fun selectPlan(planId: Long) = act {
        container.withDb { setActivePlanId(it, planId) }
        _events.send(HomeEvent.PlanSwitched)
        load()
    }

    /** Creates the next week of the active plan and opens its first session. */
    fun createNextWeek() = act {
        val planId = _state.value.summary?.activePlan?.id ?: return@act
        val summary = container.withDb { db ->
            createWeek(db, planId)
            fetchHomeSummary(db)
        }
        load()
        val week = summary?.currentWeek
        val next = summary?.nextSession
        if (week != null && next != null) _events.send(HomeEvent.OpenSessions(week.id, next.dayIndex))
    }

    /** Errors stay inside the open profile sheet ([HomeUiState.profileError]). */
    fun saveProfile(profile: UserProfile) {
        viewModelScope.launch {
            _state.update { it.copy(profileError = null) }
            try {
                container.withDb { saveProfileRows(it, profile, Year.now(clock()).value) }
                _events.send(HomeEvent.ProfileSaved)
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(profileError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun clearProfileError() = _state.update { it.copy(profileError = null) }

    fun toggleSound() = act {
        val next = !_state.value.soundOn
        _state.update { it.copy(soundOn = next) }
        container.celebrationAudio.setEnabled(next)
        container.withDb { setSetting(it, SOUND_SETTING_KEY, if (next) "1" else "0") }
    }

    fun exportBackup(open: () -> OutputStream) = act {
        _state.update { it.copy(busy = true) }
        try {
            // Opening a content URI can block (cloud providers) — on IO, never on Main.
            withContext(container.io) { open() }.use { container.exportDatabase(it) }
            _state.update { it.copy(busy = false, toast = "Database exported", toastIsError = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, toast = "Export failed: ${e.message}", toastIsError = true) }
        }
    }

    /** A wrong file ([ImportRejected]) and an I/O failure both end as a toast; the
     * live database is untouched in both cases. */
    fun importBackup(open: () -> InputStream) = act {
        _state.update { it.copy(busy = true) }
        try {
            container.importDatabase(withContext(container.io) { open() })
            _state.update { it.copy(busy = false, toast = "Database imported", toastIsError = false) }
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, toast = "Import failed: ${e.message}", toastIsError = true) }
        }
    }

    fun clearToast() = _state.update { it.copy(toast = null) }
}
