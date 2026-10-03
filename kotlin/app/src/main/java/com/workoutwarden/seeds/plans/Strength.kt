// GENERATED from src/seeds/plans/strength.ts by kotlin/scripts/gen-seeds.ts — do not edit by hand until
// the Phase 6 cutover: change the RN seed, re-run the script (RnSeedsInSyncTest guards parity).
// After the cutover this file is the source of truth. Rationale comments: see the RN file.

package com.workoutwarden.seeds.plans

import com.workoutwarden.seeds.ExercisePrescription
import com.workoutwarden.seeds.PlanDaySeed
import com.workoutwarden.seeds.PlanSeed
import com.workoutwarden.seeds.SessionTemplateSeed

val STRENGTH = PlanSeed(
    slug = "strength",
    name = "Strength",
    description = "5-day classic A/B split — legs / upper / mobility (from v1, A-week only)",
    sessionTemplates = listOf(
        SessionTemplateSeed(
            slug = "strength-reverse-step-up-leg-day",
            name = "Reverse Step Up Leg Day",
            exercises = listOf(
                ExercisePrescription("sled",                    orderIndex = 1, prescribedSets = 1, prescribedSeconds = 300),
                ExercisePrescription("poliquin-step-up",        orderIndex = 2, prescribedSets = 3, prescribedReps = 15),
                ExercisePrescription("split-squad",             orderIndex = 3, prescribedSets = 1, prescribedReps = 8, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("seated-goodmorning",      orderIndex = 4, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
            ),
        ),
        SessionTemplateSeed(
            slug = "strength-chest-pressing-upper-body-day",
            name = "Chest Pressing Upper Body Day",
            exercises = listOf(
                ExercisePrescription("chest-press",             orderIndex = 1, prescribedSets = 1, prescribedReps = 8, circuitIndex = 1, circuitRounds = 3, hint = "per hand"),
                ExercisePrescription("tibialis-raise",          orderIndex = 2, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("pullup",                  orderIndex = 3, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("straight-leg-calf-raise", orderIndex = 4, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
            ),
        ),
        SessionTemplateSeed(
            slug = "strength-mobility-day",
            name = "Mobility Day",
            exercises = listOf(
                ExercisePrescription("pigeon-pushup",           orderIndex = 1, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("butterfly-stretch",       orderIndex = 2, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("jefferson-curl",          orderIndex = 3, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("couch-stretch-lounge",    orderIndex = 4, prescribedSets = 1, prescribedReps = 8, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("pullover",                orderIndex = 5, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
            ),
        ),
        SessionTemplateSeed(
            slug = "strength-split-squat-leg-day",
            name = "Split Squat Leg Day",
            exercises = listOf(
                ExercisePrescription("sled",                    orderIndex = 1, prescribedSets = 1, prescribedSeconds = 300),
                ExercisePrescription("split-squad",             orderIndex = 2, prescribedSets = 3, prescribedReps = 10),
                ExercisePrescription("nordic",                  orderIndex = 3, prescribedSets = 1, prescribedReps = 5, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("hip-flexors",             orderIndex = 4, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("reverse-nordic",          orderIndex = 5, prescribedSets = 1, prescribedReps = 8, circuitIndex = 1, circuitRounds = 3),
            ),
        ),
        SessionTemplateSeed(
            slug = "strength-shoulder-pressing-upper-body-day",
            name = "Shoulder Pressing Upper Body Day",
            exercises = listOf(
                ExercisePrescription("shoulder-press",          orderIndex = 1, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("tibialis-raise",          orderIndex = 2, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("external-rotation",       orderIndex = 3, prescribedSets = 1, prescribedReps = 8, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("bent-leg-calf-raise",     orderIndex = 4, prescribedSets = 1, prescribedReps = 15, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("neck-flexion",            orderIndex = 5, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
            ),
        ),
    ),
    days = listOf(
        PlanDaySeed(dayIndex = 1, sessionTemplateSlug = "strength-reverse-step-up-leg-day", weekdayLabel = "Mon"),
        PlanDaySeed(dayIndex = 2, sessionTemplateSlug = "strength-chest-pressing-upper-body-day", weekdayLabel = "Tue"),
        PlanDaySeed(dayIndex = 3, sessionTemplateSlug = "strength-mobility-day", weekdayLabel = "Wed"),
        PlanDaySeed(dayIndex = 4, sessionTemplateSlug = "strength-split-squat-leg-day", weekdayLabel = "Thu"),
        PlanDaySeed(dayIndex = 5, sessionTemplateSlug = "strength-shoulder-pressing-upper-body-day", weekdayLabel = "Fri"),
    ),
)
