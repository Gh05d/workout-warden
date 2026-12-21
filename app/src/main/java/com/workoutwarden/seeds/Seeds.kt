package com.workoutwarden.seeds

import com.workoutwarden.seeds.plans.FOUNDATION
import com.workoutwarden.seeds.plans.STRENGTH
import com.workoutwarden.seeds.plans.SURF
import com.workoutwarden.seeds.plans.SURF2

val PLANS: List<PlanSeed> = listOf(SURF, SURF2, STRENGTH, FOUNDATION)

// Bump this whenever a plan's *prescriptions* change — exercise selection, sets,
// reps, order, circuits or hints — or a plan's `days` (day→template mapping,
// weekday_label). session_templates are otherwise write-once: an already-seeded
// device keeps the old prescriptions forever. On a bump, seedDB rewrites
// session_template_exercises and plan_days for every plan; user data is NOT touched
// (weeks/sessions/sets hang off session_exercises, a copy taken at week creation).
// Not needed for exercise name/video/description — those upsert on every start.
//
// 1 = initial v2 schema · 2 = Surf 2.0 corrections (mobility spread, single-leg RDL
//     instead of Nordic, execution hints) · 3 = Strength gains Mon–Fri weekday labels
// 4 = Foundation Thursday: Nordic instead of Romanian deadlift
const val SEED_REVISION = 4

data class SeedBundle(
    val exercises: List<ExerciseSeed>,
    val plans: List<PlanSeed>,
    val activities: List<ActivitySeed>,
) {
    companion object {
        val DEFAULT = SeedBundle(EXERCISES, PLANS, ACTIVITIES)
    }
}
