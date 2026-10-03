package com.workoutwarden.celebration

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShowCuesTest {
    @Test
    fun `a show plays its cues on time`() = runTest {
        val audio = RecordingAudio()
        startShowCues(backgroundScope, CueKey.TARO, reducedMotion = false, audio = audio)
        runCurrent()
        assertEquals(listOf("sound:cel_kira1"), audio.events)
        advanceTimeBy(DayShow.P2.toLong())
        runCurrent()
        assertTrue("sound:cel_line_girl1_yattaa1" in audio.events)
        assertTrue(audio.events.any { it.startsWith("vibrate:") })
    }

    @Test
    fun `closing early stops everything — nothing starts afterwards`() = runTest {
        // Review focus 1: tap-skip / back / auto-close must leave no sound running.
        val audio = RecordingAudio()
        val cues = startShowCues(backgroundScope, CueKey.MOCHI, reducedMotion = false, audio = audio)
        advanceTimeBy(300)
        runCurrent()
        cues.stop()
        assertEquals("stopAll", audio.events.last())
        val before = audio.events.size
        advanceTimeBy(5000)
        runCurrent()
        assertEquals(before, audio.events.size)
    }

    @Test
    fun `skipping the week finale stops pending cues but not the clip that plays`() = runTest {
        val audio = RecordingAudio()
        val cues = startShowCues(backgroundScope, CueKey.WEEK, reducedMotion = false, audio = audio)
        advanceTimeBy(400)
        runCurrent()
        cues.cancelPending()
        assertFalse("stopAll" in audio.events)
        val before = audio.events.size
        advanceTimeBy(5000)
        runCurrent()
        assertEquals(before, audio.events.size)
    }

    @Test
    fun `reduced motion is one buzz and no sound`() = runTest {
        // Review focus 4.
        val audio = RecordingAudio()
        startShowCues(backgroundScope, CueKey.NAMI, reducedMotion = true, audio = audio)
        advanceTimeBy(5000)
        runCurrent()
        assertEquals(listOf("vibrate:[0, 80]"), audio.events)
    }
}
