package com.workoutwarden.seeds

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedValidatorTest {
    private val ex = listOf(ExerciseSeed("squat", "Squat"), ExerciseSeed("plank", "Plank"))
    private fun tpl(vararg rows: ExercisePrescription) = SessionTemplateSeed("t1", "T1", rows.toList())
    private fun plan(t: SessionTemplateSeed, days: List<PlanDaySeed> = listOf(PlanDaySeed(1, "t1", "Mon"))) =
        PlanSeed("p1", "P1", sessionTemplates = listOf(t), days = days)
    private fun bundle(vararg plans: PlanSeed, exercises: List<ExerciseSeed> = ex, activities: List<ActivitySeed> = emptyList()) =
        SeedBundle(exercises, plans.toList(), activities)
    private fun rejects(fragment: String, b: SeedBundle) {
        val e = assertThrows(IllegalStateException::class.java) { validateSeed(b) }
        assertTrue("'${e.message}' should mention '$fragment'", e.message!!.contains(fragment))
    }

    @Test
    fun `accepts a valid bundle`() {
        validateSeed(bundle(plan(tpl(
            ExercisePrescription("squat", orderIndex = 1, prescribedSets = 3, prescribedReps = 5),
            ExercisePrescription("plank", orderIndex = 2, prescribedSets = 1, prescribedSeconds = 30, circuitIndex = 1, circuitRounds = 2),
        ))))
    }

    @Test
    fun `rejects unknown exercise slug`() =
        rejects("not in catalogue", bundle(plan(tpl(ExercisePrescription("nope", 1, 3, prescribedReps = 5)))))

    @Test
    fun `rejects prescription without reps or seconds`() =
        rejects("must set prescribed_reps OR prescribed_seconds", bundle(plan(tpl(ExercisePrescription("squat", 1, 3)))))

    @Test
    fun `rejects prescription with both reps and seconds`() =
        rejects("cannot set both", bundle(plan(tpl(ExercisePrescription("squat", 1, 3, prescribedReps = 5, prescribedSeconds = 30)))))

    @Test
    fun `rejects mismatched circuit rounds within one circuit`() =
        rejects("inconsistent circuit_rounds", bundle(plan(tpl(
            ExercisePrescription("squat", 1, 1, prescribedReps = 5, circuitIndex = 1, circuitRounds = 2),
            ExercisePrescription("plank", 2, 1, prescribedSeconds = 30, circuitIndex = 1, circuitRounds = 3),
        ))))

    @Test
    fun `rejects non-dense order index`() =
        rejects("order_index must be dense", bundle(plan(tpl(
            ExercisePrescription("squat", 1, 3, prescribedReps = 5),
            ExercisePrescription("plank", 3, 1, prescribedSeconds = 30),
        ))))

    @Test
    fun `rejects unknown session template slug in days`() =
        rejects("not defined in plan", bundle(plan(
            tpl(ExercisePrescription("squat", 1, 3, prescribedReps = 5)),
            days = listOf(PlanDaySeed(1, "missing")),
        )))

    @Test
    fun `rejects duplicate exercise slugs`() =
        rejects("duplicate exercise slug", bundle(exercises = ex + ExerciseSeed("squat", "Squat again")))

    @Test
    fun `rejects duplicate plan slugs`() {
        val p = plan(tpl(ExercisePrescription("squat", 1, 3, prescribedReps = 5)))
        rejects("duplicate plan slug", bundle(p, p))
    }

    @Test
    fun `rejects circuit index without rounds`() =
        rejects("circuit_index requires circuit_rounds", bundle(plan(tpl(ExercisePrescription("squat", 1, 3, prescribedReps = 5, circuitIndex = 1)))))

    @Test
    fun `rejects duplicate activity slugs`() =
        rejects("duplicate activity slug", bundle(activities = listOf(ActivitySeed("surf", "Surfing"), ActivitySeed("surf", "Surf"))))
}
