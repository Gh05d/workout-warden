package com.workoutwarden.celebration

import com.workoutwarden.AppContainer
import com.workoutwarden.data.WeekRecap
import com.workoutwarden.data.fetchWeekRecap
import kotlinx.coroutines.CancellationException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** RN `startOfWeek(new Date())` … +6: the ISO week (Mon–Sun) whose activities the finale counts. */
fun isoWeekRange(today: LocalDate): Pair<String, String> {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return monday.toString() to monday.plusDays(6).toString()
}

/** The finale still plays — just without the stats bar — when the recap can't be read. */
suspend fun loadWeekRecap(container: AppContainer, weekId: Long, today: LocalDate): WeekRecap? = try {
    val (from, to) = isoWeekRange(today)
    container.withDb { fetchWeekRecap(it, weekId, from, to) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
