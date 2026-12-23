package com.workoutwarden.ui.activities

import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.ActivitySessionDraft
import com.workoutwarden.data.ActivitySessionPatch
import com.workoutwarden.data.Opt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ActivityModelsTest {
    private val today = LocalDate.of(2026, 8, 3)
    private val activities = listOf(Activity(1, "surf", "Surfing"), Activity(2, "altinha", "Altinha"), Activity(181, "run", "Running"))

    private fun session(slug: String = "surf", duration: Int? = 45, distance: Double? = null, spot: String? = null, kcal: Int? = null, note: String? = null) =
        ActivitySession(9, 1, slug, "Surfing", "2026-07-20", duration, distance, spot, note, 4, kcal, null)

    @Test
    fun `day labels and the stepper are local dates`() {
        assertEquals("MON 20.07.", activityDayLabel("2026-07-20"))
        assertEquals("SUN 02.08.", activityDayLabel("2026-08-02"))
        assertEquals("2026-07-31", stepDay("2026-08-01", -1, today))
        assertEquals("2026-08-03", stepDay("2026-08-03", 1, today))
        assertEquals("2026-08-03", stepDay("2026-08-02", 1, today))
    }

    @Test
    fun `a new form starts on the first activity and today`() {
        assertEquals(ActivityForm(1, "2026-08-03"), ActivityForm.create(activities, today))
        assertEquals(ActivityForm(0, "2026-08-03"), ActivityForm.create(emptyList(), today))
    }

    @Test
    fun `editing seeds every field`() {
        val f = ActivityForm.edit(session(slug = "run", duration = 25, distance = 5.0, spot = "Park", note = "fast\nwarm"))
        assertEquals(ActivityForm(1, "2026-07-20", "25", "5", "Park", listOf("fast", "warm"), 4), f)
        assertEquals(listOf(""), ActivityForm.edit(session()).notes)
    }

    @Test
    fun `drafts trim, join notes and keep distance only for runs`() {
        val form = ActivityForm(181, "2026-08-03", "25", "5,25", "  Park ", listOf(" fast ", "", "warm"), 5)
        assertEquals(
            ActivitySessionDraft(181, "2026-08-03", 25, "Park", "fast\nwarm", 5, 5.3),
            form.toDraft(runSelected = true),
        )
        assertNull(form.copy(activityId = 1).toDraft(runSelected = false)!!.distanceKm)
        assertEquals(5.2, form.copy(distance = "5,15").toDraft(runSelected = true)!!.distanceKm!!, 0.0)
        assertNull(form.copy(distance = "").toDraft(runSelected = true)!!.distanceKm)
        assertNull(form.copy(duration = "", spot = " ").toDraft(runSelected = true)!!.durationMinutes)
    }

    @Test
    fun `garbage blocks the save instead of being saved as untimed`() {
        val form = ActivityForm(181, "2026-08-03")
        assertTrue(form.check(runSelected = true).ok)
        assertTrue(form.copy(duration = "abc").check(false).durationInvalid)
        assertTrue(form.copy(duration = "0").check(false).durationInvalid)
        assertTrue(form.copy(distance = "1.2.3").check(true).distanceInvalid)
        assertTrue(form.copy(distance = "0").check(true).distanceInvalid)
        assertFalse(form.copy(distance = "abc").check(false).distanceInvalid) // not a run: ignored
        assertNull(form.copy(duration = "abc").toDraft(false))
        assertNull(ActivityForm(0, "2026-08-03").toDraft(false))
    }

    @Test
    fun `a patch sets every column`() {
        val d = ActivitySessionDraft(2, "2026-08-03", null, null, null, null, null)
        assertEquals(
            ActivitySessionPatch(Opt.Set(2L), Opt.Set("2026-08-03"), Opt.Set(null), Opt.Set(null), Opt.Set(null), Opt.Set(null), Opt.Set(null), Opt.Set(emptyList())),
            d.toPatch(),
        )
    }

    @Test
    fun `row meta shows duration, distance, pace, spot and kcal`() {
        assertEquals(listOf("45 MIN", "UWE", "~300 KCAL"), activityRowMeta(session(spot = "Uwe", kcal = 300)))
        assertEquals(listOf("—"), activityRowMeta(session(duration = null)))
        assertEquals(listOf("25 MIN", "5.2 KM", "4:48 /KM"), activityRowMeta(session(slug = "run", duration = 25, distance = 5.2)))
    }

    @Test
    fun `a distance that rounds to zero is not a distance`() {
        assertTrue(ActivityForm(181, "2026-08-03", distance = "0,04").check(runSelected = true).distanceInvalid)
        assertFalse(ActivityForm(181, "2026-08-03", distance = "0,05").check(runSelected = true).distanceInvalid)
    }

    @Test
    fun `stacked bar segments never overflow their area`() {
        // 2 dp minimum per segment + 1 dp gaps must still fit into 96 dp.
        val h = stackedHeights(listOf(600, 1, 1), max = 600, area = 96f)
        assertTrue(h.all { it >= 2f })
        assertTrue("total ${h.sum() + 2}", h.sum() + 2f <= 96f + 1e-3f)
        assertEquals(listOf(48f, 2f), stackedHeights(listOf(300, 1), max = 600, area = 96f).map { Math.round(it).toFloat() })
    }
}
