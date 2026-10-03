package com.workoutwarden.ui.session

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.LifoDispatcher
import com.workoutwarden.celebration.ActiveShow
import com.workoutwarden.data.Opt
import com.workoutwarden.data.Session
import com.workoutwarden.data.SetPatch
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchWeekById
import com.workoutwarden.data.updateSet
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SessionViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(name: String = "session.db", io: CoroutineDispatcher = dispatcher): AppContainer {
        ctx.getDatabasePath(name).delete()
        return AppContainer(WardenDb(ctx, name), io = io).also { runBlocking { it.initialize() } }
    }

    private fun newWeek(c: AppContainer) = createWeek(c.db, fetchActivePlanId(c.db)!!)

    private fun day(c: AppContainer, weekId: Long, dayIndex: Int): Session =
        fetchWeekById(c.db, weekId)!!.sessions.single { it.dayIndex == dayIndex }

    private fun repsExercise(s: Session) = s.exercises.first { it.prescribedSeconds == null && it.sets.isNotEmpty() }

    private fun dbSet(c: AppContainer, setId: Long): Pair<Int?, Double?> =
        c.db.rawQuery("SELECT reps, weight FROM sets WHERE id = ?", arrayOf(setId.toString())).use {
            it.moveToFirst()
            (if (it.isNull(0)) null else it.getInt(0)) to (if (it.isNull(1)) null else it.getDouble(1))
        }

    /** A seeded DB, plus a second container on the same file whose IO is [lifo]. */
    private fun lifoContainers(name: String, lifo: LifoDispatcher): Pair<AppContainer, AppContainer> {
        ctx.getDatabasePath(name).delete()
        val helper = WardenDb(ctx, name)
        val setup = AppContainer(helper, io = dispatcher).also { runBlocking { it.initialize() } }
        return setup to AppContainer(helper, io = lifo)
    }

    @Test
    fun `loads the day with its fields from the database`() {
        val c = container()
        val w = newWeek(c)
        val ex = repsExercise(day(c, w, 1))
        val set = ex.sets.first()
        updateSet(c.db, set.id, SetPatch(reps = Opt.Set(8), weight = Opt.Set(82.5)))
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        val s = vm.state.value
        assertEquals(1, s.session!!.dayIndex)
        assertEquals(SetFields("8", "82.5"), s.fields[set.id])
        assertEquals(false, s.finished[ex.id])
        assertEquals(true, s.expanded[ex.id])
    }

    @Test
    fun `a day the week doesn't have is reported, not a crash`() {
        val c = container()
        val vm = SessionViewModel(c, newWeek(c), 99)
        vm.load()
        assertEquals("Session not found", vm.state.value.error)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `typing writes valid values and keeps invalid text on screen only`() {
        val c = container()
        val w = newWeek(c)
        val set = repsExercise(day(c, w, 1)).sets.first()
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        vm.onRepsChange(set.id, "1")
        vm.onRepsChange(set.id, "12")
        vm.onWeightChange(set.id, "82,5")
        assertEquals(12 to 82.5, dbSet(c, set.id))
        vm.onWeightChange(set.id, "82,5x")
        assertEquals("82,5x", vm.state.value.fields[set.id]!!.weight)
        assertEquals(12 to 82.5, dbSet(c, set.id))
        vm.onRepsChange(set.id, "")
        assertEquals(null to 82.5, dbSet(c, set.id))
    }

    @Test
    fun `marking complete collapses the card and persists`() {
        val c = container()
        val w = newWeek(c)
        val ex = repsExercise(day(c, w, 1))
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        vm.toggleFinished(ex.id)
        assertEquals(true, vm.state.value.finished[ex.id])
        assertEquals(false, vm.state.value.expanded[ex.id])
        assertTrue(day(c, w, 1).exercises.single { it.id == ex.id }.finished)
        vm.toggleExpanded(ex.id)
        assertEquals(true, vm.state.value.expanded[ex.id])
    }

    @Test
    fun `finish is refused while exercises are open`() {
        val c = container()
        val w = newWeek(c)
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        vm.finishDay()
        assertEquals(OPEN_EXERCISES, vm.state.value.toast)
        assertTrue(vm.state.value.toastIsError)
        assertFalse(day(c, w, 1).finished)
    }

    @Test
    fun `finish, update, and the week's last day`() {
        val c = container()
        val w = newWeek(c)
        c.db.execSQL("UPDATE session_exercises SET finished = 1 WHERE session_id IN (SELECT id FROM sessions WHERE week_id = $w)")
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = datetime('now') WHERE week_id = $w AND day_index > 2")
        val day1 = SessionViewModel(c, w, 1)
        day1.load()
        day1.finishDay()
        assertNull(day1.state.value.toast)
        assertTrue((c.celebrations.active.value as ActiveShow.Day).scene.caption.startsWith("DAY CLEAR · "))
        assertTrue(day1.state.value.session!!.finished)
        c.celebrations.close()
        day1.finishDay()
        // "Update Day" never celebrates.
        assertEquals(DAY_UPDATED, day1.state.value.toast)
        assertNull(c.celebrations.active.value)
        val day2 = SessionViewModel(c, w, 2)
        day2.load()
        day2.finishDay()
        assertEquals(ActiveShow.Week(w), c.celebrations.active.value)
    }

    @Test
    fun `edits commit in the order they were typed, whatever order the IO pool picks`() {
        // Review focus 1: unserialised writes could commit "8" after "82".
        val lifo = LifoDispatcher()
        val (setup, c) = lifoContainers("rapid.db", lifo)
        val w = newWeek(setup)
        val set = repsExercise(day(setup, w, 1)).sets.first()
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        lifo.drain()
        for (n in 1..20) vm.onRepsChange(set.id, n.toString())
        lifo.drain()
        assertEquals(20, dbSet(setup, set.id).first)
    }

    @Test
    fun `finish right after the last MARK COMPLETE sees it`() {
        // Review focus 2: the finish must wait for the pending exercise write.
        val lifo = LifoDispatcher()
        val (setup, c) = lifoContainers("race.db", lifo)
        val w = newWeek(setup)
        val last = day(setup, w, 1).exercises.last()
        setup.db.execSQL("UPDATE session_exercises SET finished = 1 WHERE session_id = (SELECT id FROM sessions WHERE week_id = $w AND day_index = 1) AND id != ${last.id}")
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        lifo.drain()
        vm.toggleFinished(last.id)
        vm.finishDay()
        lifo.drain()
        assertTrue(c.celebrations.active.value is ActiveShow.Day)
    }

    @Test
    fun `a pending write still lands when the screen is closed meanwhile`() {
        // Weeks → session detail → CLOSE right after typing: the ViewModel is cleared while
        // the second keystroke still waits behind the first.
        val lifo = LifoDispatcher()
        val (setup, c) = lifoContainers("closed.db", lifo)
        val w = newWeek(setup)
        val set = repsExercise(day(setup, w, 1)).sets.first()
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, viewModelFactory { initializer { SessionViewModel(c, w, 1) } })[SessionViewModel::class.java]
        vm.load()
        lifo.drain()
        vm.onRepsChange(set.id, "7")
        vm.onRepsChange(set.id, "12")
        store.clear()
        lifo.drain()
        assertEquals(12, dbSet(setup, set.id).first)
    }

    @Test
    fun `only a successful finish is counted`() {
        val c = container()
        val w = newWeek(c)
        val vm = SessionViewModel(c, w, 1)
        vm.load()
        vm.finishDay()
        assertEquals(0, vm.state.value.finishCount)
        c.db.execSQL("UPDATE session_exercises SET finished = 1 WHERE session_id IN (SELECT id FROM sessions WHERE week_id = $w)")
        vm.load()
        vm.finishDay()
        assertEquals(1, vm.state.value.finishCount)
    }
}

