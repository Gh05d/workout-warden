package com.workoutwarden.ui.home

import androidx.compose.ui.graphics.Color
import com.workoutwarden.data.Activity
import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.HomeSummary
import com.workoutwarden.data.Plan
import com.workoutwarden.data.Session
import com.workoutwarden.data.Week
import com.workoutwarden.domain.DaySources
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.activityColor
import com.workoutwarden.domain.currentWeekCells
import com.workoutwarden.domain.currentWeekStreak
import com.workoutwarden.domain.dayPaintBands
import com.workoutwarden.domain.dayTotalCount
import com.workoutwarden.domain.daysInLast
import com.workoutwarden.domain.planColor
import com.workoutwarden.domain.startOfWeek
import com.workoutwarden.domain.trainedAtLocalDay
import com.workoutwarden.ui.theme.WardenColors
import java.time.LocalDate
import java.time.ZoneId

// Everything the Home screen decides, as pure functions (ported from the RN Home
// components). The composables only render these models.

/** "dd.MM" of a UTC SQLite timestamp in the device zone, null when missing/unparseable.
 * (RN sliced the UTC string — at UTC+7 an evening session showed the previous day.) */
fun shortLocalDate(utc: String?, zone: ZoneId): String? {
    val day = utc?.let { trainedAtLocalDay(it, zone) } ?: return null
    return "${day.substring(8, 10)}.${day.substring(5, 7)}"
}

private fun sessionLabel(s: Session) = if (s.weekdayLabel != null) "${s.sessionName}: ${s.weekdayLabel}" else s.sessionName

/** NextSessionCard.tsx: what the NEXT UP card shows. */
sealed interface NextUp {
    data class NewWeek(val title: String, val meta: String) : NextUp

    data class Start(val title: String, val meta: String, val weekId: Long, val dayIndex: Int) : NextUp

    data object Missing : NextUp
}

fun nextUp(summary: HomeSummary): NextUp {
    val week = summary.currentWeek
    if (week == null || week.finished) {
        return if (week == null) {
            NextUp.NewWeek("Ready to start?", "Tap to start Week 1")
        } else {
            NextUp.NewWeek("Week ${week.id} done!", "Tap to start Week ${week.id + 1}")
        }
    }
    val next = summary.nextSession ?: return NextUp.Missing
    return NextUp.Start(sessionLabel(next), "Week ${week.id} • day ${next.dayIndex}/${week.sessions.size}", week.id, next.dayIndex)
}

/** ProgressCard.tsx. "Last" date only once the whole week is done, else "?". */
data class WeekProgress(val done: Int, val total: Int, val fraction: Float, val dateRange: String)

fun weekProgress(week: Week, zone: ZoneId): WeekProgress {
    val total = week.sessions.size
    val done = week.sessions.count { it.finished }
    val days = week.sessions.mapNotNull { s -> s.trainedAt?.let { trainedAtLocalDay(it, zone) } }.sorted()
    val first = days.firstOrNull()
    val range = if (first == null) "" else "${dm(first)} – ${if (done == total) dm(days.last()) else "?"}"
    return WeekProgress(done, total, if (total == 0) 0f else done.toFloat() / total, range)
}

private fun dm(isoDay: String) = "${isoDay.substring(8, 10)}.${isoDay.substring(5, 7)}"

// ----- week strip -----

/** One box of the THIS WEEK strip. [fill]/[rail] carry the band colours: empty for
 * scheduled cells (pure checklist), one entry = plain colour, two+ = diagonal bands. */
data class StripCell(
    val label: String,
    val isToday: Boolean,
    val background: Color,
    val border: Color,
    val fill: List<Color>,
    val rail: List<Color>,
    val labelColor: Color,
    val mark: String,
    val markColor: Color,
)

data class StripModel(val cells: List<StripCell>, val counter: String?, val progress: Float?, val accent: Color)

/** CurrentWeekStrip.tsx semantics (see CLAUDE.md "Behavior that comes from bug lessons" → week strip): scheduled
 * days are a checklist (✓ = that weekday's session finished, plan colour; • = open);
 * unscheduled days paint whatever was logged (plan and/or activities, bands for
 * several sources). Progress counts scheduled days only. */
fun stripModel(
    today: LocalDate,
    heat: Map<String, HeatmapDatum>,
    activityHeat: Map<String, List<ActivityDayEntry>>,
    scheduled: Set<Int>,
    completed: Set<Int>,
    activePlanId: Long?,
    slugOf: (Long) -> String?,
    sessionsDone: Int?,
    sessionsTotal: Int?,
): StripModel {
    val accent = activePlanId?.let { planColor(it).fg } ?: WardenColors.faint
    val cells = currentWeekCells(heat, today, scheduled).mapIndexed { i, cell ->
        val bands = if (cell.scheduled) emptyList() else dayPaintBands(DaySources(heat[cell.key], activityHeat[cell.key].orEmpty()), slugOf)
        val done = if (cell.scheduled) i in completed else bands.isNotEmpty()
        val c = if (cell.scheduled) planColor(activePlanId ?: -1).takeIf { done && activePlanId != null } else bands.firstOrNull()
        StripCell(
            label = cell.label,
            isToday = cell.isToday,
            background = c?.bg ?: WardenColors.paper,
            border = c?.fg ?: WardenColors.rule,
            fill = bands.map { it.bg },
            rail = bands.map { it.fg },
            labelColor = c?.fg ?: if (cell.scheduled) WardenColors.muted else WardenColors.ghost,
            mark = if (done) "✓" else if (cell.scheduled) "•" else " ",
            markColor = c?.fg ?: if (cell.scheduled) accent else Color.Transparent,
        )
    }
    val scheduledCount = scheduled.count { it in 0..6 }
    val progress = if (scheduledCount == 0) null else scheduled.count { it in completed }.toFloat() / scheduledCount
    val counter = if (sessionsTotal != null && sessionsTotal > 0) "$sessionsDone/$sessionsTotal" else null
    return StripModel(cells, counter, progress, accent)
}

