package com.workoutwarden.domain

import com.workoutwarden.data.ActivitySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ActivityStatsTest {
    private fun sess(
        id: Long = 1,
        activityId: Long = 1,
        slug: String = "surf",
        name: String = "Surf",
        performedAt: String = "2026-08-05",
        durationMinutes: Int? = null,
        kcal: Int? = null,
        distanceKm: Double? = null,
    ) = ActivitySession(id, activityId, slug, name, performedAt, durationMinutes, distanceKm, null, null, null, kcal, "2026-08-05 12:00:00")

    @Test
    fun `iso week numbers across year edges`() {
        assertEquals(32, isoWeekNumber(LocalDate.parse("2026-08-05")))
        assertEquals(1, isoWeekNumber(LocalDate.parse("2026-01-01")))
        assertEquals(53, isoWeekNumber(LocalDate.parse("2027-01-01"))) // Fri → ISO week 53 of 2026
    }

    @Test
    fun `groups into ISO weeks, newest first, totals by activity`() {
        val groups = groupByIsoWeek(
            listOf(
                sess(id = 3, performedAt = "2026-08-05", durationMinutes = 90),
                sess(id = 2, performedAt = "2026-08-03", activityId = 2, name = "Altinha", slug = "altinha", durationMinutes = 120),
                sess(id = 1, performedAt = "2026-07-28", durationMinutes = 60),
            ),
        )
        assertEquals(listOf("2026-08-03", "2026-07-27"), groups.map { it.key })
        assertEquals("W32 2026", groups[0].label)
        assertEquals(listOf(3L, 2L), groups[0].sessions.map { it.id })
        assertEquals(
            listOf(ActivityTotals(1, "Surf", 1, 90, 0), ActivityTotals(2, "Altinha", 1, 120, 0)),
            groups[0].totals,
        )
    }

    @Test
    fun `labels a New-Year week with its ISO year`() {
        // Mon 2026-12-28 .. Sun 2027-01-03 is W53 of 2026, anchored on its Thursday.
        assertEquals("W53 2026", groupByIsoWeek(listOf(sess(performedAt = "2027-01-02"))).single().label)
        assertEquals("W1 2027", groupByIsoWeek(listOf(sess(performedAt = "2027-01-04"))).single().label)
    }

    @Test
    fun `untimed sessions count without minutes, null kcal counts as 0`() {
        val g = groupByIsoWeek(
            listOf(
                sess(id = 1, performedAt = "2026-08-04", durationMinutes = 90, kcal = 455),
                sess(id = 2, performedAt = "2026-08-05", durationMinutes = 60, kcal = 300),
                sess(id = 3, performedAt = "2026-08-06", durationMinutes = null, kcal = null),
            ),
        ).single()
        assertEquals(listOf(ActivityTotals(1, "Surf", 3, 150, 755)), g.totals)
    }

    @Test
    fun `formatTotals renders counts, hours and known kcal`() {
        assertEquals(
            "SURF 3× / 5.0H · ALTINHA 1×",
            formatTotals(listOf(ActivityTotals(1, "Surf", 3, 300, 0), ActivityTotals(2, "Altinha", 1, 0, 0))),
        )
        assertEquals(
            "SURF 2× / 2.5H · ALTINHA 1× · ~755 KCAL",
            formatTotals(listOf(ActivityTotals(1, "Surf", 2, 150, 755), ActivityTotals(2, "Altinha", 1, 0, 0))),
        )
        assertEquals("SURF 1× / 1.0H", formatTotals(listOf(ActivityTotals(1, "Surf", 1, 60, 0))))
    }

    private val today = LocalDate.parse("2026-08-05") // Wednesday, ISO week 32

    @Test
    fun `one bar per week incl gap weeks, oldest first`() {
        val bars = weeklyBarData(listOf(sess(id = 1, performedAt = "2026-08-04", durationMinutes = 90), sess(id = 2, performedAt = "2026-07-20", durationMinutes = 60)), today, 4)
        assertEquals(listOf("W29", "W30", "W31", "W32"), bars.map { it.label })
        assertEquals(listOf(0, 60, 0, 90), bars.map { it.totalMinutes })
    }

    @Test
    fun `bars stack per activity and add the plinth for untimed sessions`() {
        val bars = weeklyBarData(
            listOf(
                sess(id = 1, performedAt = "2026-08-04", durationMinutes = 90),
                sess(id = 2, performedAt = "2026-08-05", activityId = 2, name = "Altinha", slug = "altinha", durationMinutes = null),
            ),
            today,
            1,
        )
        assertEquals(listOf(BarSegment(1, 90), BarSegment(2, UNTIMED_PLINTH_MINUTES)), bars.single().segments)
        assertEquals(90 + UNTIMED_PLINTH_MINUTES, bars.single().totalMinutes)
        assertEquals(90, bars.single().timedMinutes)
    }

    @Test
    fun `bars ignore sessions older than the window`() {
        assertTrue(weeklyBarData(listOf(sess(performedAt = "2026-01-05", durationMinutes = 60)), today, 2).all { it.totalMinutes == 0 })
    }

    @Test
    fun `pace is minutes and seconds per km`() {
        assertEquals("4:46 /km", formatPace(50, 10.5)) // 285.7 s
        assertEquals("1:15 /km", formatPace(1, 0.8))
    }

    @Test
    fun `pace rounds the total seconds, never renders 60 seconds`() {
        assertEquals("5:00 /km", formatPace(5, 1.00001)) // 299.997 s
    }

    @Test
    fun `no pace without a positive duration and distance`() {
        assertNull(formatPace(null, 10.0))
        assertNull(formatPace(50, null))
        assertNull(formatPace(0, 10.0))
        assertNull(formatPace(50, 0.0))
        assertNull(formatPace(50, -1.0))
    }
}
