package com.workoutwarden.data

/** Partial-update field, mirroring the RN patches' undefined-vs-null: [Unset] leaves
 * the column alone, [Set] writes the value (null = NULL). */
sealed interface Opt<out T> {
    data object Unset : Opt<Nothing>

    data class Set<T>(val value: T) : Opt<T>
}

data class Plan(val id: Long, val slug: String, val name: String, val description: String?)

data class PlanDay(
    val id: Long,
    val planId: Long,
    val sessionTemplateId: Long,
    val dayIndex: Int,
    val weekdayLabel: String?,
    val sessionTemplateName: String,
)

data class SetLog(
    val id: Long,
    val sessionExerciseId: Long,
    val setIndex: Int,
    val weight: Double?,
    val reps: Int?,
    val seconds: Int?,
)

data class ExerciseInstance(
    val id: Long,
    val sessionId: Long,
    val exerciseId: Long,
    val exerciseSlug: String,
    val exerciseName: String,
    val exerciseDescription: String?,
    val video: String?,
    val orderIndex: Int,
    val circuitIndex: Int?,
    val circuitRounds: Int?,
    val prescribedReps: Int?,
    val prescribedSeconds: Int?,
    val prescribedSets: Int,
    val perSide: Boolean,
    val asMaximum: Boolean,
    val hint: String?,
    val finished: Boolean,
    val sets: List<SetLog>,
)

data class Session(
    val id: Long,
    val weekId: Long,
    val dayIndex: Int,
    val weekdayLabel: String?,
    val sessionName: String,
    val trainedAt: String?,
    val finished: Boolean,
    val notes: String?,
    val kcal: Int?,
    val exercises: List<ExerciseInstance>,
    /** From the session's template (via the week's plan and the day index), not a copy:
     * empty when the template names none or the plan no longer has that day. */
    val equipment: List<String> = emptyList(),
)

data class Week(
    val id: Long,
    val planId: Long,
    val planName: String,
    val createdAt: String?,
    val finished: Boolean,
    val sessions: List<Session>,
)

data class Activity(val id: Long, val slug: String, val name: String)

/** [key] is what the database stores. */
enum class DrillSide(val key: String) { BOTH("both"), LEFT("left"), RIGHT("right") }

enum class DrillUnit(val key: String) { SONGS("songs"), MINUTES("minutes"), REPS("reps") }

/** One line of an entry's practice log; [amount] null = done, not counted. */
data class Drill(val name: String, val side: DrillSide, val unit: DrillUnit, val amount: Int?)

data class ActivitySession(
    val id: Long,
    val activityId: Long,
    val activitySlug: String,
    val activityName: String,
    /** Local YYYY-MM-DD — never parse it through a UTC timestamp. */
    val performedAt: String,
    val durationMinutes: Int?,
    val distanceKm: Double?,
    val spot: String?,
    val note: String?,
    /** 1..5, UI-enforced. */
    val rating: Int?,
    /** Snapshot computed at save time; null = unknown, never 0. */
    val kcal: Int?,
    val createdAt: String?,
    val drills: List<Drill> = emptyList(),
)

data class ActivitySessionDraft(
    val activityId: Long,
    val performedAt: String,
    val durationMinutes: Int?,
    val spot: String?,
    val note: String?,
    val rating: Int? = null,
    val distanceKm: Double? = null,
    val drills: List<Drill> = emptyList(),
)

data class ActivitySessionPatch(
    val activityId: Opt<Long> = Opt.Unset,
    val performedAt: Opt<String> = Opt.Unset,
    val durationMinutes: Opt<Int?> = Opt.Unset,
    val distanceKm: Opt<Double?> = Opt.Unset,
    val spot: Opt<String?> = Opt.Unset,
    val note: Opt<String?> = Opt.Unset,
    val rating: Opt<Int?> = Opt.Unset,
    /** Replaces the whole list. */
    val drills: Opt<List<Drill>> = Opt.Unset,
)

data class SetPatch(
    val weight: Opt<Double?> = Opt.Unset,
    val reps: Opt<Int?> = Opt.Unset,
    val seconds: Opt<Int?> = Opt.Unset,
)

data class WeekRecap(
    val planName: String,
    /** 1-based ordinal of the week within its plan (ordered by id). */
    val weekNumber: Int,
    val sessionsDone: Int,
    val sessionsTotal: Int,
    /** Activities logged in the ISO week the caller passes (week rows are not calendar-anchored). */
    val activityCount: Int,
    /** Known kcal; null when every snapshot is NULL — NULL means unknown, never 0. */
    val kcal: Int?,
)

data class HomeSummary(val activePlan: Plan, val currentWeek: Week?, val nextSession: Session?)

data class HeatmapDatum(val count: Int, val planId: Long)

data class ActivityDayEntry(val activityId: Long, val count: Int)

data class PrevSetValue(val reps: Int?, val weight: Double?)

data class ExerciseHistory(val prevSetsByIndex: Map<Int, PrevSetValue>, val maxWeight: Double?)

/** [weekFinished] is true only when this call moved the week to finished. */
data class FinishResult(val weekFinished: Boolean)

/** A finished session as the statistics read it; [trainedAt] is the raw UTC string. */
data class StatsSessionRow(val id: Long, val planId: Long, val trainedAt: String, val kcal: Int?)

data class StatsSetRow(
    val sessionId: Long,
    val exerciseSlug: String,
    val exerciseName: String,
    val perSide: Boolean,
    val weight: Double?,
    val reps: Int?,
)

/** Everything the Statistics tab derives its numbers from, read in one go. */
data class StatsSnapshot(
    val sessions: List<StatsSessionRow>,
    val sets: List<StatsSetRow>,
    val activitySessions: List<ActivitySession>,
    val plans: List<Plan>,
    val sessionMinutes: Int,
)
