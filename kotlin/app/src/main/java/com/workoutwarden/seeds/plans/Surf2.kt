// GENERATED from src/seeds/plans/surf-2.ts by kotlin/scripts/gen-seeds.ts — do not edit by hand until
// the Phase 6 cutover: change the RN seed, re-run the script (RnSeedsInSyncTest guards parity).
// After the cutover this file is the source of truth. Rationale comments: see the RN file.

package com.workoutwarden.seeds.plans

import com.workoutwarden.seeds.ExercisePrescription
import com.workoutwarden.seeds.PlanDaySeed
import com.workoutwarden.seeds.PlanSeed
import com.workoutwarden.seeds.SessionTemplateSeed

val SURF2 = PlanSeed(
    slug = "surf-2",
    name = "Surf 2.0",
    description = "Research-driven 5-day surf plan — power, shoulder balance, low-back/hip prevention",
    sessionTemplates = listOf(
        SessionTemplateSeed(
            slug = "surf2-power-mon",
            name = "Power + Posterior",
            exercises = listOf(
                ExercisePrescription("backward-walking",            orderIndex = 1, prescribedSets = 1, prescribedSeconds = 300, hint = "Walk backwards for 5 Mins"),
                ExercisePrescription("squat-jump",                  orderIndex = 2, prescribedSets = 4, prescribedReps = 5, hint = "Firm ground — max height, soft landing, full reset between reps"),
                ExercisePrescription("pogo-hops",                   orderIndex = 3, prescribedSets = 2, prescribedReps = 15, hint = "Stay tall, knees almost straight. Bounce off the balls of the feet with minimal ground contact — ankles do the work, not the knees."),
                ExercisePrescription("atg-split-squat",             orderIndex = 4, prescribedSets = 3, prescribedReps = 6, perSide = true, hint = "Long stance, rear leg straight, front foot flat. Knee travels past the toes. Neutral pelvis — do NOT arch the lower back."),
                ExercisePrescription("glute-bridge-single-leg",     orderIndex = 5, prescribedSets = 3, prescribedReps = 10, perSide = true, hint = "Drive through the planted heel until knee, hip and shoulder line up. Keep the pelvis level — do not let the free hip drop."),
                ExercisePrescription("bird-dog",                    orderIndex = 6, prescribedSets = 1, prescribedReps = 8, perSide = true, circuitIndex = 1, circuitRounds = 2, hint = "Hands and knees. Extend opposite arm and leg to a straight line, slowly. Do not let the lower back sag or the hips rotate."),
                ExercisePrescription("side-plank",                  orderIndex = 7, prescribedSets = 1, prescribedSeconds = 30, perSide = true, circuitIndex = 1, circuitRounds = 2, hint = "Forearm under the shoulder, straight line head to feet, hips lifted. Drop to the bottom knee if the hips sag. Keep breathing."),
                ExercisePrescription("elephant-walk",               orderIndex = 8, prescribedSets = 2, prescribedReps = 20, perSide = true),
                ExercisePrescription("couch-stretch",               orderIndex = 9, prescribedSets = 1, prescribedSeconds = 60, perSide = true, hint = "1 Min Per Side"),
            ),
        ),
        SessionTemplateSeed(
            slug = "surf2-push-tue",
            name = "Push + Shoulder",
            exercises = listOf(
                ExercisePrescription("band-pull-apart",             orderIndex = 1, prescribedSets = 2, prescribedReps = 20),
                ExercisePrescription("atg-pushup",                  orderIndex = 2, prescribedSets = 4, prescribedReps = 8, hint = "Pop-up strength — control the descent"),
                ExercisePrescription("atg-row",                     orderIndex = 3, prescribedSets = 3, prescribedReps = 12),
                ExercisePrescription("band-overhead-press",         orderIndex = 4, prescribedSets = 3, prescribedReps = 10),
                ExercisePrescription("external-rotation",           orderIndex = 5, prescribedSets = 1, prescribedReps = 15, perSide = true, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("pigeon-pushup",               orderIndex = 6, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("cross-body-shoulder-stretch", orderIndex = 7, prescribedSets = 1, prescribedSeconds = 30, perSide = true, circuitIndex = 1, circuitRounds = 3, hint = "Arm straight across the chest, other hand draws it closer. Keep the shoulder DOWN — no shrugging. Gentle, not painful."),
                ExercisePrescription("pallof-press",                orderIndex = 8, prescribedSets = 3, prescribedReps = 10, perSide = true, hint = "Band anchored at chest height, stand side-on. Press the handle straight out and resist the twist — the point is to NOT rotate."),
            ),
        ),
        SessionTemplateSeed(
            slug = "surf2-rotation-wed",
            name = "Rotation + Mobility",
            exercises = listOf(
                ExercisePrescription("band-rotation",               orderIndex = 1, prescribedSets = 3, prescribedReps = 10, perSide = true, hint = "Band anchored at chest height, stand side-on. Rotate through torso AND hips, not just the arms. Control the way back."),
                ExercisePrescription("dead-bug",                    orderIndex = 2, prescribedSets = 3, prescribedReps = 8, perSide = true, hint = "Press the lower back gently into the floor and keep it there. Lower opposite arm and leg only as far as you can without the ribs flaring."),
                ExercisePrescription("jefferson-curl",              orderIndex = 3, prescribedSets = 3, prescribedReps = 8, hint = "Light load — roll down slowly, vertebra by vertebra"),
                ExercisePrescription("resting-squat",               orderIndex = 4, prescribedSets = 1, prescribedSeconds = 60, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("standing-pancake-pulse",      orderIndex = 5, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("elephant-walk",               orderIndex = 6, prescribedSets = 1, prescribedReps = 20, perSide = true, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("big-toe-stretch",             orderIndex = 7, prescribedSets = 1, prescribedSeconds = 30, circuitIndex = 1, circuitRounds = 2),
            ),
        ),
        SessionTemplateSeed(
            slug = "surf2-strength-thu",
            name = "Strength + Calves",
            exercises = listOf(
                ExercisePrescription("backward-walking",            orderIndex = 1, prescribedSets = 1, prescribedSeconds = 300, hint = "Walk backwards for 5 Mins"),
                ExercisePrescription("reverse-step-up",             orderIndex = 2, prescribedSets = 3, prescribedReps = 6, perSide = true),
                ExercisePrescription("single-leg-rdl",              orderIndex = 3, prescribedSets = 3, prescribedReps = 8, perSide = true, hint = "Hips straight back, back flat, hips level — no rounding or twisting"),
                ExercisePrescription("reverse-nordic",              orderIndex = 4, prescribedSets = 2, prescribedReps = 6, hint = "Lean back slowly — ribs down, do NOT arch the lower back"),
                ExercisePrescription("straight-leg-calf-raise",     orderIndex = 5, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("bent-leg-calf-raise",         orderIndex = 6, prescribedSets = 1, prescribedReps = 15, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("tibialis-raise",              orderIndex = 7, prescribedSets = 1, prescribedReps = 25, asMaximum = true),
                ExercisePrescription("mcgill-curlup",               orderIndex = 8, prescribedSets = 1, prescribedReps = 8, circuitIndex = 2, circuitRounds = 2, hint = "One knee bent, hands under the lower back to keep its natural curve. Lift only head and shoulders a few cm — do NOT round or flatten the spine."),
                ExercisePrescription("ql-extension",                orderIndex = 9, prescribedSets = 1, prescribedReps = 12, perSide = true, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("hip-flexors",                 orderIndex = 10, prescribedSets = 1, prescribedSeconds = 60, perSide = true, hint = "1 Min Per Side"),
            ),
        ),
        SessionTemplateSeed(
            slug = "surf2-pull-fri",
            name = "Pull + Posterior",
            exercises = listOf(
                ExercisePrescription("band-pull-apart",             orderIndex = 1, prescribedSets = 2, prescribedReps = 20),
                ExercisePrescription("atg-row",                     orderIndex = 2, prescribedSets = 4, prescribedReps = 12),
                ExercisePrescription("external-rotation",           orderIndex = 3, prescribedSets = 3, prescribedReps = 15, perSide = true),
                ExercisePrescription("superman",                    orderIndex = 4, prescribedSets = 3, prescribedReps = 15),
                ExercisePrescription("glute-bridge-single-leg",     orderIndex = 5, prescribedSets = 3, prescribedReps = 12, perSide = true, hint = "Drive through the planted heel until knee, hip and shoulder line up. Keep the pelvis level — do not let the free hip drop."),
                ExercisePrescription("side-plank",                  orderIndex = 6, prescribedSets = 1, prescribedSeconds = 30, perSide = true, circuitIndex = 1, circuitRounds = 2, hint = "Forearm under the shoulder, straight line head to feet, hips lifted. Drop to the bottom knee if the hips sag. Keep breathing."),
                ExercisePrescription("wall-pullover",               orderIndex = 7, prescribedSets = 1, prescribedReps = 15, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("elephant-walk",               orderIndex = 8, prescribedSets = 1, prescribedReps = 20, perSide = true, circuitIndex = 1, circuitRounds = 2),
            ),
        ),
    ),
    days = listOf(
        PlanDaySeed(dayIndex = 1, sessionTemplateSlug = "surf2-power-mon", weekdayLabel = "Mon"),
        PlanDaySeed(dayIndex = 2, sessionTemplateSlug = "surf2-push-tue", weekdayLabel = "Tue"),
        PlanDaySeed(dayIndex = 3, sessionTemplateSlug = "surf2-rotation-wed", weekdayLabel = "Wed"),
        PlanDaySeed(dayIndex = 4, sessionTemplateSlug = "surf2-strength-thu", weekdayLabel = "Thu"),
        PlanDaySeed(dayIndex = 5, sessionTemplateSlug = "surf2-pull-fri", weekdayLabel = "Fri"),
    ),
)
