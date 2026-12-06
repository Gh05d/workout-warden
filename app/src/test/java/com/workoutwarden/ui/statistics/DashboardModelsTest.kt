package com.workoutwarden.ui.statistics

import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardModelsTest {
    private val period = Period(day("2026-11-09"), day("2026-12-02"))

    // ----- totals / tiles -----

    @Test
    fun `totals count days, hours, kcal and tonnage inside the period`() {
        val d = data(
            sessions = listOf(sess("2026-11-01"), sess("2026-11-10"), sess("2026-11-12")),
            sets = listOf(set("2026-11-01", 100.0, 10), set("2026-11-10", 80.0, 5), set("2026-11-10", 0.0, 8), set("2026-11-10", 50.0, null), set("2026-11-10", null, 12)),
            activities = listOf(act("2026-11-12", minutes = 90, kcal = 600), act("2026-11-20", slug = "run")),
        )
        assertEquals(Totals(days = 3, minutes = 150, kcal = 900, movedKg = 400.0), totals(d, period))
    }

    @Test
    fun `an empty period is all zero`() = assertEquals(Totals(0, 0, 0, 0.0), totals(data(sessions = listOf(sess("2026-01-05"))), period))

    @Test
    fun `tiles format values and deltas`() {
        val t = tiles(Totals(41, 3120, 28400, 64200.0), Totals(35, 2786, 26055, 66186.0))
        assertEquals(listOf("TRAINING DAYS", "HOURS", "KCAL", "MOVED"), t.map { it.label })
        assertEquals(listOf("41", "~52.0", "~28 400", "64.2 T"), t.map { it.value })
        assertEquals(listOf("▲ +6", "▲ +12 %", "▲ +9 %", "▼ −3 %"), t.map { it.delta })
        assertEquals(listOf(true, true, true, false), t.map { it.up })
    }

    @Test
    fun `no delta without a previous period, from zero, or when unchanged`() {
        val none = listOf<String?>(null, null, null, null)
        assertEquals(none, tiles(Totals(3, 150, 900, 400.0), null).map { it.delta })
        assertEquals(none, tiles(Totals(3, 150, 900, 400.0), Totals(0, 0, 0, 0.0)).map { it.delta })
        assertEquals(none, tiles(Totals(3, 150, 900, 400.0), Totals(3, 150, 900, 400.0)).map { it.delta })
        assertEquals("850 KG", tiles(Totals(1, 30, 150, 850.4), null)[3].value)
        assertEquals("▼ −2", tiles(Totals(3, 0, 0, 0.0), Totals(5, 0, 0, 0.0))[0].delta)
    }

    @Test
    fun `grouped ints and hours`() {
        assertEquals(listOf("0", "999", "1 000", "18 400", "1 234 567"), listOf(0, 999, 1000, 18400, 1234567).map(::groupedInt))
        assertEquals("31.5", hoursText(1890))
    }

    // ----- stacked chart -----

    private val two = listOf(Bucket(day("2026-11-23"), day("2026-11-29"), "W48"), Bucket(day("2026-11-30"), day("2026-12-06"), "W49"))
    private val mixed = data(
        sessions = listOf(sess("2026-11-24"), sess("2026-11-26"), sess("2026-12-01", planId = 2)),
        activities = listOf(act("2026-11-25", minutes = 120, kcal = 800), act("2026-11-28"), act("2026-12-01", slug = "run", minutes = 30, km = 5.0, kcal = 300)),
    )

    @Test
    fun `bars stack plans first, then activities, in hours`() {
        val c = stackChart(mixed, two, ChartUnit.HOURS)
        assertEquals(listOf(StackSegment(Source.PlanSource(1), 60.0), StackSegment(Source.ActivitySource(1, "surf"), 120.0)), c.bars[0].segments)
        assertEquals(listOf(StackSegment(Source.PlanSource(2), 30.0), StackSegment(Source.ActivitySource(181, "run"), 30.0)), c.bars[1].segments)
        assertEquals(180.0, c.max, 0.0)
        assertEquals(listOf("SURF PLAN", "GYM", "SURFING", "RUNNING"), c.legend.map { it.label })
    }

    @Test
    fun `kcal unit and the summary line`() {
        val c = stackChart(mixed, two, ChartUnit.KCAL)
        assertEquals(1100.0, c.bars[0].total, 0.0)
        assertEquals("W48 · SURF PLAN 2× · SURFING 2× / 2.0H · ~1 100 KCAL", c.bars[0].summary)
        assertEquals("W49 · NOTHING LOGGED", stackChart(data(), two, ChartUnit.HOURS).bars[1].summary)
    }

    @Test
    fun `an untimed activity has no hours segment but stays in the summary`() {
        val c = stackChart(data(activities = listOf(act("2026-11-25"))), two, ChartUnit.HOURS)
        assertEquals(emptyList<StackSegment>(), c.bars[0].segments)
        assertEquals("W48 · SURFING 1×", c.bars[0].summary)
        assertEquals(0.0, c.max, 0.0)
    }

    @Test
    fun `an unknown plan still gets a legend label`() {
        val c = stackChart(data(sessions = listOf(sess("2026-11-24", planId = 9))), two, ChartUnit.HOURS)
        assertEquals(listOf("PLAN 9"), c.legend.map { it.label })
    }

    @Test
    fun `label step thins many bars`() {
        assertEquals(listOf(1, 2, 3, 1), listOf(12, 13, 36, 0).map { barLabelStep(it) })
    }

    // ----- rows and the dashboard -----

    @Test
    fun `activity rows show count, hours and rating, runs show distance and pace`() {
        val rows = activityRows(
            data(
                activities = listOf(
                    act("2026-11-10", minutes = 120, rating = 4), act("2026-11-12", minutes = 90, rating = 5), act("2026-11-13"),
                    act("2026-11-14", "run", minutes = 30, km = 6.0), act("2026-11-29", "run", minutes = 40, km = 8.0), act("2026-11-30", "run", km = 2.5),
                    act("2026-11-20", "altinha"), act("2026-10-01", "climb", minutes = 60),
                ),
            ),
            period,
        )
        assertEquals(
            listOf(
                ActivityRow("surf", "SURFING", "3× · 3.5 H · ★ 4.5"),
                ActivityRow("altinha", "ALTINHA", "1×"),
                ActivityRow("run", "RUNNING", "3× · 16.5 KM · Ø 5:00 /KM"),
            ),
            rows,
        )
    }

    @Test
    fun `exercise rows show the period best and the change from first to last day`() {
        val rows = exerciseRows(
            data(
                sets = listOf(
                    set("2026-10-01", 120.0, 1),
                    set("2026-11-10", 80.0, 5), set("2026-11-20", 85.0, 3), set("2026-11-30", 82.5, 5),
                    set("2026-11-12", null, 10, "pullup", "Pull-up"), set("2026-12-01", null, 12, "pullup", "Pull-up"),
                    set("2026-11-11", 100.0, 5, "squat", "Squat"),
                    set("2026-11-15", 0.0, 0, "plank", "Plank"),
                ),
            ),
            period,
        )
        assertEquals(
            listOf(
                ExerciseRow("pullup", "PULL-UP", "12 REPS", "▲ +2", true),
                ExerciseRow("bench", "BENCH PRESS", "85 KG", "▲ +2.5", true),
                ExerciseRow("squat", "SQUAT", "100 KG", null, true),
            ),
            rows,
        )
    }

    @Test
    fun `an exercise that got worse shows a down delta`() {
        val row = exerciseRows(data(sets = listOf(set("2026-11-10", 80.0, 5), set("2026-11-30", 77.5, 5))), period).single()
        assertEquals(ExerciseRow("bench", "BENCH PRESS", "80 KG", "▼ −2.5", false), row)
    }

    @Test
    fun `a dashboard over an empty period has zero tiles and empty lists`() {
        val d = dashboard(data(sessions = listOf(sess("2026-01-05"))), StatsRange.W4, ChartUnit.HOURS, day("2026-12-02"))
        assertEquals(listOf("0", "~0.0", "~0", "0 KG"), d.tiles.map { it.value })
        assertEquals(listOf<String?>(null, null, null, null), d.tiles.map { it.delta })
        assertEquals("PER WEEK", d.chartTitle)
        assertEquals(4, d.chart.bars.size)
        assertEquals(emptyList<ActivityRow>(), d.activities)
        assertEquals(emptyList<ExerciseRow>(), d.exercises)
        assertEquals("PER MONTH", dashboard(data(), StatsRange.ALL, ChartUnit.HOURS, day("2026-12-02")).chartTitle)
    }

    @Test
    fun `a dashboard compares with the period before`() {
        val d = dashboard(
            data(sessions = listOf(sess("2026-10-13"), sess("2026-11-10"), sess("2026-11-12"), sess("2026-11-06"))),
            StatsRange.W4, ChartUnit.HOURS, day("2026-12-02"),
        )
        // previous period 2026-10-12..2026-11-04: one session; 11-06 falls between the two.
        assertEquals("2", d.tiles[0].value)
        assertEquals("▲ +1", d.tiles[0].delta)
        assertEquals("▲ +100 %", d.tiles[1].delta)
    }

    @Test
    fun `all starts at the month of the first entry`() {
        val d = dashboard(data(activities = listOf(act("2026-09-17", minutes = 60))), StatsRange.ALL, ChartUnit.HOURS, day("2026-12-02"))
        assertEquals(listOf("09/26", "10/26", "11/26", "12/26"), d.chart.bars.map { it.label })
    }

    // ----- final review -----

    @Test
    fun `an empty current period shows no deltas even when the period before had data`() {
        assertEquals(listOf<String?>(null, null, null, null), tiles(Totals(0, 0, 0, 0.0), Totals(5, 300, 900, 400.0)).map { it.delta })
        val d = dashboard(data(sessions = listOf(sess("2026-10-13"))), StatsRange.W4, ChartUnit.HOURS, day("2026-12-02"))
        assertEquals(listOf<String?>(null, null, null, null), d.tiles.map { it.delta })
    }

    @Test
    fun `month bars of the whole history carry their year`() {
        val d = dashboard(data(activities = listOf(act("2025-11-17", minutes = 60))), StatsRange.ALL, ChartUnit.HOURS, day("2026-02-02"))
        assertEquals(listOf("11/25", "12/25", "01/26", "02/26"), d.chart.bars.map { it.label })
        assertEquals("11/25 · SURFING 1× / 1.0H", d.chart.bars[0].summary)
        val year = dashboard(data(), StatsRange.YEAR, ChartUnit.HOURS, day("2026-02-02"))
        assertEquals("FEB", year.chart.bars.last().label)
    }
}
