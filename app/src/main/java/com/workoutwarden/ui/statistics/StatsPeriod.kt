package com.workoutwarden.ui.statistics

import com.workoutwarden.domain.isoWeekNumber
import com.workoutwarden.domain.startOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

enum class StatsRange(val label: String, internal val weeks: Long?) { W4("4W", 4), W12("12W", 12), YEAR("YEAR", null), ALL("ALL", null) }

/** Inclusive on both ends. */
data class Period(val start: LocalDate, val end: LocalDate) {
    operator fun contains(d: LocalDate): Boolean = !d.isBefore(start) && !d.isAfter(end)
}

/** One bar of the chart; [end] inclusive. Always a whole week/month, even when the
 * period stops earlier (today). */
data class Bucket(val start: LocalDate, val end: LocalDate, val label: String)

/** Week ranges start on the Monday N−1 weeks back, YEAR on the 1st eleven months back,
 * ALL on the 1st of the month of the [earliest] entry. All end today. */
fun currentPeriod(range: StatsRange, today: LocalDate, earliest: LocalDate?): Period = when (range) {
    StatsRange.W4, StatsRange.W12 -> Period(startOfWeek(today).minusWeeks(range.weeks!! - 1), today)
    StatsRange.YEAR -> Period(today.withDayOfMonth(1).minusMonths(11), today)
    StatsRange.ALL -> Period((earliest?.takeIf { it.isBefore(today) } ?: today).withDayOfMonth(1), today)
}

/** The same span shifted back by its own length — BOTH ends, so a Monday is compared
 * with a Monday and not with a whole earlier week. None for ALL. */
fun previousPeriod(range: StatsRange, today: LocalDate): Period? = when (range) {
    StatsRange.W4, StatsRange.W12 -> currentPeriod(range, today, null).let { Period(it.start.minusWeeks(range.weeks!!), it.end.minusWeeks(range.weeks)) }
    StatsRange.YEAR -> currentPeriod(range, today, null).let { Period(it.start.minusMonths(12), it.end.minusMonths(12)) }
    StatsRange.ALL -> null
}

fun buckets(range: StatsRange, period: Period): List<Bucket> = buildList {
    if (range.weeks != null) {
        var monday = startOfWeek(period.start)
        while (!monday.isAfter(period.end)) {
            add(Bucket(monday, monday.plusDays(6), "W${isoWeekNumber(monday)}"))
            monday = monday.plusWeeks(1)
        }
    } else {
        var first = period.start.withDayOfMonth(1)
        while (!first.isAfter(period.end)) {
            // ALL can span years: "JAN" three times over tells nobody which January.
            val label = if (range == StatsRange.ALL) {
                String.format(Locale.ROOT, "%02d/%02d", first.monthValue, first.year % 100)
            } else {
                first.month.getDisplayName(TextStyle.SHORT, Locale.ROOT).uppercase(Locale.ROOT)
            }
            add(Bucket(first, first.plusMonths(1).minusDays(1), label))
            first = first.plusMonths(1)
        }
    }
}
