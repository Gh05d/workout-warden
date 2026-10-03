package com.workoutwarden.ui.weeks

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.fetchAllWeeks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WeeksViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("weeks.db").delete()
        return AppContainer(WardenDb(ctx, "weeks.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `starts empty, adding a week shows it with a toast`() {
        val c = container()
        val vm = WeeksViewModel(c)
        vm.load()
        assertFalse(vm.state.value.loading)
        assertTrue(vm.state.value.sections.isEmpty())
        vm.addWeek()
        assertEquals(1, vm.state.value.sections.single().weeks.size)
        assertEquals("Added new week", vm.state.value.toast)
        assertEquals(fetchAllWeeks(c.db).single().id, vm.state.value.currentWeekId)
    }

    @Test
    fun `deleting a week removes it`() {
        val c = container()
        val vm = WeeksViewModel(c)
        vm.load()
        vm.addWeek()
        vm.addWeek()
        val newest = fetchAllWeeks(c.db).first().id
        vm.deleteWeek(newest)
        assertEquals(1, fetchAllWeeks(c.db).size)
        assertTrue(vm.state.value.sections.flatMap { it.weeks }.none { it.id == newest })
    }

    @Test
    fun `a timezone change is picked up on the next load`() {
        var zone: java.time.ZoneId = java.time.ZoneOffset.UTC
        val vm = WeeksViewModel(container()) { java.time.Clock.system(zone) }
        vm.load()
        assertEquals(java.time.ZoneOffset.UTC, vm.state.value.zone)
        zone = java.time.ZoneId.of("Asia/Bangkok")
        vm.load()
        assertEquals(java.time.ZoneId.of("Asia/Bangkok"), vm.state.value.zone)
    }
}
