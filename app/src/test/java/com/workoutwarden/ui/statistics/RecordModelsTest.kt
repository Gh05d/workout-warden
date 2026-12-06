package com.workoutwarden.ui.statistics

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordModelsTest {
    private val today = day("2026-12-02")

    @Test
    fun `exercise records take weight, else reps, and flag only beaten values as new`() {
        val r = records(
            data(
                sets = listOf(
                    set("2026-11-01", 80.0, 5), set("2026-11-25", 82.5, 3), set("2026-11-30", 82.5, 4), set("2026-11-30", 0.0, 20),
                    set("2026-10-01", null, 10, slug = "pullup", name = "Pull-up"),
                    set("2026-12-01", 100.0, 5, slug = "squat", name = "Squat"),
                ),
            ),
            today,
        )
        val by = r.associateBy { it.title }
        assertEquals(Record("BENCH PRESS", "82.5 KG", day("2026-11-25"), true, RecordTarget.EXERCISE, "bench"), by["BENCH PRESS"])
        assertEquals("10 REPS", by.getValue("PULL-UP").value)
        assertEquals(false, by.getValue("SQUAT").isNew)
        assertEquals(listOf("BENCH PRESS", "SQUAT", "PULL-UP"), r.map { it.title })
    }

    @Test
    fun `a record older than two weeks is not new`() {
        val r = records(data(sets = listOf(set("2026-10-01", 80.0, 5), set("2026-11-18", 85.0, 5))), today).single()
        assertEquals(false, r.isNew)
        val fresh = records(data(sets = listOf(set("2026-10-01", 80.0, 5), set("2026-11-19", 85.0, 5))), today).single()
        assertEquals(true, fresh.isNew)
    }

    @Test
    fun `sets without a positive value create no record`() {
        assertEquals(emptyList<Record>(), records(data(sets = listOf(set("2026-11-30", 0.0, 0), set("2026-11-30", null, null))), today))
    }

    @Test
    fun `activity records need a duration, and pace needs at least one km`() {
        val r = records(
            data(
                activities = listOf(
                    act("2026-11-14", "run", minutes = 30, km = 6.0), act("2026-11-29", "run", minutes = 40, km = 8.4),
                    act("2026-11-30", "run", minutes = 2, km = 0.5), act("2026-11-20", "altinha"),
                ),
            ),
            today,
        ).associateBy { it.title }
        assertEquals("8.4 KM", r.getValue("RUNNING · LONGEST DISTANCE").value)
        assertEquals(Record("RUNNING · FASTEST PACE", "4:46 /KM", day("2026-11-29"), true, RecordTarget.ACTIVITY, "run"), r["RUNNING · FASTEST PACE"])
        assertEquals("0.7 H", r.getValue("RUNNING · LONGEST SESSION").value)
        assertEquals(null, r["ALTINHA · LONGEST SESSION"])
    }

    @Test
    fun `longest week streak and its last day`() {
        val days = listOf("2026-10-05", "2026-10-14", "2026-10-25", "2026-11-10", "2026-11-20").map(::day).toSet()
        assertEquals(3 to day("2026-10-25"), longestWeekStreak(days))
        assertEquals(null, longestWeekStreak(emptySet()))
        val streak = records(data(activities = days.map { act(it.toString()) }), today).single { it.title == "LONGEST WEEK STREAK" }
        assertEquals(Record("LONGEST WEEK STREAK", "3 WEEKS", day("2026-10-25"), false, RecordTarget.NONE, null), streak)
        assertEquals("1 WEEK", records(data(activities = listOf(act("2026-12-01"))), today).single().value)
    }

    @Test
    fun `an equally long later streak wins`() {
        val days = listOf("2026-10-05", "2026-10-14", "2026-11-10", "2026-11-20").map(::day).toSet()
        assertEquals(2 to day("2026-11-20"), longestWeekStreak(days))
    }

    @Test
    fun `no data, no records`() = assertEquals(emptyList<Record>(), records(data(), today))
}
