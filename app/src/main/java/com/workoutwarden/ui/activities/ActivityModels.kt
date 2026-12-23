package com.workoutwarden.ui.activities

import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.ActivitySessionDraft
import com.workoutwarden.data.ActivitySessionPatch
import com.workoutwarden.data.Drill
import com.workoutwarden.data.Opt
import com.workoutwarden.domain.Parsed
import com.workoutwarden.domain.formatPace
import com.workoutwarden.domain.joinNotes
import com.workoutwarden.domain.parseDecimal
import com.workoutwarden.domain.parseWholeNumber
import com.workoutwarden.domain.plainNumber
import com.workoutwarden.domain.splitNotes
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale

// Activities tab + ActivitySessionModal decisions (Activities.tsx, ActivitySessionModal.tsx).
// performed_at is a local YYYY-MM-DD: LocalDate.parse only, no time zone anywhere.

private val DAY_NAMES = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

/** "MON 20.07." */
fun activityDayLabel(performedAt: String): String {
    val d = LocalDate.parse(performedAt)
    return String.format(Locale.ROOT, "%s %02d.%02d.", DAY_NAMES[d.dayOfWeek.value - 1], d.dayOfMonth, d.monthValue)
}

/** Day stepper: ±1 day, never past [today] — backdating is the use case, not a date picker. */
fun stepDay(performedAt: String, delta: Long, today: LocalDate): String {
    val next = LocalDate.parse(performedAt).plusDays(delta)
    return (if (next.isAfter(today)) today else next).toString()
}

const val RUN_SLUG = "run"

val DURATION_CHIPS = listOf(30, 60, 90, 120)

data class ActivityForm(
    val activityId: Long,
    val performedAt: String,
    val duration: String = "",
    val distance: String = "",
    val spot: String = "",
    val notes: List<String> = listOf(""),
    val rating: Int? = null,
    val drills: List<DrillForm> = emptyList(),
) {
    companion object {
        fun create(activities: List<Activity>, today: LocalDate) = ActivityForm(activities.firstOrNull()?.id ?: 0L, today.toString())

        fun edit(s: ActivitySession) = ActivityForm(
            activityId = s.activityId,
            performedAt = s.performedAt,
            duration = s.durationMinutes?.toString().orEmpty(),
            distance = s.distanceKm?.let(::plainNumber).orEmpty(),
            spot = s.spot.orEmpty(),
            notes = splitNotes(s.note).ifEmpty { listOf("") },
            rating = s.rating,
            drills = s.drills.map(Drill::toForm),
        )
    }
}

data class FormCheck(val durationInvalid: Boolean, val distanceInvalid: Boolean, val drillsInvalid: Boolean = false) {
    val ok: Boolean get() = !durationInvalid && !distanceInvalid && !drillsInvalid
}

private fun ActivityForm.minutes(): Parsed<Int> = when (val p = parseWholeNumber(duration)) {
    is Parsed.Valid -> if (p.value == 0) Parsed.Invalid else p
    Parsed.Invalid -> Parsed.Invalid
}

/** Kilometres with one decimal (spec), rounded half-up from the typed text, > 0. */
private fun ActivityForm.kilometres(): Parsed<Double> = when (val p = parseDecimal(distance)) {
    is Parsed.Valid -> when {
        p.value == null -> p
        else -> {
            // Checked after rounding: "0,04" would otherwise be stored as 0.0 km.
            val km = BigDecimal(distance.trim().replace(',', '.')).setScale(1, RoundingMode.HALF_UP).toDouble()
            if (km <= 0.0) Parsed.Invalid else Parsed.Valid(km)
        }
    }
    Parsed.Invalid -> Parsed.Invalid
}

/** Typed garbage blocks Save (RN silently saved "abc" minutes as untimed). Distance only
 * counts for a run, drills only for altinha. */
fun ActivityForm.check(runSelected: Boolean, altinhaSelected: Boolean = false) = FormCheck(
    durationInvalid = minutes() is Parsed.Invalid,
    distanceInvalid = runSelected && kilometres() is Parsed.Invalid,
    drillsInvalid = altinhaSelected && drills.any { it.invalid },
)

/** Null while the form can't be saved. Switching a run to another activity drops the distance,
 * switching away from altinha the drills. */
fun ActivityForm.toDraft(runSelected: Boolean, altinhaSelected: Boolean = false): ActivitySessionDraft? {
    if (activityId == 0L || !check(runSelected, altinhaSelected).ok) return null
    return ActivitySessionDraft(
        activityId = activityId,
        performedAt = performedAt,
        durationMinutes = (minutes() as Parsed.Valid).value,
        spot = spot.trim().ifEmpty { null },
        note = joinNotes(notes),
        rating = rating,
        distanceKm = if (runSelected) (kilometres() as Parsed.Valid).value else null,
        drills = if (altinhaSelected) drills.mapNotNull { it.toDrill() } else emptyList(),
    )
}

/** An edit rewrites every column — the sheet always shows all of them. */
fun ActivitySessionDraft.toPatch() = ActivitySessionPatch(
    activityId = Opt.Set(activityId),
    performedAt = Opt.Set(performedAt),
    durationMinutes = Opt.Set(durationMinutes),
    distanceKm = Opt.Set(distanceKm),
    spot = Opt.Set(spot),
    note = Opt.Set(note),
    rating = Opt.Set(rating),
    drills = Opt.Set(drills),
)

/** "45 MIN" (or "—"), distance + pace for runs, spot, "~300 KCAL". */
fun activityRowMeta(s: ActivitySession): List<String> = buildList {
    add(s.durationMinutes?.let { "$it MIN" } ?: "—")
    val km = s.distanceKm
    if (km != null && km > 0) add("${plainNumber(km)} KM")
    formatPace(s.durationMinutes, s.distanceKm)?.let { add(it.uppercase(Locale.ROOT)) }
    s.spot?.let { add(it.uppercase(Locale.ROOT)) }
    s.kcal?.let { add("~$it KCAL") }
}

/** Heights of one stacked weekly bar: proportional to [max], each at least [minHeight] (a
 * short session stays visible), and — minimums and [gap]s included — never taller than
 * [area]: the surplus is taken from the segments above their minimum. */
fun stackedHeights(minutes: List<Int>, max: Int, area: Float, minHeight: Float = 2f, gap: Float = 1f): List<Float> {
    if (minutes.isEmpty()) return emptyList()
    val heights = minutes.map { maxOf(it.toFloat() / max * area, minHeight) }
    val available = area - gap * (minutes.size - 1)
    val excess = heights.sum() - available
    if (excess <= 0f) return heights
    val flexible = heights.sumOf { (it - minHeight).toDouble() }.toFloat()
    if (flexible <= excess) return heights.map { minHeight }
    val factor = (flexible - excess) / flexible
    return heights.map { minHeight + (it - minHeight) * factor }
}
