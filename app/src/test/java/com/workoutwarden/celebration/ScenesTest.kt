package com.workoutwarden.celebration

import com.workoutwarden.data.WeekRecap
import com.workoutwarden.domain.activityColor
import com.workoutwarden.seeds.ACTIVITIES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ScenesTest {
    private val rnd = Random(42)
    private val random = { rnd.nextDouble() }

    @Test
    fun `pickNoRepeat never repeats back-to-back and handles a single item`() {
        var last: String? = null
        repeat(200) {
            val next = pickNoRepeat(listOf("a", "b", "c"), last, random)
            assertNotEquals(last, next)
            last = next
        }
        assertEquals("a", pickNoRepeat(listOf("a"), "a", random))
    }

    @Test
    fun `days alternate Taro and Mochi, never twice in a row`() {
        val picker = ScenePicker(random)
        var last: CharacterId? = null
        repeat(50) {
            val scene = picker.pick(DayEvent("Foundation A"))
            assertTrue(scene.characterId in listOf(CharacterId.TARO, CharacterId.MOCHI))
            assertNotEquals(last, scene.characterId)
            assertNull(scene.bg)
            assertEquals("DAY CLEAR · FOUNDATION A", scene.caption)
            last = scene.characterId
        }
    }

    @Test
    fun `surf goes to Nami and altinha to Capi on their own backgrounds`() {
        val picker = ScenePicker(random)
        val surf = picker.pick(ActivityEvent("surf", "Surfing", 90))
        assertEquals(CharacterId.NAMI, surf.characterId)
        assertNull(surf.bg)
        assertEquals("SURFING LOGGED · 90 MIN", surf.caption)
        val altinha = picker.pick(ActivityEvent("altinha", "Altinha", null))
        assertEquals(CharacterId.CAPI, altinha.characterId)
        assertEquals("ALTINHA LOGGED", altinha.caption)
    }

    @Test
    fun `snowboard goes to the snow Nami on her own background`() {
        val scene = ScenePicker(random).pick(ActivityEvent("snowboard", "Snowboarding", 120))
        assertEquals(CharacterId.NAMI_SNOW, scene.characterId)
        assertNull(scene.bg)
        assertEquals("SNOWBOARDING LOGGED · 120 MIN", scene.caption)
    }

    @Test
    fun `run goes to Hayate and climb to Yama on their own backgrounds`() {
        // Review focus 1.
        val picker = ScenePicker(random)
        val run = picker.pick(ActivityEvent("run", "Running", 30))
        assertEquals(CharacterId.HAYATE, run.characterId)
        assertNull(run.bg)
        assertTrue(run.word in WORDS.getValue(CharacterId.HAYATE))
        assertEquals("RUNNING LOGGED · 30 MIN", run.caption)
        val climb = picker.pick(ActivityEvent("climb", "Climbing", null))
        assertEquals(CharacterId.YAMA, climb.characterId)
        assertNull(climb.bg)
        assertTrue(climb.word in WORDS.getValue(CharacterId.YAMA))
    }

    @Test
    fun `an activity without its own character falls back to Taro or Mochi on its colour`() {
        val scene = ScenePicker(random).pick(ActivityEvent("yoga", "Yoga", 60))
        assertTrue(scene.characterId in listOf(CharacterId.TARO, CharacterId.MOCHI))
        assertEquals(fallbackBg("yoga"), scene.bg)
        val bg = scene.bg!!
        assertEquals(activityColor("yoga").bg, bg.color)
        assertEquals(0x55 / 255f, bg.dot.alpha, 0.01f)
    }

    @Test
    fun `an SFX word never repeats back-to-back for one character`() {
        val picker = ScenePicker(random)
        var last: String? = null
        repeat(100) {
            val scene = picker.pick(ActivityEvent("surf", "Surfing", null))
            assertTrue(scene.word in WORDS.getValue(CharacterId.NAMI))
            assertNotEquals(last, scene.word)
            last = scene.word
        }
    }

    @Test
    fun `every SFX glyph is in the font subset`() {
        val all = WORDS.values.flatten().joinToString("") + BANNER_WORD
        for (ch in all) assertTrue("missing glyph '$ch'", SFX_GLYPHS.contains(ch))
    }

    @Test
    fun `every seeded activity has its own character`() {
        for (a in ACTIVITIES) assertTrue(a.slug, a.slug in ACTIVITY_CHARACTER)
    }

    @Test
    fun `captions`() {
        assertEquals("DAY CLEAR · FOUNDATION A", dayCaption("Foundation A"))
        assertEquals("SURFING LOGGED · 45 MIN", activityCaption("Surfing", 45))
        assertEquals("ALTINHA LOGGED", activityCaption("Altinha", null))
    }

    @Test
    fun `only a first finish celebrates`() {
        assertEquals(FinishOutcome.UPDATED, finishOutcome(wasFinished = true, weekFinished = false))
        assertEquals(FinishOutcome.UPDATED, finishOutcome(wasFinished = true, weekFinished = true))
        assertEquals(FinishOutcome.DAY, finishOutcome(wasFinished = false, weekFinished = false))
        assertEquals(FinishOutcome.WEEK, finishOutcome(wasFinished = false, weekFinished = true))
    }

    private val recap = WeekRecap(planName = "Surf 2.0", weekNumber = 38, sessionsDone = 5, sessionsTotal = 5, activityCount = 3, kcal = 2340)

    @Test
    fun `recap columns with kcal, without kcal and singular activity`() {
        assertEquals(
            listOf(RecapColumn("5/5", "SESSIONS"), RecapColumn("3", "ACTIVITIES"), RecapColumn("~2340", "KCAL")),
            recapColumns(recap),
        )
        assertEquals(
            listOf(RecapColumn("5/5", "SESSIONS"), RecapColumn("1", "ACTIVITY")),
            recapColumns(recap.copy(kcal = null, activityCount = 1)),
        )
        assertEquals("WEEK 38 · SURF 2.0", weekHeader(recap))
    }

    @Test
    fun `the gate drops a second celebration while one runs`() {
        val gate = CelebrationGate()
        assertTrue(gate.tryOpen())
        assertFalse(gate.tryOpen())
        gate.release()
        assertTrue(gate.tryOpen())
    }
}
