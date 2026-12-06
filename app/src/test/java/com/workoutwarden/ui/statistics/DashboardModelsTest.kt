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
}
