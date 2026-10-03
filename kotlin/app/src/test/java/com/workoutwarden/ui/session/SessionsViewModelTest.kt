package com.workoutwarden.ui.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchAllWeeks
import com.workoutwarden.data.fetchPlanDays
import com.workoutwarden.data.fetchPlans
import com.workoutwarden.data.setActivePlanId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SessionsViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("sessions.db").delete()
        return AppContainer(WardenDb(ctx, "sessions.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `no week yet creates week 1 and opens its first day`() {
        val c = container()
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        val s = vm.state.value
        val week = fetchAllWeeks(c.db).single()
        assertEquals(week.id, s.weekId)
        assertEquals(5, s.days.size)
        assertEquals(0, s.initialPage)
        assertEquals("WEEK ${week.id}", s.title)
    }

    @Test
    fun `an explicit week and day open that page`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        val vm = SessionsViewModel(c)
        vm.load(w, 3)
        assertEquals(w, vm.state.value.weekId)
        assertEquals(2, vm.state.value.initialPage)
    }

    @Test
    fun `without a day the first open day is chosen`() {
        val c = container()
        val w = createWeek(c.db, fetchActivePlanId(c.db)!!)
        c.db.execSQL("UPDATE sessions SET finished = 1 WHERE week_id = $w AND day_index IN (1, 2)")
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        assertEquals(2, vm.state.value.initialPage)
    }

    @Test
    fun `a plan switch shows the new plan's newest week and days`() {
        val c = container()
        createWeek(c.db, fetchActivePlanId(c.db)!!)
        val strength = fetchPlans(c.db).single { it.slug == "strength" }
        setActivePlanId(c.db, strength.id)
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        assertEquals(fetchPlanDays(c.db, strength.id).map { it.dayIndex }, vm.state.value.days.map { it.dayIndex })
        assertEquals(strength.id, fetchAllWeeks(c.db).single { it.id == vm.state.value.weekId }.planId)
    }

    @Test
    fun `every load bumps the generation so the pager re-applies its page`() {
        val c = container()
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        val first = vm.state.value.generation
        vm.load(-1, -1)
        assertNotEquals(first, vm.state.value.generation)
    }

    @Test
    fun `the week title is refreshed after a day was finished, the pager stays`() {
        val c = container()
        val vm = SessionsViewModel(c)
        vm.load(-1, -1)
        val w = vm.state.value.weekId!!
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-21 12:00:00' WHERE week_id = $w AND day_index = 1")
        val generation = vm.state.value.generation
        vm.refreshTitle()
        assertEquals("WEEK $w · 21.07 – 21.07", vm.state.value.title)
        assertEquals(generation, vm.state.value.generation)
    }
}
