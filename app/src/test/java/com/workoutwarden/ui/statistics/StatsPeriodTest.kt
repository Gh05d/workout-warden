package com.workoutwarden.ui.statistics

import org.junit.Assert.assertEquals
import org.junit.Test

class StatsPeriodTest {
    private val today = day("2026-12-02") // a Wednesday

    @Test
    fun `week ranges start on a Monday and the previous period ends on the same weekday`() {
        assertEquals(Period(day("2026-11-09"), day("2026-12-02")), currentPeriod(StatsRange.W4, today, null))
        assertEquals(Period(day("2026-10-12"), day("2026-11-04")), previousPeriod(StatsRange.W4, today))
        assertEquals(Period(day("2026-09-14"), day("2026-12-02")), currentPeriod(StatsRange.W12, today, null))
    }

    @Test
    fun `year and all use calendar months`() {
        assertEquals(Period(day("2026-01-01"), day("2026-12-02")), currentPeriod(StatsRange.YEAR, today, null))
        assertEquals(Period(day("2025-01-01"), day("2025-12-02")), previousPeriod(StatsRange.YEAR, today))
        assertEquals(Period(day("2026-05-01"), day("2026-12-02")), currentPeriod(StatsRange.ALL, today, day("2026-05-17")))
        assertEquals(Period(day("2026-12-01"), day("2026-12-02")), currentPeriod(StatsRange.ALL, today, null))
        assertEquals(null, previousPeriod(StatsRange.ALL, today))
    }

    @Test
    fun `buckets are whole weeks or months, oldest first`() {
        val w = buckets(StatsRange.W4, currentPeriod(StatsRange.W4, today, null))
        assertEquals(listOf("W46", "W47", "W48", "W49"), w.map { it.label })
        assertEquals(Bucket(day("2026-11-30"), day("2026-12-06"), "W49"), w.last())
        val m = buckets(StatsRange.YEAR, currentPeriod(StatsRange.YEAR, today, null))
        assertEquals(12, m.size)
        assertEquals(Bucket(day("2026-12-01"), day("2026-12-31"), "DEC"), m.last())
    }

    @Test
    fun `a period contains both of its ends`() {
        val p = Period(day("2026-11-09"), day("2026-12-02"))
        assertEquals(listOf(false, true, true, false), listOf("2026-11-08", "2026-11-09", "2026-12-02", "2026-12-03").map { day(it) in p })
    }
}
