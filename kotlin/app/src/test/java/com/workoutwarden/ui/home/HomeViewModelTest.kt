package com.workoutwarden.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.celebration.RecordingAudio
import com.workoutwarden.celebration.SOUND_SETTING_KEY
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.createWeek
import com.workoutwarden.data.fetchActivePlanId
import com.workoutwarden.data.fetchAllWeeks
import com.workoutwarden.data.fetchPlans
import com.workoutwarden.data.getSetting
import com.workoutwarden.data.setSetting
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class HomeViewModelTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dispatcher = UnconfinedTestDispatcher()

    // Wed 2026-07-22 09:00 in Bangkok (UTC+7).
    private val clock = Clock.fixed(Instant.parse("2026-07-22T02:00:00Z"), ZoneId.of("Asia/Bangkok"))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun container(name: String = "home.db"): AppContainer {
        ctx.getDatabasePath(name).delete()
        return AppContainer(WardenDb(ctx, name), io = dispatcher).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `load fills the state from the database`() {
        val vm = HomeViewModel(container()) { clock }
        vm.load()
        val s = vm.state.value
        assertFalse(s.loading)
        assertNull(s.error)
        assertEquals("surf", s.summary!!.activePlan.slug)
        assertEquals(3, s.plans.size)
        assertEquals(5, s.planDays.size)
        assertTrue(s.soundOn)
        assertEquals(0, s.todayKcal)
        assertEquals(java.time.LocalDate.of(2026, 7, 22), s.today)
    }

    @Test
    fun `a database without active plan heals itself`() {
        val c = container()
        c.db.execSQL("DELETE FROM settings WHERE key = 'active_plan_id'")
        val vm = HomeViewModel(c) { clock }
        vm.load()
        assertNotNull(vm.state.value.summary)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `selecting a plan switches and reloads`() {
        val c = container()
        val vm = HomeViewModel(c) { clock }
        vm.load()
        val strength = fetchPlans(c.db).single { it.slug == "strength" }
        vm.selectPlan(strength.id)
        assertEquals("strength", vm.state.value.summary!!.activePlan.slug)
        assertEquals(strength.id, fetchActivePlanId(c.db))
    }

    @Test
    fun `creating the next week opens its first session`() = runBlocking {
        val c = container()
        val vm = HomeViewModel(c) { clock }
        vm.load()
        vm.createNextWeek()
        val event = vm.events.first()
        val week = fetchAllWeeks(c.db).single()
        assertEquals(HomeEvent.OpenSessions(week.id, 1), event)
        assertEquals(week.id, vm.state.value.summary!!.currentWeek!!.id)
    }

    @Test
    fun `a session finished early Monday in Bangkok counts for this week`() {
        val c = container()
        val weekId = createWeek(c.db, fetchActivePlanId(c.db)!!)
        // Monday's session (day 1, "Mon") finished Mon 2026-07-20 05:00 Bangkok = Sun 07-19
        // 22:00 UTC. Read in UTC it would fall into last week and the ✓ would be missing.
        c.db.execSQL("UPDATE sessions SET finished = 1, trained_at = '2026-07-19 22:00:00' WHERE week_id = $weekId AND day_index = 1")
        val vm = HomeViewModel(c) { clock }
        vm.load()
        assertEquals(setOf(0), vm.state.value.completedWeekdays)
    }

    @Test
    fun `saving a profile emits ProfileSaved, failures stay in the sheet`() = runBlocking {
        val vm = HomeViewModel(container()) { clock }
        vm.load()
        vm.saveProfile(UserProfile(80.0, 180.0, 1990, Sex.Male, 60))
        assertEquals(HomeEvent.ProfileSaved, vm.events.first())
        assertEquals(80.0, vm.state.value.profile!!.weightKg, 0.0)
        assertNull(vm.state.value.profileError)
    }

    @Test
    fun `loading Home applies the stored switch to the audio, as after an import`() {
        val audio = RecordingAudio()
        ctx.getDatabasePath("home-sound-load.db").delete()
        val c = AppContainer(WardenDb(ctx, "home-sound-load.db"), io = dispatcher, celebrationAudio = audio).also { runBlocking { it.initialize() } }
        setSetting(c.db, SOUND_SETTING_KEY, "0")
        HomeViewModel(c) { clock }.load()
        assertFalse(audio.enabled)
    }

    @Test
    fun `sound toggles, persists and drives the celebration audio`() {
        val audio = RecordingAudio()
        ctx.getDatabasePath("home-sound.db").delete()
        val c = AppContainer(WardenDb(ctx, "home-sound.db"), io = dispatcher, celebrationAudio = audio).also { runBlocking { it.initialize() } }
        val vm = HomeViewModel(c) { clock }
        vm.load()
        vm.toggleSound()
        assertFalse(vm.state.value.soundOn)
        assertEquals("0", getSetting(c.db, SOUND_SETTING_KEY))
        assertFalse(audio.enabled)
        vm.toggleSound()
        assertEquals("1", getSetting(c.db, SOUND_SETTING_KEY))
        assertTrue(audio.enabled)
    }

    @Test
    fun `import replaces data and reloads, a wrong file becomes a toast`() {
        val source = container("src.db")
        createWeek(source.db, fetchActivePlanId(source.db)!!)
        val bytes = ByteArrayOutputStream().also { runBlocking { source.exportDatabase(it) } }.toByteArray()
        val vm = HomeViewModel(container("dst.db")) { clock }
        vm.load()
        assertNull(vm.state.value.summary!!.currentWeek)
        vm.importBackup { ByteArrayInputStream(bytes) }
        assertNotNull(vm.state.value.summary!!.currentWeek)
        assertEquals("Database imported", vm.state.value.toast)
        vm.importBackup { ByteArrayInputStream(ByteArray(64) { 7 }) }
        assertTrue(vm.state.value.toast!!.startsWith("Import failed"))
        assertNotNull(vm.state.value.summary!!.currentWeek)
    }

    @Test
    fun `a timezone change is picked up on the next load`() {
        var current = clock
        val vm = HomeViewModel(container()) { current }
        vm.load()
        assertEquals(ZoneId.of("Asia/Bangkok"), vm.state.value.zone)
        // Same instant, user flew to Berlin: still Tuesday evening there.
        current = Clock.fixed(Instant.parse("2026-07-21T20:00:00Z"), ZoneId.of("Europe/Berlin"))
        vm.load()
        assertEquals(ZoneId.of("Europe/Berlin"), vm.state.value.zone)
        assertEquals(java.time.LocalDate.of(2026, 7, 21), vm.state.value.today)
    }

    @Test
    fun `backup toasts carry an error flag`() {
        val source = container("flag-src.db")
        val bytes = ByteArrayOutputStream().also { runBlocking { source.exportDatabase(it) } }.toByteArray()
        val vm = HomeViewModel(container("flag-dst.db")) { clock }
        vm.load()
        vm.importBackup { ByteArrayInputStream(bytes) }
        assertFalse(vm.state.value.toastIsError)
        vm.importBackup { ByteArrayInputStream(ByteArray(64) { 7 }) }
        assertTrue(vm.state.value.toastIsError)
    }

    @Test
    fun `backup streams are opened off the main thread`() {
        // Content providers (cloud pickers) may block in openInputStream — never on Main.
        ctx.getDatabasePath("io.db").delete()
        val c = AppContainer(WardenDb(ctx, "io.db"), io = Dispatchers.IO).also { runBlocking { it.initialize() } }
        val bytes = ByteArrayOutputStream().also { runBlocking { c.exportDatabase(it) } }.toByteArray()
        val vm = HomeViewModel(c) { clock }
        val main = Thread.currentThread()
        var openedOn: Thread? = null
        vm.importBackup {
            openedOn = Thread.currentThread()
            ByteArrayInputStream(bytes)
        }
        val deadline = System.currentTimeMillis() + 5000
        while (vm.state.value.toast == null && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertNotNull(openedOn)
        assertTrue("opened on ${openedOn?.name}", openedOn != main)
    }
}
