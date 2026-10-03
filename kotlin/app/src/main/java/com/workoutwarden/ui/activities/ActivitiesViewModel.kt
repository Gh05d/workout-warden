package com.workoutwarden.ui.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutwarden.AppContainer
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

/** The open sheet: [editingId] null = a new entry. */
data class ActivityEdit(val editingId: Long?, val form: ActivityForm)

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

    fun openCreate() = _state.update {
        val today = LocalDate.now(clock())
        it.copy(today = today, edit = ActivityEdit(null, ActivityForm.create(it.activities, today)), sheetError = null)
    }

    fun openEdit(session: ActivitySession) = _state.update {
        it.copy(today = LocalDate.now(clock()), edit = ActivityEdit(session.id, ActivityForm.edit(session)), sheetError = null)
    }

    fun updateForm(change: (ActivityForm) -> ActivityForm) =
        _state.update { s -> s.edit?.let { s.copy(edit = it.copy(form = change(it.form))) } ?: s }

    fun closeSheet() = _state.update { it.copy(edit = null, sheetError = null) }

    fun clearSheetError() = _state.update { it.copy(sheetError = null) }

    private fun sheetAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true, sheetError = null) }
            try {
                block()
                _state.update { it.copy(saving = false, edit = null) }
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, sheetError = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Only a *new* entry will celebrate in Phase 5 — edits never do. */
    fun save() {
        val s = _state.value
        val edit = s.edit ?: return
        val draft = edit.form.toDraft(s.runSelected) ?: return
        val year = Year.now(clock()).value
        sheetAction {
            container.withDb { db ->
                if (edit.editingId == null) createActivitySession(db, draft, year) else updateActivitySession(db, edit.editingId, draft.toPatch(), year)
            }
        }
    }

    fun delete() {
        val id = _state.value.edit?.editingId ?: return
        sheetAction { container.withDb { deleteActivitySession(it, id) } }
    }
}
