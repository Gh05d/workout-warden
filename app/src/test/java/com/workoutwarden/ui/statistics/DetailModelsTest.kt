package com.workoutwarden.ui.statistics

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailModelsTest {
    private val today = day("2026-12-02")

    @Test
    fun `exercise detail charts the daily best and names the record`() {
        val d = exerciseDetail(data(sets = listOf(set("2026-11-01", 80.0, 5), set("2026-11-01", 70.0, 8), set("2026-11-25", 82.5, 3))), "bench", today)!!
        assertEquals("BENCH PRESS", d.name)
        assertEquals(ChartSeries(Metric.WEIGHT, listOf(ChartPoint(day("2026-11-01"), 80.0), ChartPoint(day("2026-11-25"), 82.5))), d.series)
        assertEquals("RECORD 82.5 KG · 25.11.2026", d.record)
        assertEquals(null, exerciseDetail(data(), "bench", today))
    }

    @Test
    fun `a bodyweight exercise charts reps`() {
        val d = exerciseDetail(data(sets = listOf(set("2026-11-01", null, 10), set("2026-11-08", 0.0, 12))), "bench", today)!!
        assertEquals(ChartSeries(Metric.REPS, listOf(ChartPoint(day("2026-11-01"), 10.0), ChartPoint(day("2026-11-08"), 12.0))), d.series)
        assertEquals("RECORD 12 REPS · 08.11.2026", d.record)
    }

    @Test
    fun `activity detail sums up, offers only metrics with data and ranks spots`() {
        val runs = data(
            activities = listOf(
                act("2026-11-14", "run", minutes = 30, km = 6.0, spot = "Beach Road", rating = 4, kcal = 300),
                act("2026-11-14", "run", minutes = 30, km = 4.0, spot = "beach road ", kcal = 300),
                act("2026-11-29", "run", km = 2.0, spot = "Hill", rating = 5),
            ),
        )
        val d = activityDetail(runs, "run")!!
        assertEquals("RUNNING", d.name)
        assertEquals("3 SESSIONS · 1.0 H · ~600 KCAL · 12 KM", d.header)
        assertEquals(listOf(ActivityMetric.DURATION, ActivityMetric.DISTANCE, ActivityMetric.PACE, ActivityMetric.RATING), d.metrics)
        assertEquals(listOf(SpotRow("beach road", 2, "★ 4.0"), SpotRow("Hill", 1, "★ 5.0")), d.spots)
        assertEquals(ChartSeries(Metric.PACE, listOf(ChartPoint(day("2026-11-14"), 360.0))), activitySeries(runs, "run", ActivityMetric.PACE))
        assertEquals(listOf(10.0, 2.0), activitySeries(runs, "run", ActivityMetric.DISTANCE).points.map { it.value })
        assertEquals(listOf(60.0), activitySeries(runs, "run", ActivityMetric.DURATION).points.map { it.value })
        assertEquals(ChartSeries(Metric.RATING, listOf(ChartPoint(day("2026-11-14"), 4.0), ChartPoint(day("2026-11-29"), 5.0))), activitySeries(runs, "run", ActivityMetric.RATING))
    }

    @Test
    fun `an untimed activity offers no metric and a bare header`() {
        val d = activityDetail(data(activities = listOf(act("2026-11-10", "altinha"), act("2026-11-10", minutes = 60))), "altinha")!!
        assertEquals("1 SESSION", d.header)
        assertEquals(emptyList<ActivityMetric>(), d.metrics)
        assertEquals(emptyList<SpotRow>(), d.spots)
        assertEquals(null, activityDetail(data(), "altinha"))
    }

    @Test
    fun `at most five spots, the busiest first`() {
        val spots = listOf("A", "B", "B", "C", "D", "E", "F", " ")
        val d = activityDetail(data(activities = spots.mapIndexed { i, s -> act("2026-11-%02d".format(i + 1), spot = s) }), "surf")!!
        assertEquals(listOf("B", "A", "C", "D", "E"), d.spots.map { it.name })
    }
}
