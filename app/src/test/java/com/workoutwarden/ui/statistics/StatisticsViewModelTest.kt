package com.workoutwarden.ui.statistics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class StatisticsViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()
    private val clock = Clock.fixed(Instant.parse("2026-07-22T05:00:00Z"), ZoneId.of("Asia/Bangkok"))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("stats.db").delete()
        return AppContainer(WardenDb(ctx, "stats.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `loads the dashboard for the default range`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-20 10:00:00', kcal = 300 WHERE week_id = $w AND day_index = 1")
        val vm = StatisticsViewModel(c) { clock }
        vm.load()
        val s = vm.state.value
        assertEquals(false, s.loading)
        assertEquals(StatsRange.W12, s.range)
        assertEquals(LocalDate.parse("2026-07-22"), s.today)
        assertEquals("1", s.dashboard!!.tiles[0].value)
        assertEquals("~300", s.dashboard!!.tiles[2].value)
        assertEquals(12, s.dashboard!!.chart.bars.size)
        assertEquals(listOf("LONGEST WEEK STREAK"), s.records.map { it.title })
    }

    @Test
    fun `a session finished late in the UTC day lands on the next local day`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-20 18:30:00' WHERE week_id = $w AND day_index = 1")
        val vm = StatisticsViewModel(c) { clock }
        vm.load()
        assertEquals(listOf(LocalDate.parse("2026-07-21")), vm.state.value.data!!.sessions.map { it.day })
    }

    @Test
    fun `range, unit and bar selection`() {
        val vm = StatisticsViewModel(container()) { clock }
        vm.load()
        vm.toggleBar(2)
        assertEquals(2, vm.state.value.selectedBar)
        vm.setUnit(ChartUnit.KCAL)
        assertEquals(2, vm.state.value.selectedBar)
        assertEquals(ChartUnit.KCAL, vm.state.value.unit)
        vm.toggleBar(2)
        assertEquals(null, vm.state.value.selectedBar)
        vm.toggleBar(1)
        vm.setRange(StatsRange.W4)
        assertEquals(null, vm.state.value.selectedBar)
        assertEquals(4, vm.state.value.dashboard!!.chart.bars.size)
        vm.load()
        assertEquals(StatsRange.W4, vm.state.value.range)
        assertEquals(ChartUnit.KCAL, vm.state.value.unit)
    }

    @Test
    fun `an empty database loads without error`() {
        val vm = StatisticsViewModel(container()) { clock }
        vm.load()
        assertEquals(null, vm.state.value.error)
        assertEquals(true, vm.state.value.data!!.isEmpty)
        assertEquals(emptyList<Record>(), vm.state.value.records)
    }
}
