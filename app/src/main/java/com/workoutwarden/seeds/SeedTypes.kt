package com.workoutwarden.seeds

data class ExerciseSeed(
    val slug: String,
    val name: String,
    val video: String? = null,
    val description: String? = null,
)

/** One prescription row. Exactly one of [prescribedReps] / [prescribedSeconds]. */
data class ExercisePrescription(
    val exerciseSlug: String,
    val orderIndex: Int,
    val prescribedSets: Int,
    val prescribedReps: Int? = null,
    val prescribedSeconds: Int? = null,
    val perSide: Boolean = false,
    val asMaximum: Boolean = false,
    val circuitIndex: Int? = null,
    val circuitRounds: Int? = null,
    val hint: String? = null,
)

data class SessionTemplateSeed(
    val slug: String,
    val name: String,
    val exercises: List<ExercisePrescription>,
    /** What to put out before the session, in the order of use. Shown on top of the day
     * page. Not part of the prescription: written on every start, no SEED_REVISION bump. */
    val equipment: List<String> = emptyList(),
)

data class PlanDaySeed(
    val dayIndex: Int,
    val sessionTemplateSlug: String,
    val weekdayLabel: String? = null,
)

data class PlanSeed(
    val slug: String,
    val name: String,
    val description: String? = null,
    val sessionTemplates: List<SessionTemplateSeed>,
    val days: List<PlanDaySeed>,
)

data class ActivitySeed(val slug: String, val name: String)
