package com.workoutwarden.ui.statistics

import com.workoutwarden.data.StatsPoint
import com.workoutwarden.domain.plainNumber
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

enum class Metric(val suffix: String) { WEIGHT("kg"), REPS("reps") }

data class ChartPoint(val date: LocalDate, val value: Double)

data class ChartSeries(val metric: Metric, val points: List<ChartPoint>)

/** Statistics.tsx: max weight per day when any exists, else max reps (bodyweight
 * exercises) — only non-null points, unparseable dates skipped. */
fun chartSeries(stats: List<StatsPoint>): ChartSeries {
    val weight = mutableListOf<ChartPoint>()
    val reps = mutableListOf<ChartPoint>()
    for (p in stats) {
        val date = try {
            LocalDate.parse(p.date)
        } catch (_: DateTimeParseException) {
            continue
        }
        p.maxWeight?.let { weight += ChartPoint(date, it) }
        p.maxReps?.let { reps += ChartPoint(date, it.toDouble()) }
    }
    return if (weight.isNotEmpty()) ChartSeries(Metric.WEIGHT, weight) else ChartSeries(Metric.REPS, reps)
}

/** 0 up to the first "nice" step multiple (1/2/2.5/5 × 10ⁿ) covering [max], ~4 steps. */
fun yTicks(max: Double): List<Double> {
    val top = if (max <= 0.0) 4.0 else max
    val raw = top / 4
    val magnitude = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }.first { it >= raw - 1e-9 }
    val count = ceil(top / step - 1e-9).toInt()
    return (0..count).map { it * step }
}

fun yLabel(value: Double, metric: Metric): String = "${plainNumber(value)} ${metric.suffix}"

/** Position on the time axis (points spaced by elapsed days, not by index). */
fun xFraction(date: LocalDate, first: LocalDate, last: LocalDate): Float {
    val span = ChronoUnit.DAYS.between(first, last)
    if (span <= 0) return 0.5f
    return ChronoUnit.DAYS.between(first, date).toFloat() / span
}

private const val LONG_SPAN_DAYS = 120L

/** "dd.MM" for short ranges, "MM/yy" beyond ~4 months (Statistics.tsx makeFormatXLabel). */
fun formatXLabel(date: LocalDate, first: LocalDate, last: LocalDate): String =
    if (ChronoUnit.DAYS.between(first, last) > LONG_SPAN_DAYS) {
        String.format(Locale.ROOT, "%02d/%02d", date.monthValue, date.year % 100)
    } else {
        String.format(Locale.ROOT, "%02d.%02d", date.dayOfMonth, date.monthValue)
    }

fun xLabelDates(points: List<ChartPoint>, maxLabels: Int = 4): List<LocalDate> {
    if (points.isEmpty()) return emptyList()
    if (points.size <= maxLabels) return points.map { it.date }.distinct()
    return (0 until maxLabels).map { i -> points[i * (points.size - 1) / (maxLabels - 1)].date }.distinct()
}
