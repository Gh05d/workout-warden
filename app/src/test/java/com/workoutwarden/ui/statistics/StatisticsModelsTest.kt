package com.workoutwarden.ui.statistics

import com.workoutwarden.data.StatsPoint
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StatisticsModelsTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun `weight is charted when present, reps otherwise, never nulls`() {
        val weighted = chartSeries(listOf(StatsPoint("2026-07-20", 80.0, 5), StatsPoint("2026-07-22", null, 6), StatsPoint("2026-07-24", 82.5, 5)))
        assertEquals(Metric.WEIGHT, weighted.metric)
        assertEquals(listOf(ChartPoint(d("2026-07-20"), 80.0), ChartPoint(d("2026-07-24"), 82.5)), weighted.points)
        val bodyweight = chartSeries(listOf(StatsPoint("2026-07-20", null, 12), StatsPoint("2026-07-21", null, null)))
        assertEquals(ChartSeries(Metric.REPS, listOf(ChartPoint(d("2026-07-20"), 12.0))), bodyweight)
        assertEquals(ChartSeries(Metric.REPS, emptyList()), chartSeries(listOf(StatsPoint("garbage", 80.0, 5))))
    }

    @Test
    fun `y ticks are round steps from zero covering the max`() {
        assertEquals(listOf(0.0, 25.0, 50.0, 75.0, 100.0), yTicks(82.5))
        assertEquals(listOf(0.0, 5.0, 10.0, 15.0), yTicks(12.0))
        assertEquals(listOf(0.0, 25.0, 50.0, 75.0, 100.0), yTicks(100.0))
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0), yTicks(0.0))
        assertEquals("82.5 kg", yLabel(82.5, Metric.WEIGHT))
        assertEquals("15 reps", yLabel(15.0, Metric.REPS))
    }

    @Test
    fun `x positions follow elapsed time`() {
        assertEquals(0f, xFraction(d("2026-07-01"), d("2026-07-01"), d("2026-07-11")), 0f)
        assertEquals(0.5f, xFraction(d("2026-07-06"), d("2026-07-01"), d("2026-07-11")), 0f)
        assertEquals(0.5f, xFraction(d("2026-07-01"), d("2026-07-01"), d("2026-07-01")), 0f)
    }

    @Test
    fun `x labels switch to month-year beyond four months`() {
        assertEquals("21.07", formatXLabel(d("2026-07-21"), d("2026-06-01"), d("2026-08-01")))
        assertEquals("07/26", formatXLabel(d("2026-07-21"), d("2026-01-01"), d("2026-08-01")))
    }

    @Test
    fun `at most four x labels, first and last always`() {
        val pts = (1..10).map { ChartPoint(d("2026-07-01").plusDays(it.toLong()), 1.0) }
        assertEquals(listOf(pts[0].date, pts[3].date, pts[6].date, pts[9].date), xLabelDates(pts))
        assertEquals(listOf(pts[0].date, pts[1].date), xLabelDates(pts.take(2)))
        assertEquals(emptyList<LocalDate>(), xLabelDates(emptyList()))
    }

    @Test
    fun `reps ticks never go below one rep`() {
        assertEquals(listOf(0.0, 1.0), yTicks(1.0, wholeSteps = true))
        assertEquals(listOf(0.0, 1.0, 2.0), yTicks(2.0, wholeSteps = true))
        assertEquals(listOf(0.0, 5.0, 10.0, 15.0), yTicks(12.0, wholeSteps = true))
        assertEquals(listOf(0.0, 0.25, 0.5, 0.75, 1.0), yTicks(1.0))
    }

    @Test
    fun `x labels are spread by time, not by index`() {
        // 19 sessions in one week, one six months later: only the two ends get a label.
        val week = (0..18).map { ChartPoint(d("2026-01-05").plusDays((it % 7).toLong()), 1.0) }.sortedBy { it.date }
        val pts = week + ChartPoint(d("2026-07-05"), 1.0)
        assertEquals(listOf(d("2026-01-05"), d("2026-07-05")), xLabelDates(pts))
    }

    @Test
    fun `bars are as narrow as the closest two training days`() {
        val pts = listOf(ChartPoint(d("2026-01-01"), 1.0), ChartPoint(d("2026-01-02"), 1.0), ChartPoint(d("2026-01-11"), 1.0))
        assertEquals(0.1f, minGapFraction(pts)!!, 1e-6f)
        assertEquals(null, minGapFraction(pts.take(1)))
    }

    @Test
    fun `pace labels read as minutes and seconds`() = assertEquals("4:46 /km", yLabel(286.0, Metric.PACE))
}
