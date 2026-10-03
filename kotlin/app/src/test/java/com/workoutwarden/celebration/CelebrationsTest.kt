package com.workoutwarden.celebration

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CelebrationsTest {
    @Test
    fun `a finished day shows a day scene at once`() = runTest {
        val c = Celebrations(backgroundScope, ScenePicker { 0.0 })
        c.celebrate(DayEvent("Push + Shoulder"))
        val show = c.active.value as ActiveShow.Day
        assertEquals("DAY CLEAR · PUSH + SHOULDER", show.scene.caption)
        assertTrue(show.scene.characterId in DAY_CAST)
    }

    @Test
    fun `one show at a time — a second event is dropped, the gate reopens after close`() = runTest {
        // Review focus 2.
        val c = Celebrations(backgroundScope, ScenePicker { 0.0 })
        c.celebrate(DayEvent("A"))
        val first = c.active.value
        c.celebrate(WeekEvent(7))
        assertEquals(first, c.active.value)
        c.close()
        assertNull(c.active.value)
        c.celebrate(WeekEvent(7))
        assertEquals(ActiveShow.Week(7), c.active.value)
    }

    @Test
    fun `a new activity waits for its sheet to close, and holds the gate meanwhile`() = runTest {
        val c = Celebrations(backgroundScope, ScenePicker { 0.0 }, activityDelayMs = 350)
        c.celebrate(ActivityEvent("surf", "Surfing", 45))
        c.celebrate(DayEvent("B")) // dropped: the activity's show is already on its way
        runCurrent()
        assertNull(c.active.value)
        advanceTimeBy(351)
        runCurrent()
        val show = c.active.value as ActiveShow.Day
        assertEquals(CharacterId.NAMI, show.scene.characterId)
        assertEquals("SURFING LOGGED · 45 MIN", show.scene.caption)
    }
}
