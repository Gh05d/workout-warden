package com.workoutwarden.ui.session

import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.celebration.DayEvent
import com.workoutwarden.celebration.FinishOutcome
import com.workoutwarden.celebration.WeekEvent
import com.workoutwarden.celebration.finishOutcome
import com.workoutwarden.data.ExerciseHistory
import com.workoutwarden.data.Opt
import com.workoutwarden.data.Session
import com.workoutwarden.data.SetPatch
import com.workoutwarden.data.Week
import com.workoutwarden.data.fetchExerciseHistory
import com.workoutwarden.data.fetchWeekById
import com.workoutwarden.data.finishSession
import com.workoutwarden.data.setSessionExerciseFinished
import com.workoutwarden.data.updateSet
import com.workoutwarden.domain.Parsed
import com.workoutwarden.domain.parseDecimal
import com.workoutwarden.domain.parseWholeNumber
import com.workoutwarden.domain.plainNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Year
import java.time.ZoneId

/** What the two text fields of one set show — may be a partial/invalid input. */
data class SetFields(val reps: String, val weight: String)

data class SessionUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val week: Week? = null,
    val session: Session? = null,
    val history: Map<Long, ExerciseHistory> = emptyMap(),
    /** sessionExerciseId → finished, live (ahead of its DB write). */
    val finished: Map<Long, Boolean> = emptyMap(),
    /** sessionExerciseId → card open. Finished cards collapse (RN Accordion closed={finished}). */
    val expanded: Map<Long, Boolean> = emptyMap(),
    /** setId → field texts. */
    val fields: Map<Long, SetFields> = emptyMap(),
    val busy: Boolean = false,
    val toast: String? = null,
    val toastIsError: Boolean = false,
    /** Successful Finish/Update Day presses — the Sessions tab refreshes its week title on change. */
    val finishCount: Int = 0,
    val zone: ZoneId,
)

/** One day of one week (Sessions pager page or the session detail route). */
class SessionViewModel(
    private val container: AppContainer,
    private val weekId: Long,
    private val dayIndex: Int,
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(SessionUiState(zone = clock().zone))
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    /** Every DB access of this screen, in the order the user acted: a fast typist's "8"
     * must never commit after "82", and Finish must see the last MARK COMPLETE. Mutex
     * waiters are served first come, first served. */
    private val writes = Mutex()

    private fun fail(e: Exception) =
        _state.update { it.copy(busy = false, toast = e.message ?: e.javaClass.simpleName, toastIsError = true) }

    private fun write(block: (SQLiteDatabase) -> Unit) {
        viewModelScope.launch {
            try {
                // NonCancellable: closing the screen (viewModelScope cancelled) must not drop a
                // keystroke that is still queued behind the previous one.
                withContext(NonCancellable) { writes.withLock { container.withDb(block) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.session == null, zone = clock().zone) }
            try {
                val (week, history) = writes.withLock {
                    container.withDb { db ->
                        val week = fetchWeekById(db, weekId)
                        val session = week?.sessions?.firstOrNull { it.dayIndex == dayIndex }
                        val history = session?.let { s -> fetchExerciseHistory(db, s.exercises.map { it.exerciseId }, s.id) }.orEmpty()
                        week to history
                    }
                }
                val session = week?.sessions?.firstOrNull { it.dayIndex == dayIndex }
                if (session == null) {
                    _state.update { it.copy(loading = false, error = "Session not found") }
                    return@launch
                }
                _state.update { s ->
                    s.copy(
                        loading = false,
                        error = null,
                        week = week,
                        session = session,
                        history = history,
                        finished = session.exercises.associate { it.id to it.finished },
                        expanded = session.exercises.associate { it.id to (s.expanded[it.id] ?: !it.finished) },
                        fields = session.exercises.flatMap { it.sets }.associate { set ->
                            set.id to SetFields(set.reps?.toString().orEmpty(), set.weight?.let(::plainNumber).orEmpty())
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    private fun setFields(setId: Long, change: (SetFields) -> SetFields) =
        _state.update { s -> s.copy(fields = s.fields + (setId to change(s.fields[setId] ?: SetFields("", "")))) }

    fun onRepsChange(setId: Long, text: String) {
        setFields(setId) { it.copy(reps = text) }
        val parsed = parseWholeNumber(text)
        if (parsed is Parsed.Valid) write { updateSet(it, setId, SetPatch(reps = Opt.Set(parsed.value))) }
    }

    fun onWeightChange(setId: Long, text: String) {
        setFields(setId) { it.copy(weight = text) }
        val parsed = parseDecimal(text)
        if (parsed is Parsed.Valid) write { updateSet(it, setId, SetPatch(weight = Opt.Set(parsed.value))) }
    }

    fun toggleFinished(sessionExerciseId: Long) {
        val next = !(_state.value.finished[sessionExerciseId] ?: false)
        _state.update { it.copy(finished = it.finished + (sessionExerciseId to next), expanded = it.expanded + (sessionExerciseId to !next)) }
        write { setSessionExerciseFinished(it, sessionExerciseId, next) }
    }

    fun toggleExpanded(sessionExerciseId: Long) =
        _state.update { it.copy(expanded = it.expanded + (sessionExerciseId to !(it.expanded[sessionExerciseId] ?: true))) }

    /** Re-reads the session from the DB (behind every pending write) instead of trusting
     * the screen state, refuses while exercises are open, then finishes. A first finish
     * celebrates (the week finale when it closed the week); "Update Day" only confirms. */
    fun finishDay() {
        val sessionId = _state.value.session?.id ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val (outcome, name) = writes.withLock {
                    container.withDb { db ->
                        val fresh = checkNotNull(fetchWeekById(db, weekId)?.sessions?.firstOrNull { it.id == sessionId }) { "Session not found" }
                        check(fresh.exercises.all { it.finished }) { OPEN_EXERCISES }
                        finishOutcome(fresh.finished, finishSession(db, sessionId, Year.now(clock()).value).weekFinished) to fresh.sessionName
                    }
                }
                val toast = if (outcome == FinishOutcome.UPDATED) DAY_UPDATED else null
                _state.update { it.copy(busy = false, toast = toast, toastIsError = false, finishCount = it.finishCount + 1) }
                when (outcome) {
                    FinishOutcome.UPDATED -> Unit
                    FinishOutcome.DAY -> container.celebrations.celebrate(DayEvent(name))
                    FinishOutcome.WEEK -> container.celebrations.celebrate(WeekEvent(weekId))
                }
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun clearToast() = _state.update { it.copy(toast = null) }
}
