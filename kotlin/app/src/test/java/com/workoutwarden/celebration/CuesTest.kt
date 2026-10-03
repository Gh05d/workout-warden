package com.workoutwarden.celebration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class CuesTest {
    private val dayKeys = listOf(CueKey.TARO, CueKey.MOCHI, CueKey.NAMI, CueKey.CAPI)

    @Test
    fun `cues exist for every crew member and the week`() {
        for (k in CueKey.entries) assertTrue(k.name, CUES.getValue(k).isNotEmpty())
        for (c in CharacterId.entries) assertEquals(c.name, CueKey.of(c).name)
    }

    @Test
    fun `day cues stay inside the day show, week cues before the end`() {
        for (k in dayKeys) for (c in CUES.getValue(k)) assertTrue(c.at in 0 until DayShow.DURATION.toLong())
        for (c in CUES.getValue(CueKey.WEEK)) assertTrue(c.at in 0 until WeekShow.END.toLong())
    }

    @Test
    fun `every vibration pattern starts with a zero wait`() {
        for (c in CUES.values.flatten() + REDUCED_CUES) {
            val v = c.vibrate ?: continue
            assertEquals(0L, v[0])
            assertTrue(v.size >= 2 && v.drop(1).all { it > 0 })
        }
    }

    @Test
    fun `the zen flute is cut before Capi freaks out`() {
        val capi = CUES.getValue(CueKey.CAPI)
        val stop = capi.firstOrNull { it.stopAll }
        val firstPhase2Sound = capi.first { it.sound != null && it.at >= DayShow.P2 }
        assertNotNull(stop)
        assertTrue(stop!!.at < firstPhase2Sound.at)
    }

    @Test
    fun `every day show fades its sound out with the visual fade`() {
        for (k in dayKeys) {
            assertEquals(
                Cue(at = DayShow.FADE_START.toLong(), fadeOut = (DayShow.DURATION - DayShow.FADE_START).toLong()),
                CUES.getValue(k).first { it.fadeOut != null },
            )
        }
    }

    @Test
    fun `reduced motion plays no sound, one buzz`() {
        assertFalse(REDUCED_CUES.any { it.sound != null })
        assertEquals(1, REDUCED_CUES.count { it.vibrate != null })
    }

    // The Kotlin manifest (kotlin/scripts/). The RN app keeps its own copy until the Phase 6 cutover.
    private val manifestFile = File("../scripts/celebration-sounds.txt")
    private val rnManifestFile = File("../../scripts/celebration-sounds.txt")

    @Test
    fun `the Kotlin clip manifest equals the RN one while RN exists`() {
        assumeTrue("RN manifest gone (after the cutover)", rnManifestFile.exists())
        assertEquals(rnManifestFile.readText(), manifestFile.readText())
    }
    private fun manifest(): List<List<String>> =
        manifestFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.split(Regex("\\s+")) }

    @Test
    fun `the clip manifest matches the cues exactly`() {
        assumeTrue("sound manifest not found", manifestFile.exists())
        val entries = manifest()
        for ((name, url) in entries) {
            assertTrue(name, Regex("^cel_[a-z0-9_]+$").matches(name))
            assertTrue(url, Regex("^https://soundeffect-lab\\.info/.+\\.mp3$").matches(url))
        }
        val names = entries.map { it[0] }
        for (s in ALL_SOUNDS) assertTrue("cue clip $s missing from manifest (would be silence)", s in names)
        for (n in names) assertTrue("manifest clip $n unused", n in ALL_SOUNDS)
    }

    // ----- scheduleCues with fake timers -----

    private class FakeTimers {
        private var now = 0L
        private var nextId = 0
        private val pending = mutableListOf<Triple<Int, Long, () -> Unit>>()
        val setCount get() = nextId

        fun set(delay: Long, block: () -> Unit): Int = nextId++.also { pending += Triple(it, now + delay, block) }

        fun clear(id: Int) {
            pending.removeAll { it.first == id }
        }

        fun advanceBy(ms: Long) {
            val target = now + ms
            while (true) {
                val next = pending.filter { it.second <= target }.minByOrNull { it.second } ?: break
                pending.remove(next)
                now = next.second
                next.third()
            }
            now = target
        }
    }

    private class Recorder : CueRunner {
        val calls = mutableListOf<String>()
        override fun sound(name: String) { calls += "sound:$name" }
        override fun vibrate(pattern: List<Long>) { calls += "vibrate:$pattern" }
        override fun stopAll() { calls += "stopAll" }
        override fun fadeOut(ms: Long) { calls += "fadeOut:$ms" }
    }

    @Test
    fun `passes a fade-out duration to the runner`() {
        val timers = FakeTimers()
        val run = Recorder()
        scheduleCues(listOf(Cue(at = 5, fadeOut = 250)), 0, run, timers::set, timers::clear)
        timers.advanceBy(5)
        assertEquals(listOf("fadeOut:250"), run.calls)
    }

    @Test
    fun `fires relative to fromT and skips earlier cues`() {
        val timers = FakeTimers()
        val run = Recorder()
        scheduleCues(listOf(Cue(50, sound = "early"), Cue(100, sound = "a"), Cue(300, vibrate = listOf(0, 10))), 60, run, timers::set, timers::clear)
        timers.advanceBy(39)
        assertEquals(emptyList<String>(), run.calls)
        timers.advanceBy(1)
        assertEquals(listOf("sound:a"), run.calls)
        timers.advanceBy(200)
        assertEquals(listOf("sound:a", "vibrate:[0, 10]"), run.calls)
        timers.advanceBy(10_000)
        assertFalse("sound:early" in run.calls)
    }

    @Test
    fun `cancel stops every pending cue and is idempotent`() {
        val timers = FakeTimers()
        val run = Recorder()
        val cancel = scheduleCues(listOf(Cue(10, sound = "a"), Cue(500, sound = "b", vibrate = listOf(0, 20))), 0, run, timers::set, timers::clear)
        timers.advanceBy(10)
        cancel()
        cancel()
        timers.advanceBy(10_000)
        assertEquals(listOf("sound:a"), run.calls)
    }

    @Test
    fun `stopAll runs before the sound of the same cue`() {
        val timers = FakeTimers()
        val run = Recorder()
        scheduleCues(listOf(Cue(0, sound = "x", stopAll = true)), 0, run, timers::set, timers::clear)
        timers.advanceBy(0)
        assertEquals(listOf("stopAll", "sound:x"), run.calls)
    }

    @Test
    fun `reduced motion still buzzes once, at the start of the show`() {
        // effectiveT pins the *pose*, never the cue clock: REDUCED_CUES is scheduled from 0
        // (as RN did). Scheduling it from the pinned pose (2200) would drop the only cue.
        val timers = FakeTimers()
        val run = Recorder()
        scheduleShow(CueKey.TARO, reducedMotion = true, run, timers::set, timers::clear)
        timers.advanceBy(0)
        assertEquals(listOf("vibrate:[0, 80]"), run.calls)
        timers.advanceBy(10_000)
        assertEquals(listOf("vibrate:[0, 80]"), run.calls)
    }

    @Test
    fun `a normal show plays its own table from the start`() {
        val timers = FakeTimers()
        val run = Recorder()
        scheduleShow(CueKey.NAMI, reducedMotion = false, run, timers::set, timers::clear)
        timers.advanceBy(0)
        assertEquals(listOf("sound:cel_koto_glissando1"), run.calls)
        assertEquals(CUES.getValue(CueKey.NAMI).size, timers.setCount)
    }

    @Test
    fun `scheduling from past the last cue sets no timer`() {
        // A show restarted from its end must stay silent.
        val timers = FakeTimers()
        scheduleCues(CUES.getValue(CueKey.TARO), DayShow.DURATION.toLong(), Recorder(), timers::set, timers::clear)()
        assertEquals(0, timers.setCount)
    }
}
