package com.workoutwarden.ui.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
import com.workoutwarden.celebration.ActivityEvent
import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.createActivitySession
import com.workoutwarden.data.deleteActivitySession
import com.workoutwarden.data.fetchActivities
import com.workoutwarden.data.fetchActivitySessions
import com.workoutwarden.data.fetchRecentSpots
import com.workoutwarden.data.updateActivitySession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.Year

/** The open sheet: [editingId] null = a new entry. [sheetId] tells sheets apart — a save
 * finishing late must only close the sheet it came from. */
data class ActivityEdit(val editingId: Long?, val form: ActivityForm, val sheetId: Int = 0)

data class ActivitiesUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val sessions: List<ActivitySession> = emptyList(),
    val activities: List<Activity> = emptyList(),
    val recentSpots: Map<Long, List<String>> = emptyMap(),
    val edit: ActivityEdit? = null,
    /** Shown inside the sheet (an error behind an open sheet would be invisible). */
    val sheetError: String? = null,
    val saving: Boolean = false,
    val today: LocalDate,
) {
    val slugOf: (Long) -> String? = activities.associate { it.id to it.slug }::get
    val runSelected: Boolean get() = edit?.let { slugOf(it.form.activityId) } == RUN_SLUG
    val altinhaSelected: Boolean get() = edit?.let { slugOf(it.form.activityId) } == ALTINHA_SLUG
}

class ActivitiesViewModel(
    private val container: AppContainer,
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) : ViewModel() {
    private val _state = MutableStateFlow(ActivitiesUiState(today = LocalDate.now(clock())))
    val state: StateFlow<ActivitiesUiState> = _state.asStateFlow()

    private suspend fun reload() {
        val (sessions, activities, spots) = container.withDb { db ->
            Triple(fetchActivitySessions(db), fetchActivities(db), fetchRecentSpots(db))
        }
        _state.update { it.copy(sessions = sessions, activities = activities, recentSpots = spots, today = LocalDate.now(clock())) }
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.activities.isEmpty()) }
            try {
                reload()
                _state.update { it.copy(loading = false, loadError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, loadError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    private var sheets = 0

    fun openCreate() = _state.update {
        val today = LocalDate.now(clock())
        it.copy(today = today, edit = ActivityEdit(null, ActivityForm.create(it.activities, today), ++sheets), sheetError = null)
    }

    fun openEdit(session: ActivitySession) = _state.update {
        it.copy(today = LocalDate.now(clock()), edit = ActivityEdit(session.id, ActivityForm.edit(session), ++sheets), sheetError = null)
    }

    fun updateForm(change: (ActivityForm) -> ActivityForm) =
        _state.update { s -> s.edit?.let { s.copy(edit = it.copy(form = change(it.form))) } ?: s }

    fun closeSheet() = _state.update { it.copy(edit = null, sheetError = null) }

    fun clearSheetError() = _state.update { it.copy(sheetError = null) }

    private fun sheetAction(block: suspend () -> Unit) {
        val origin = _state.value.edit ?: return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, sheetError = null) }
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                _state.update { s ->
                    when {
                        // Swiped away meanwhile: bring the sheet back — the input and the error with it.
                        s.edit == null -> s.copy(saving = false, edit = origin, sheetError = msg)
                        s.edit.sheetId == origin.sheetId -> s.copy(saving = false, sheetError = msg)
                        else -> s.copy(saving = false)
                    }
                }
                return@launch
            }
            // Close only the sheet this action came from — one opened meanwhile stays open.
            _state.update { s -> s.copy(saving = false, edit = s.edit?.takeIf { it.sheetId != origin.sheetId }) }
            try {
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The save itself succeeded; a list that can't be read is a load error.
                _state.update { it.copy(loadError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Only a *new* entry celebrates — edits never do. */
    fun save() {
        val s = _state.value
        val edit = s.edit ?: return
        val draft = edit.form.toDraft(s.runSelected, s.altinhaSelected) ?: return
        val year = Year.now(clock()).value
        sheetAction {
            container.withDb { db ->
                if (edit.editingId == null) createActivitySession(db, draft, year) else updateActivitySession(db, edit.editingId, draft.toPatch(), year)
            }
            if (edit.editingId == null) {
                s.activities.firstOrNull { it.id == draft.activityId }?.let {
                    container.celebrations.celebrate(ActivityEvent(it.slug, it.name, draft.durationMinutes))
                }
            }
        }
    }

    fun delete() {
        val id = _state.value.edit?.editingId ?: return
        sheetAction { container.withDb { deleteActivitySession(it, id) } }
    }
}
