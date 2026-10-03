package com.workoutwarden.ui.session

import com.workoutwarden.celebration.FinishOutcome
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.Week
import com.workoutwarden.domain.trainedAtLocalDay
import java.time.ZoneId
import kotlin.math.roundToInt

// Everything the Session screens decide, ported from Session.tsx / Exercise.tsx /
// Youtube.tsx / Routes.tsx. The composables only render these.

/** "1:30" (RN formatTime). */
fun formatClock(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/** "3 × 5 / SIDE", "MAX 10 / SIDE", "1:30", "45S / SIDE" (Exercise.tsx formatPrescription). */
fun formatPrescription(ex: ExerciseInstance): String {
    val sets = if (ex.prescribedSets > 1) "${ex.prescribedSets} × " else ""
    val side = if (ex.perSide) " / SIDE" else ""
    ex.prescribedSeconds?.let { s ->
        val body = if (s >= 60) formatClock(s) else "${s}s"
        return "$sets$body$side".uppercase()
    }
    ex.prescribedReps?.let { r ->
        val reps = if (ex.asMaximum) "MAX $r" else "$r"
        return "$sets$reps$side".uppercase()
    }
    return ""
}

data class ExerciseGroup(val circuitRounds: Int?, val exercises: List<ExerciseInstance>)

/** Session.tsx groupByCircuit: consecutive rows sharing circuit_index (and rounds) fold
 * into one block; the DB keeps them as a flat ordered list. */
fun groupByCircuit(exercises: List<ExerciseInstance>): List<ExerciseGroup> {
    val out = mutableListOf<ExerciseGroup>()
    for (ex in exercises) {
        val last = out.lastOrNull()
        if (ex.circuitIndex != null && last != null && last.circuitRounds == ex.circuitRounds &&
            last.exercises.first().circuitIndex == ex.circuitIndex
        ) {
            out[out.lastIndex] = last.copy(exercises = last.exercises + ex)
        } else {
            out += ExerciseGroup(if (ex.circuitIndex != null) ex.circuitRounds else null, listOf(ex))
        }
    }
    return out
}

/** PR badge: heavier than anything logged for this exercise in *other* sessions. */
fun isPersonalRecord(weight: Double?, maxWeight: Double?): Boolean = weight != null && (maxWeight == null || weight > maxWeight)

data class SessionProgress(val done: Int, val total: Int, val percent: Int)

fun sessionProgress(finished: Collection<Boolean>): SessionProgress {
    val total = finished.size
    val done = finished.count { it }
    return SessionProgress(done, total, if (total == 0) 0 else (done * 100.0 / total).roundToInt())
}

/** "WEEK 7 · 21.07 – 23.07" from the local days its sessions were trained on. */
fun sessionWeekTitle(week: Week, zone: ZoneId): String {
    val days = week.sessions.mapNotNull { s -> s.trainedAt?.let { trainedAtLocalDay(it, zone) } }.sorted()
    if (days.isEmpty()) return "WEEK ${week.id}"
    return "WEEK ${week.id} · ${dm(days.first())} – ${dm(days.last())}"
}

private fun dm(isoDay: String) = "${isoDay.substring(8, 10)}.${isoDay.substring(5, 7)}"

const val OPEN_EXERCISES = "There are still exercises open"

/** Stand-in for the celebrations (Phase 5 shows Taro/Mochi and the week finale instead). */
fun finishMessage(outcome: FinishOutcome): String = when (outcome) {
    FinishOutcome.UPDATED -> "DAY UPDATED"
    FinishOutcome.DAY -> "DAY FINISHED"
    FinishOutcome.WEEK -> "WEEK FINISHED"
}

private val WATCH = Regex("[?&]v=([^&]+)")
private val SHORTS = Regex("shorts/([^?/]+)")
private val SHORT_LINK = Regex("youtu\\.be/([^?/]+)")

/** Youtube.tsx extractVideoId → a watch URL any video app (NewPipe) or browser opens. */
fun youtubeWatchUrl(video: String?): String? {
    val s = video?.trim().orEmpty()
    if (s.isEmpty()) return null
    val id = WATCH.find(s)?.groupValues?.get(1)
        ?: SHORTS.find(s)?.groupValues?.get(1)
        ?: SHORT_LINK.find(s)?.groupValues?.get(1)
        ?: s
    return "https://www.youtube.com/watch?v=$id"
}

/** Routes.tsx tab label: template name (+ ": weekday"). */
fun dayTabLabel(day: PlanDay): String = if (day.weekdayLabel != null) "${day.sessionTemplateName}: ${day.weekdayLabel}" else day.sessionTemplateName

/** The requested day's page; without one (or for a day the plan lacks) the first day
 * whose session is still open, else the first page. */
fun initialDayPage(days: List<PlanDay>, week: Week, requestedDay: Int): Int {
    if (requestedDay > 0) {
        val i = days.indexOfFirst { it.dayIndex == requestedDay }
        if (i >= 0) return i
    }
    val open = days.indexOfFirst { d -> week.sessions.firstOrNull { it.dayIndex == d.dayIndex }?.finished == false }
    return if (open >= 0) open else 0
}