// ----- heatmap -----

const val HEATMAP_WEEKS = 16

/** Empty-day tint (HeatmapCard.tsx CELL_EMPTY — local to the heatmap, like in RN). */
val HEAT_EMPTY = Color(0xFFEDEAE4)

data class HeatCell(val key: String, val isToday: Boolean, val isFuture: Boolean, val colors: List<Color>)

data class LegendEntry(val name: String, val color: Color)

data class HeatmapModel(
    val rows: List<List<HeatCell>>,
    val isEmpty: Boolean,
    val streak: Int,
    val last30: Int,
    val legend: List<LegendEntry>,
)

/** First day of the 16-week window: 15 full weeks before this Monday. */
fun heatmapFrom(today: LocalDate): LocalDate = startOfWeek(today).minusWeeks(HEATMAP_WEEKS - 1L)

/** rows[weekday][week], oldest week first. A day's colours: one per source (plan
 * first, activities by id), bg for a single entry, fg from two entries up; empty
 * list = no training (render HEAT_EMPTY). Streak/last-30 run over plan ∪ activity days. */
fun heatmapModel(
    today: LocalDate,
    heat: Map<String, HeatmapDatum>,
    activityHeat: Map<String, List<ActivityDayEntry>>,
    plans: List<Plan>,
    activities: List<Activity>,
): HeatmapModel {
    val slugOf = activities.associate { it.id to it.slug }::get
    val from = heatmapFrom(today)
    val rows = (0 until 7).map { d ->
        (0 until HEATMAP_WEEKS).map { w ->
            val date = from.plusWeeks(w.toLong()).plusDays(d.toLong())
            val key = date.toString()
            val sources = DaySources(heat[key], activityHeat[key].orEmpty())
            val bands = dayPaintBands(sources, slugOf)
            val strong = dayTotalCount(sources) >= 2
            HeatCell(key, date == today, date.isAfter(today), bands.map { if (strong) it.fg else it.bg })
        }
    }
    val isEmpty = heat.isEmpty() && activityHeat.isEmpty()
    val trained = heat.keys + activityHeat.keys
    val planIds = heat.values.map { it.planId }.toSet()
    val activityIds = activityHeat.values.flatten().map { it.activityId }.toSet()
    val legend = plans.filter { it.id in planIds }.map { LegendEntry(it.name.uppercase(), planColor(it.id).fg) } +
        activities.filter { it.id in activityIds }.map { LegendEntry(it.name.uppercase(), activityColor(it.slug).fg) }
    return HeatmapModel(
        rows = rows,
        isEmpty = isEmpty,
        streak = if (isEmpty) 0 else currentWeekStreak(trained, today),
        last30 = if (isEmpty) 0 else daysInLast(30, trained, today),
        legend = legend,
    )
}

// ----- profile form -----

/** ProfileModal.tsx state + validation (weight 20–300 kg with comma decimals, height
 * 100–250 cm, birth year 1920–this year, sex chosen, minutes > 0). */
data class ProfileForm(
    val weight: String,
    val height: String,
    val birthYear: String,
    val sex: Sex?,
    val sessionMinutes: String,
) {
    fun toProfile(currentYear: Int): UserProfile? {
        val w = weight.replace(',', '.').toDoubleOrNull()?.takeIf { it in 20.0..300.0 } ?: return null
        val h = height.trim().toIntOrNull()?.takeIf { it in 100..250 } ?: return null
        val y = birthYear.trim().toIntOrNull()?.takeIf { it in 1920..currentYear } ?: return null
        val s = sex ?: return null
        val m = sessionMinutes.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
        return UserProfile(w, h.toDouble(), y, s, m)
    }

    companion object {
        fun from(p: UserProfile?): ProfileForm = ProfileForm(
            weight = p?.weightKg?.let(::plain).orEmpty(),
            height = p?.heightCm?.let(::plain).orEmpty(),
            birthYear = p?.birthYear?.toString().orEmpty(),
            sex = p?.sex,
            sessionMinutes = (p?.sessionMinutes ?: 60).toString(),
        )

        private fun plain(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
    }
}

// ----- vibe card -----

private val PUPPY_MESSAGE = Regex("\"message\"\\s*:\\s*\"([^\"]+)\"")
private val PUPPY_SUCCESS = Regex("\"status\"\\s*:\\s*\"success\"")

/** dog.ceo answers {"message": "<url>", "status": "success"}; anything else → null. */
fun parsePuppyUrl(json: String): String? {
    if (!PUPPY_SUCCESS.containsMatchIn(json)) return null
    return PUPPY_MESSAGE.find(json)?.groupValues?.get(1)?.replace("\\/", "/")
}

/** BitmapFactory inSampleSize: the largest power of two that keeps the decoded image at
 * least [targetWidth] wide (dog.ceo serves up to multi-megapixel JPEGs for a 220dp card). */
fun puppySampleSize(width: Int, targetWidth: Int): Int {
    var size = 1
    while (width / (size * 2) >= targetWidth) size *= 2
    return size
}
