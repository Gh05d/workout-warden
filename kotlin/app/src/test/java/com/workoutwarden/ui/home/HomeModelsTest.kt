package com.workoutwarden.ui.home

import androidx.compose.ui.graphics.Color
import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.HomeSummary
import com.workoutwarden.data.Plan
import com.workoutwarden.data.Session
import com.workoutwarden.data.Week
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.activityColor
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.theme.WardenColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class HomeModelsTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val bangkok: ZoneId = ZoneId.of("Asia/Bangkok")
    private val plan = Plan(1, "surf", "Surf", "5-day plan")

    private fun session(id: Long, dayIndex: Int, finished: Boolean, trainedAt: String? = null, label: String? = null, name: String = "Lower") =
        Session(id, 1, dayIndex, label, name, trainedAt, finished, null, null, emptyList())

    private fun week(id: Long, finished: Boolean, vararg sessions: Session) = Week(id, 1, "Surf", "2026-07-20 08:00:00", finished, sessions.toList())

    // ----- dates -----

    @Test
    fun `short dates are local days`() {
        assertEquals("22.07", shortLocalDate("2026-07-22 12:00:00", utc))
        assertEquals("23.07", shortLocalDate("2026-07-22 18:30:00", bangkok))
        assertNull(shortLocalDate(null, utc))
        assertNull(shortLocalDate("garbage", utc))
    }

    // ----- next up (NextSessionCard.tsx) -----

    @Test
    fun `no week yet prompts week 1`() {
        assertEquals(NextUp.NewWeek("Ready to start?", "Tap to start Week 1"), nextUp(HomeSummary(plan, null, null)))
    }

    @Test
    fun `a finished week prompts the next one`() {
        val w = week(7, true, session(1, 1, true))
        assertEquals(NextUp.NewWeek("Week 7 done!", "Tap to start Week 8"), nextUp(HomeSummary(plan, w, null)))
    }

    @Test
    fun `an open week starts its next session`() {
        val s = session(2, 2, false, label = "Tue", name = "Upper")
        val w = week(3, false, session(1, 1, true), s, session(3, 3, false))
        assertEquals(NextUp.Start("Upper: Tue", "Week 3 • day 2/3", weekId = 3, dayIndex = 2), nextUp(HomeSummary(plan, w, s)))
    }

    @Test
    fun `an open week without a next session renders safely`() {
        assertEquals(NextUp.Missing, nextUp(HomeSummary(plan, week(3, false, session(1, 1, true)), null)))
    }

    // ----- progress card (ProgressCard.tsx) -----

    @Test
    fun `progress shows first trained day and last only when done`() {
        val open = week(1, false, session(1, 1, true, "2026-07-21 12:00:00"), session(2, 2, true, "2026-07-20 12:00:00"), session(3, 3, false))
        assertEquals(WeekProgress(2, 3, 2 / 3f, "20.07 – ?"), weekProgress(open, utc))
        val done = week(1, true, session(1, 1, true, "2026-07-21 12:00:00"), session(2, 2, true, "2026-07-22 18:30:00"))
        assertEquals("21.07 – 23.07", weekProgress(done, bangkok).dateRange)
        assertEquals("", weekProgress(week(1, false, session(1, 1, false)), utc).dateRange)
        assertEquals(0f, weekProgress(week(1, false), utc).fraction, 0f)
    }

    // ----- week strip (CurrentWeekStrip.tsx) -----

    private val wed = LocalDate.of(2026, 7, 22) // Mon 07-20 .. Sun 07-26
    private val slugs = mapOf(1L to "surf", 2L to "altinha")

    @Test
    fun `scheduled days are a checklist, unscheduled days paint what was logged`() {
        val m = stripModel(
            today = wed,
            heat = mapOf("2026-07-25" to HeatmapDatum(1, 1)),
            activityHeat = mapOf("2026-07-25" to listOf(ActivityDayEntry(1, 1)), "2026-07-26" to listOf(ActivityDayEntry(2, 1))),
            scheduled = setOf(0, 1, 2, 3, 4),
            completed = setOf(0, 2),
            activePlanId = 1,
            slugOf = slugs::get,
            sessionsDone = 2,
            sessionsTotal = 5,
        )
        val p = planColor(1)
        // Mon: scheduled + done → plan colours, ✓
        assertEquals(StripCell("MO", false, p.bg, p.fg, emptyList(), emptyList(), p.fg, "✓", p.fg), m.cells[0])
        // Tue: scheduled, open → quiet dot in the accent, muted label, empty paper cell
        assertEquals(StripCell("TU", false, WardenColors.paper, WardenColors.rule, emptyList(), emptyList(), WardenColors.muted, "•", p.fg), m.cells[1])
        // Wed is today
        assertTrue(m.cells[2].isToday)
        // Sat: unscheduled, plan + surf → banded bg fill and fg rail, first band is the representative colour
        val s = activityColor("surf")
        assertEquals(StripCell("SA", false, p.bg, p.fg, listOf(p.bg, s.bg), listOf(p.fg, s.fg), p.fg, "✓", p.fg), m.cells[5])
        // Sun: unscheduled, altinha only → single colour, no bands
        val a = activityColor("altinha")
        assertEquals(StripCell("SU", false, a.bg, a.fg, listOf(a.bg), listOf(a.fg), a.fg, "✓", a.fg), m.cells[6])
        // progress counts scheduled days only: 2 of 5
        assertEquals(0.4f, m.progress!!, 1e-6f)
        assertEquals("2/5", m.counter)
    }

    @Test
    fun `a plan without weekday labels has no progress bar and rest-day cells`() {
        val m = stripModel(wed, emptyMap(), emptyMap(), emptySet(), emptySet(), 1, slugs::get, null, null)
        assertNull(m.progress)
        assertNull(m.counter)
        assertEquals(StripCell("MO", false, WardenColors.paper, WardenColors.rule, emptyList(), emptyList(), WardenColors.ghost, " ", Color.Transparent), m.cells[0])
    }

    // ----- heatmap (HeatmapCard.tsx) -----

    @Test
    fun `grid is 7 rows by 16 weeks ending this week, window starts 15 weeks before this Monday`() {
        val m = heatmapModel(wed, emptyMap(), emptyMap(), listOf(plan), emptyList())
        assertEquals(7, m.rows.size)
        assertTrue(m.rows.all { it.size == HEATMAP_WEEKS })
        assertEquals("2026-04-06", m.rows[0][0].key)
        assertEquals("2026-07-26", m.rows[6][15].key)
        assertTrue(m.rows[2][15].isToday)
        assertTrue(m.rows[3][15].isFuture)
        assertEquals(LocalDate.of(2026, 4, 6), heatmapFrom(wed))
        assertTrue(m.isEmpty)
        assertEquals(0, m.streak)
    }

    @Test
    fun `cells use bg for one entry, fg from two, bands for several sources`() {
        val heat = mapOf("2026-07-20" to HeatmapDatum(count = 1, planId = 1), "2026-07-21" to HeatmapDatum(count = 2, planId = 1))
        val act = mapOf("2026-07-20" to listOf(ActivityDayEntry(1, 1)))
        val m = heatmapModel(wed, heat, act, listOf(plan), listOf(Activity(1, "surf", "Surfing")))
        assertEquals(listOf(planColor(1).fg, activityColor("surf").fg), m.rows[0][15].colors) // 2 entries → fg bands
        assertEquals(listOf(planColor(1).fg), m.rows[1][15].colors) // count 2 → fg
        assertEquals(emptyList<Color>(), m.rows[3][14].colors)
        assertEquals(listOf(LegendEntry("SURF", planColor(1).fg), LegendEntry("SURFING", activityColor("surf").fg)), m.legend)
        assertEquals(1, m.streak)
        assertEquals(2, m.last30)
    }

    // ----- profile form (ProfileModal.tsx) -----

    @Test
    fun `profile form validates like the RN sheet`() {
        val ok = ProfileForm("82,5", "180", "1990", Sex.Male, "75")
        assertEquals(UserProfile(82.5, 180.0, 1990, Sex.Male, 75), ok.toProfile(2026))
        assertNull(ok.copy(weight = "19").toProfile(2026))
        assertNull(ok.copy(height = "251").toProfile(2026))
        assertNull(ok.copy(birthYear = "2027").toProfile(2026))
        assertNull(ok.copy(birthYear = "1919").toProfile(2026))
        assertNull(ok.copy(sex = null).toProfile(2026))
        assertNull(ok.copy(sessionMinutes = "0").toProfile(2026))
        assertNull(ok.copy(sessionMinutes = "").toProfile(2026))
        assertEquals(ProfileForm("", "", "", null, "60"), ProfileForm.from(null))
        assertEquals(ProfileForm("80", "180", "1990", Sex.Male, "60"), ProfileForm.from(UserProfile(80.0, 180.0, 1990, Sex.Male, 60)))
    }

    // ----- vibe card -----

    @Test
    fun `puppy url comes only from a success response`() {
        assertEquals(
            "https://images.dog.ceo/breeds/hound-afghan/n02088094_1003.jpg",
            parsePuppyUrl("""{"message":"https:\/\/images.dog.ceo\/breeds\/hound-afghan\/n02088094_1003.jpg","status":"success"}"""),
        )
        assertNull(parsePuppyUrl("""{"message":"nope","status":"error"}"""))
        assertNull(parsePuppyUrl("not json"))
    }

    @Test
    fun `puppy images decode at the largest power-of-two step still wide enough`() {
        assertEquals(2, puppySampleSize(width = 4000, targetWidth = 1080))
        assertEquals(4, puppySampleSize(width = 4400, targetWidth = 1080))
        assertEquals(1, puppySampleSize(width = 800, targetWidth = 1080))
        assertEquals(1, puppySampleSize(width = 0, targetWidth = 1080))
    }
}
