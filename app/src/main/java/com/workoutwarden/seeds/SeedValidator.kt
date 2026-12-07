package com.workoutwarden.seeds

// Validates a seed bundle for internal consistency. Throws on the first
// inconsistency so seed drift fails fast at startup, before any rows are written.
// Ported from seedValidator.ts (messages kept, snake_case names included).

fun validateSeed(bundle: SeedBundle) {
    val activitySlugs = HashSet<String>()
    for (act in bundle.activities) {
        check(activitySlugs.add(act.slug)) { "duplicate activity slug '${act.slug}'" }
    }
    val slugs = HashSet<String>()
    for (ex in bundle.exercises) {
        check(slugs.add(ex.slug)) { "duplicate exercise slug '${ex.slug}'" }
    }
    val planSlugs = HashSet<String>()
    for (plan in bundle.plans) {
        check(planSlugs.add(plan.slug)) { "duplicate plan slug '${plan.slug}'" }
        val templateSlugs = plan.sessionTemplates.map { it.slug }.toSet()
        for (day in plan.days) {
            check(day.sessionTemplateSlug in templateSlugs) {
                "plan '${plan.slug}' day_index ${day.dayIndex}: session_template_slug '${day.sessionTemplateSlug}' not defined in plan"
            }
        }
        for (tpl in plan.sessionTemplates) validateTemplate(plan.slug, tpl, slugs)
    }
}

private fun validateTemplate(planSlug: String, tpl: SessionTemplateSeed, catalogue: Set<String>) {
    val where = "plan '$planSlug' template '${tpl.slug}'"
    for (item in tpl.equipment) {
        check(item.isNotBlank() && '\n' !in item) { "$where: equipment entries must be single non-blank lines" }
    }
    tpl.exercises.sortedBy { it.orderIndex }.forEachIndexed { i, ex ->
        check(ex.orderIndex == i + 1) {
            "$where: order_index must be dense 1..N (got ${ex.orderIndex} at position ${i + 1})"
        }
    }
    for (ex in tpl.exercises) {
        check(ex.exerciseSlug in catalogue) { "$where: exercise_slug '${ex.exerciseSlug}' not in catalogue" }
        val hasReps = ex.prescribedReps != null
        val hasSecs = ex.prescribedSeconds != null
        check(hasReps || hasSecs) { "$where order ${ex.orderIndex}: must set prescribed_reps OR prescribed_seconds" }
        check(!(hasReps && hasSecs)) { "$where order ${ex.orderIndex}: cannot set both prescribed_reps and prescribed_seconds" }
        check(ex.circuitIndex == null || ex.circuitRounds != null) {
            "$where order ${ex.orderIndex}: circuit_index requires circuit_rounds"
        }
    }
    val circuits = HashMap<Int, Int?>()
    for (ex in tpl.exercises) {
        val idx = ex.circuitIndex ?: continue
        if (idx in circuits) {
            check(circuits[idx] == ex.circuitRounds) {
                "$where: circuit_index $idx has inconsistent circuit_rounds (${circuits[idx]} vs ${ex.circuitRounds})"
            }
        }
        circuits[idx] = ex.circuitRounds
    }
}
