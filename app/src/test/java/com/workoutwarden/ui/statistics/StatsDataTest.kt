package com.workoutwarden.ui.statistics

import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.Plan
import com.workoutwarden.data.StatsSessionRow
import com.workoutwarden.data.StatsSetRow
import com.workoutwarden.data.StatsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class StatsDataTest {
    private val zone = ZoneId.of("Asia/Bangkok")

    @Test
    fun `an early-morning session counts on the local day`() {
        val snap = StatsSnapshot(
            sessions = listOf(StatsSessionRow(1, 1, "2026-11-30 23:30:00", null), StatsSessionRow(2, 1, "garbage", 100)),
            sets = listOf(StatsSetRow(1, "lunge", "Lunge", perSide = true, weight = 20.0, reps = 6), StatsSetRow(2, "bench", "Bench", false, 80.0, 5)),
            activitySessions = emptyList(),
            plans = listOf(Plan(1, "surf", "Surf Plan", null)),
            sessionMinutes = 30,
        )
        val d = statsData(snap, zone)
        assertEquals(listOf(StrengthSession(1, 1, day("2026-12-01"), 0)), d.sessions)
        assertEquals(listOf(LoggedSet(day("2026-12-01"), "lunge", "Lunge", 20.0, 12)), d.sets)
        assertEquals(mapOf(1L to "Surf Plan"), d.planNames)
    }

    @Test
    fun `activities keep their own day, drop nonsense values and sort ascending`() {
        fun row(id: Long, at: String, minutes: Int?, km: Double?, kcal: Int?) =
            ActivitySession(id, 181, "run", "Running", at, minutes, km, null, null, null, kcal, null)
        val snap = StatsSnapshot(emptyList(), emptyList(), listOf(row(2, "2026-11-20", 0, 0.0, null), row(1, "2026-11-10", 30, 5.0, 300), row(3, "nope", 10, 1.0, 1)), emptyList(), 30)
        val d = statsData(snap, zone)
        assertEquals(
            listOf(
                ActivityEntry(181, "run", "Running", day("2026-11-10"), 30, 5.0, null, null, 300),
                ActivityEntry(181, "run", "Running", day("2026-11-20"), null, null, null, null, 0),
            ),
            d.activities,
        )
        assertEquals(day("2026-11-10"), d.earliest)
        assertEquals(setOf(day("2026-11-10"), day("2026-11-20")), d.trainingDays)
        assertEquals(false, d.isEmpty)
        assertEquals(true, statsData(StatsSnapshot(emptyList(), emptyList(), emptyList(), emptyList(), 30), zone).isEmpty)
    }
}
