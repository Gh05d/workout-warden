package com.workoutwarden.ui.activities

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.LifoDispatcher
import com.workoutwarden.celebration.ActiveShow
import com.workoutwarden.celebration.CharacterId
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.fetchActivitySessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ActivitiesViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    // Mon 2026-08-03 08:00 in Bangkok.
    private val clock = Clock.fixed(Instant.parse("2026-08-03T01:00:00Z"), ZoneId.of("Asia/Bangkok"))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(): AppContainer {
        ctx.getDatabasePath("activities.db").delete()
        return AppContainer(WardenDb(ctx, "activities.db"), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    private fun vm(c: AppContainer) = ActivitiesViewModel(c) { clock }.also { it.load() }

    @Test
    fun `loads the seeded activities and an empty log`() {
        val vm = vm(container())
        assertEquals(listOf("surf", "altinha", "run", "climb", "snowboard"), vm.state.value.activities.map { it.slug })
        assertTrue(vm.state.value.sessions.isEmpty())
    }

    @Test
    fun `logging a session adds it and closes the sheet`() {
        val c = container()
        val vm = vm(c)
        vm.openCreate()
        assertEquals("2026-08-03", vm.state.value.edit!!.form.performedAt)
        vm.updateForm { it.copy(duration = "45", spot = "Uluwatu") }
        vm.save()
        assertNull(vm.state.value.edit)
        val saved = fetchActivitySessions(c.db).single()
        assertEquals(45, saved.durationMinutes)
        assertEquals("Uluwatu", saved.spot)
        assertEquals(listOf(saved.id), vm.state.value.sessions.map { it.id })
        assertEquals(listOf("Uluwatu"), vm.state.value.recentSpots[saved.activityId])
    }

    @Test
    fun `a run keeps its distance, turning it into a surf drops it`() {
        val c = container()
        val vm = vm(c)
        val run = vm.state.value.activities.single { it.slug == "run" }
        val surf = vm.state.value.activities.single { it.slug == "surf" }
        vm.openCreate()
        vm.updateForm { it.copy(activityId = run.id, duration = "25", distance = "5,25") }
        assertTrue(vm.state.value.runSelected)
        vm.save()
        assertEquals(5.3, fetchActivitySessions(c.db).single().distanceKm!!, 0.0)
        vm.openEdit(vm.state.value.sessions.single())
        assertEquals("5.3", vm.state.value.edit!!.form.distance)
        vm.updateForm { it.copy(activityId = surf.id) }
        vm.save()
        assertNull(fetchActivitySessions(c.db).single().distanceKm)
    }

    @Test
    fun `altinha keeps its drills, turning it into a surf drops them`() {
        val c = container()
        val vm = vm(c)
        val altinha = vm.state.value.activities.single { it.slug == "altinha" }
        val surf = vm.state.value.activities.single { it.slug == "surf" }
        vm.openCreate()
        assertFalse(vm.state.value.altinhaSelected)
        vm.updateForm { it.copy(activityId = altinha.id, drills = ALTINHA_ROUTINES[0].drills) }
        assertTrue(vm.state.value.altinhaSelected)
        vm.save()
        assertEquals(ALTINHA_ROUTINES[0].drills.map { it.name }, fetchActivitySessions(c.db).single().drills.map { it.name })
        vm.openEdit(vm.state.value.sessions.single())
        assertEquals(ALTINHA_ROUTINES[0].drills, vm.state.value.edit!!.form.drills)
        vm.updateForm { it.copy(activityId = surf.id) }
        vm.save()
        assertTrue(fetchActivitySessions(c.db).single().drills.isEmpty())
    }

    @Test
    fun `garbage in a number field keeps the sheet open and saves nothing`() {
        val c = container()
        val vm = vm(c)
        vm.openCreate()
        vm.updateForm { it.copy(duration = "abc") }
        vm.save()
        assertNotNull(vm.state.value.edit)
        assertTrue(fetchActivitySessions(c.db).isEmpty())
    }

    @Test
    fun `deleting from the sheet removes the entry`() {
        val c = container()
        val vm = vm(c)
        vm.openCreate()
        vm.save()
        vm.openEdit(vm.state.value.sessions.single())
        vm.delete()
        assertNull(vm.state.value.edit)
        assertTrue(fetchActivitySessions(c.db).isEmpty())
    }

    /** A seeded DB, plus a second container on the same file whose DB jobs wait for [lifo]. */
    private fun lifoContainers(name: String, lifo: LifoDispatcher): Pair<AppContainer, AppContainer> {
        ctx.getDatabasePath(name).delete()
        val helper = WardenDb(ctx, name)
        val setup = AppContainer(helper, io = dispatcher).also { runBlocking { it.initialize() } }
        return setup to AppContainer(helper, io = lifo)
    }

    @Test
    fun `a late save doesn't close a sheet opened meanwhile`() {
        val lifo = LifoDispatcher()
        val (setup, c) = lifoContainers("late.db", lifo)
        val vm = ActivitiesViewModel(c) { clock }
        vm.load()
        lifo.drain()
        vm.openCreate()
        vm.save()
        vm.closeSheet()
        vm.openCreate()
        vm.updateForm { it.copy(duration = "10") }
        lifo.drain()
        assertEquals("10", vm.state.value.edit?.form?.duration)
        assertEquals(1, fetchActivitySessions(setup.db).size)
    }

    @Test
    fun `a save that fails behind a swiped-away sheet brings it back with the error`() {
        val lifo = LifoDispatcher()
        val (setup, c) = lifoContainers("failing.db", lifo)
        val vm = ActivitiesViewModel(c) { clock }
        vm.load()
        lifo.drain()
        vm.openCreate()
        vm.updateForm { it.copy(activityId = 9999, duration = "30") } // no such activity: FK violation
        vm.save()
        vm.closeSheet()
        lifo.drain()
        assertEquals("30", vm.state.value.edit?.form?.duration)
        assertNotNull(vm.state.value.sheetError)
        assertTrue(fetchActivitySessions(setup.db).isEmpty())
    }

    @Test
    fun `a new entry celebrates with its activity's character, an edit never does`() {
        val c = container()
        val vm = vm(c)
        vm.openCreate() // first activity: surf
        vm.updateForm { it.copy(duration = "45") }
        vm.save()
        assertNull(c.celebrations.active.value) // waits for the sheet to animate out
        dispatcher.scheduler.advanceTimeBy(351)
        dispatcher.scheduler.runCurrent()
        val show = c.celebrations.active.value as ActiveShow.Day
        assertEquals(CharacterId.NAMI, show.scene.characterId)
        assertEquals("SURFING LOGGED · 45 MIN", show.scene.caption)
        c.celebrations.close()
        vm.openEdit(vm.state.value.sessions.single())
        vm.updateForm { it.copy(duration = "50") }
        vm.save()
        dispatcher.scheduler.advanceTimeBy(1000)
        dispatcher.scheduler.runCurrent()
        assertNull(c.celebrations.active.value)
    }
}
