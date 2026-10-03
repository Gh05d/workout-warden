package com.workoutwarden.ui.statistics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.LifoDispatcher
import com.workoutwarden.data.ExerciseRef
import com.workoutwarden.data.Opt
import com.workoutwarden.data.SetPatch
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchAllExerciseSlugs
import com.workoutwarden.data.fetchWeekById
import com.workoutwarden.data.updateSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class StatisticsViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("stats.db").delete()
        return AppContainer(WardenDb(ctx, "stats.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `lists the catalogue and the kcal totals`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-20 10:00:00', kcal = 300 WHERE week_id = $w AND day_index = 1")
        val vm = StatisticsViewModel(c)
        vm.load()
        assertEquals(fetchAllExerciseSlugs(c.db), vm.state.value.exercises)
        assertEquals(300, vm.state.value.kcal!!.total)
        assertEquals(null, vm.state.value.selected)
    }

    @Test
    fun `a bodyweight exercise charts reps, a weighted one charts kg`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        val session = fetchWeekById(c.db, w)!!.sessions.single { it.dayIndex == 1 }
        // Not per-side: fetchExerciseStats doubles per-side reps.
        val ex = session.exercises.first { it.prescribedSeconds == null && !it.perSide && it.sets.isNotEmpty() }
        updateSet(c.db, ex.sets.first().id, SetPatch(reps = Opt.Set(10)))
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-20 10:00:00' WHERE id = ${session.id}")
        val vm = StatisticsViewModel(c)
        vm.load()
        val ref = ExerciseRef(ex.exerciseSlug, ex.exerciseName)
        vm.select(ref)
        assertEquals(ref, vm.state.value.selected)
        assertEquals(ChartSeries(Metric.REPS, listOf(ChartPoint(LocalDate.of(2026, 7, 20), 10.0))), vm.state.value.series)
        updateSet(c.db, ex.sets.first().id, SetPatch(weight = Opt.Set(50.0)))
        vm.select(ref)
        assertEquals(Metric.WEIGHT, vm.state.value.series!!.metric)
    }

    @Test
    fun `the last pick wins even when an earlier one finishes later`() {
        val lifo = LifoDispatcher()
        ctx.getDatabasePath("stats-race.db").delete()
        val helper = WardenDb(ctx, "stats-race.db")
        val setup = AppContainer(helper, io = dispatcher).also { runBlocking { it.initialize() } }
        val vm = StatisticsViewModel(AppContainer(helper, io = lifo))
        vm.load()
        lifo.drain()
        val (a, b) = fetchAllExerciseSlugs(setup.db).take(2)
        vm.select(a)
        vm.select(b)
        lifo.drain() // newest-first: b's query completes before a's
        assertEquals(b, vm.state.value.selected)
        assertEquals(ChartSeries(Metric.REPS, emptyList()), vm.state.value.series)
    }
}

