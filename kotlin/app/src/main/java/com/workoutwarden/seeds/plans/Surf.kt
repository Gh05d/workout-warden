// GENERATED from src/seeds/plans/surf.ts by kotlin/scripts/gen-seeds.ts — do not edit by hand until
// the Phase 6 cutover: change the RN seed, re-run the script (RnSeedsInSyncTest guards parity).
// After the cutover this file is the source of truth. Rationale comments: see the RN file.

package com.workoutwarden.seeds.plans

import com.workoutwarden.seeds.ExercisePrescription
import com.workoutwarden.seeds.PlanDaySeed
import com.workoutwarden.seeds.PlanSeed
import com.workoutwarden.seeds.SessionTemplateSeed

val SURF = PlanSeed(
    slug = "surf",
    name = "Surf",
    description = "5-day strength + mobility companion for surfing",
    sessionTemplates = listOf(
        SessionTemplateSeed(
            slug = "surf-lower-mon-fri",
            name = "Lower Body",
            exercises = listOf(
                ExercisePrescription("backward-walking",        orderIndex = 1, prescribedSets = 1, prescribedSeconds = 600, hint = "Walk backwards for 10 Mins"),
                ExercisePrescription("tibialis-raise",          orderIndex = 2, prescribedSets = 1, prescribedReps = 25, asMaximum = true, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("straight-leg-calf-raise", orderIndex = 3, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("bent-leg-calf-raise",     orderIndex = 4, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("reverse-step-up",         orderIndex = 5, prescribedSets = 1, prescribedReps = 5, perSide = true, circuitIndex = 2, circuitRounds = 5),
                ExercisePrescription("atg-split-squat",         orderIndex = 6, prescribedSets = 1, prescribedReps = 5, perSide = true, circuitIndex = 2, circuitRounds = 5),
                ExercisePrescription("vmo-squat",               orderIndex = 7, prescribedSets = 2, prescribedReps = 20, asMaximum = true),
                ExercisePrescription("big-toe-stretch",         orderIndex = 8, prescribedSets = 1, prescribedSeconds = 30, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("l-sit-progression",       orderIndex = 9, prescribedSets = 1, prescribedSeconds = 20, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("couch-stretch",           orderIndex = 10, prescribedSets = 1, prescribedSeconds = 60, perSide = true, circuitIndex = 3, circuitRounds = 2, hint = "1 Min Per Side"),
                ExercisePrescription("elephant-walk",           orderIndex = 11, prescribedSets = 1, prescribedReps = 20, perSide = true, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("pigeon-pushup",           orderIndex = 12, prescribedSets = 1, prescribedReps = 20, perSide = true, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("resting-squat",           orderIndex = 13, prescribedSets = 1, prescribedSeconds = 30, circuitIndex = 3, circuitRounds = 2),
            ),
        ),
        SessionTemplateSeed(
            slug = "surf-lower-wed",
            name = "Lower Body (Nordic)",
            exercises = listOf(
                ExercisePrescription("backward-walking",        orderIndex = 1, prescribedSets = 1, prescribedSeconds = 600, hint = "Walk backwards for 10 Mins"),
                ExercisePrescription("tibialis-raise",          orderIndex = 2, prescribedSets = 1, prescribedReps = 25, asMaximum = true, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("straight-leg-calf-raise", orderIndex = 3, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("bent-leg-calf-raise",     orderIndex = 4, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("reverse-step-up",         orderIndex = 5, prescribedSets = 1, prescribedReps = 5, perSide = true, circuitIndex = 2, circuitRounds = 5),
                ExercisePrescription("atg-split-squat",         orderIndex = 6, prescribedSets = 1, prescribedReps = 5, perSide = true, circuitIndex = 2, circuitRounds = 5),
                ExercisePrescription("nordic",                  orderIndex = 7, prescribedSets = 2, prescribedReps = 5),
                ExercisePrescription("big-toe-stretch",         orderIndex = 8, prescribedSets = 1, prescribedSeconds = 30, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("l-sit-progression",       orderIndex = 9, prescribedSets = 1, prescribedSeconds = 20, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("couch-stretch",           orderIndex = 10, prescribedSets = 1, prescribedSeconds = 60, perSide = true, circuitIndex = 3, circuitRounds = 2, hint = "1 Min Per Side"),
                ExercisePrescription("elephant-walk",           orderIndex = 11, prescribedSets = 1, prescribedReps = 20, perSide = true, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("pigeon-pushup",           orderIndex = 12, prescribedSets = 1, prescribedReps = 20, perSide = true, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("resting-squat",           orderIndex = 13, prescribedSets = 1, prescribedSeconds = 30, circuitIndex = 3, circuitRounds = 2),
            ),
        ),
        SessionTemplateSeed(
            slug = "surf-upper-tue",
            name = "Upper Body + Stretching",
            exercises = listOf(
                ExercisePrescription("backward-walking",        orderIndex = 1, prescribedSets = 1, prescribedSeconds = 600, hint = "Walk backwards for 10 Mins"),
                ExercisePrescription("band-pull-apart",         orderIndex = 2, prescribedSets = 1, prescribedReps = 20),
                ExercisePrescription("atg-pushup",              orderIndex = 3, prescribedSets = 1, prescribedReps = 20, asMaximum = true, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("atg-row",                 orderIndex = 4, prescribedSets = 1, prescribedReps = 20, asMaximum = true, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("band-overhead-press",     orderIndex = 5, prescribedSets = 1, prescribedReps = 10, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("superman",                orderIndex = 6, prescribedSets = 1, prescribedReps = 20, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("seated-goodmorning",      orderIndex = 7, prescribedSets = 1, prescribedReps = 20, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("ql-extension",            orderIndex = 8, prescribedSets = 1, prescribedReps = 15, perSide = true, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("wall-pullover",           orderIndex = 9, prescribedSets = 1, prescribedReps = 15, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("calf-stretch-slantboard", orderIndex = 10, prescribedSets = 1, prescribedSeconds = 60, perSide = true, circuitIndex = 3, circuitRounds = 2, hint = "1 Min Per Side on Slantboard"),
                ExercisePrescription("standing-pancake-pulse",  orderIndex = 11, prescribedSets = 1, prescribedReps = 20, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("couch-stretch",           orderIndex = 12, prescribedSets = 1, prescribedSeconds = 60, perSide = true, circuitIndex = 3, circuitRounds = 2, hint = "1 Min Per Side"),
            ),
        ),
        SessionTemplateSeed(
            slug = "surf-upper-thu",
            name = "Upper Body + Stretching",
            exercises = listOf(
                ExercisePrescription("backward-walking",        orderIndex = 1, prescribedSets = 1, prescribedSeconds = 600, hint = "Walk backwards for 10 Mins"),
                ExercisePrescription("band-pull-apart",         orderIndex = 2, prescribedSets = 1, prescribedReps = 20),
                ExercisePrescription("atg-row",                 orderIndex = 3, prescribedSets = 1, prescribedReps = 20, asMaximum = true, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("atg-pushup",              orderIndex = 4, prescribedSets = 1, prescribedReps = 20, asMaximum = true, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("band-overhead-press",     orderIndex = 5, prescribedSets = 1, prescribedReps = 10, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("superman",                orderIndex = 6, prescribedSets = 1, prescribedReps = 20, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("seated-goodmorning",      orderIndex = 7, prescribedSets = 1, prescribedReps = 20, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("ql-extension",            orderIndex = 8, prescribedSets = 1, prescribedReps = 15, perSide = true, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("wall-pullover",           orderIndex = 9, prescribedSets = 1, prescribedReps = 15, circuitIndex = 2, circuitRounds = 2),
                ExercisePrescription("calf-stretch-slantboard", orderIndex = 10, prescribedSets = 1, prescribedSeconds = 60, perSide = true, circuitIndex = 3, circuitRounds = 2, hint = "1 Min Per Side on Slantboard"),
                ExercisePrescription("standing-pancake-pulse",  orderIndex = 11, prescribedSets = 1, prescribedReps = 20, circuitIndex = 3, circuitRounds = 2),
                ExercisePrescription("couch-stretch",           orderIndex = 12, prescribedSets = 1, prescribedSeconds = 60, perSide = true, circuitIndex = 3, circuitRounds = 2, hint = "1 Min Per Side"),
            ),
        ),
    ),
    days = listOf(
        PlanDaySeed(dayIndex = 1, sessionTemplateSlug = "surf-lower-mon-fri", weekdayLabel = "Mon"),
        PlanDaySeed(dayIndex = 2, sessionTemplateSlug = "surf-upper-tue", weekdayLabel = "Tue"),
        PlanDaySeed(dayIndex = 3, sessionTemplateSlug = "surf-lower-wed", weekdayLabel = "Wed"),
        PlanDaySeed(dayIndex = 4, sessionTemplateSlug = "surf-upper-thu", weekdayLabel = "Thu"),
        PlanDaySeed(dayIndex = 5, sessionTemplateSlug = "surf-lower-mon-fri", weekdayLabel = "Fri"),
    ),
)
