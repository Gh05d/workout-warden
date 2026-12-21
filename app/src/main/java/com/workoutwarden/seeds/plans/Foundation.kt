// Seed data. Changing a shipped plan's prescriptions or days: bump SEED_REVISION (seeds/Seeds.kt).
//
// Foundation (2026-12): the off-season plan for Germany — no surfing, goal "fit, injury-free,
// mobile", 5 days of about 30 minutes. Equipment: dip bars, a bench, a barbell with 7 kg per
// side, one 8 kg dumbbell, 1–3 kg mini dumbbells, bands. The pull-up bar is away from the
// training room, so everything that needs it comes last in its session. Loads are light, so
// the prescriptions lean on tempo, single-leg work and range of motion instead of weight.
// Rotation: anti-rotation (Pallof) plus one controlled band rotation on the mobility day.
// No jumps: altinha and cardio run alongside as activities and cover that.

package com.workoutwarden.seeds.plans

import com.workoutwarden.seeds.ExercisePrescription
import com.workoutwarden.seeds.PlanDaySeed
import com.workoutwarden.seeds.PlanSeed
import com.workoutwarden.seeds.SessionTemplateSeed

val FOUNDATION = PlanSeed(
    slug = "foundation",
    name = "Foundation",
    description = "5-day off-season plan — fit, injury-free, mobile. Dip bars, bench, light barbell, bands",
    sessionTemplates = listOf(
        SessionTemplateSeed(
            slug = "foundation-knees-mon",
            name = "Knees + Ankles",
            equipment = listOf("Low step", "8 kg dumbbell", "Bench", "Barbell + plates"),
            exercises = listOf(
                ExercisePrescription("backward-walking",            orderIndex = 1, prescribedSets = 1, prescribedSeconds = 300, hint = "Walk backwards for 5 Mins"),
                ExercisePrescription("atg-split-squat",             orderIndex = 2, prescribedSets = 3, prescribedReps = 8, perSide = true, hint = "Hold the 8 kg dumbbell at the chest once bodyweight is clean. Front foot on a plate if the heel lifts. Neutral pelvis — do NOT arch the lower back."),
                ExercisePrescription("reverse-step-up",             orderIndex = 3, prescribedSets = 3, prescribedReps = 10, perSide = true, hint = "Low step, not the bench. Slow on the way down, heel only kisses the floor."),
                ExercisePrescription("reverse-nordic",              orderIndex = 4, prescribedSets = 2, prescribedReps = 8, hint = "Lean back slowly — ribs down, do NOT arch the lower back"),
                ExercisePrescription("straight-leg-calf-raise",     orderIndex = 5, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("bent-leg-calf-raise",         orderIndex = 6, prescribedSets = 1, prescribedReps = 15, circuitIndex = 1, circuitRounds = 3, hint = "Seated on the bench, barbell across the knees"),
                ExercisePrescription("tibialis-raise",              orderIndex = 7, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("couch-stretch",               orderIndex = 8, prescribedSets = 1, prescribedSeconds = 60, perSide = true, hint = "1 Min Per Side"),
            ),
        ),
        SessionTemplateSeed(
            slug = "foundation-push-tue",
            name = "Push + Shoulder",
            equipment = listOf("Band", "Dip bars", "Bench", "Barbell + plates"),
            exercises = listOf(
                ExercisePrescription("band-pull-apart",             orderIndex = 1, prescribedSets = 2, prescribedReps = 20),
                ExercisePrescription("dip",                         orderIndex = 2, prescribedSets = 4, prescribedReps = 8, hint = "Shoulders down and back, slight forward lean. Only as deep as the shoulders stay pain-free; 3 s on the way down."),
                ExercisePrescription("chest-press",                 orderIndex = 3, prescribedSets = 3, prescribedReps = 12, hint = "Barbell with all plates. 3 s down, pause on the chest — the tempo is the load."),
                ExercisePrescription("shoulder-press",              orderIndex = 4, prescribedSets = 3, prescribedReps = 10, hint = "Barbell, standing. Ribs down, glutes tight, finish with the arms next to the ears."),
                ExercisePrescription("external-rotation",           orderIndex = 5, prescribedSets = 1, prescribedReps = 15, perSide = true, circuitIndex = 1, circuitRounds = 3, hint = "Band, or side-lying with a 2–3 kg dumbbell"),
                ExercisePrescription("pigeon-pushup",               orderIndex = 6, prescribedSets = 1, prescribedReps = 10, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("cross-body-shoulder-stretch", orderIndex = 7, prescribedSets = 1, prescribedSeconds = 30, perSide = true, circuitIndex = 1, circuitRounds = 3, hint = "Arm straight across the chest, other hand draws it closer. Keep the shoulder DOWN — no shrugging. Gentle, not painful."),
            ),
        ),
        SessionTemplateSeed(
            slug = "foundation-mobility-wed",
            name = "Mobility + Core",
            equipment = listOf("8 kg dumbbell", "Bench", "Band", "Dip bars"),
            exercises = listOf(
                ExercisePrescription("jefferson-curl",              orderIndex = 1, prescribedSets = 3, prescribedReps = 8, hint = "8 kg dumbbell, standing on the bench — roll down slowly, vertebra by vertebra"),
                ExercisePrescription("resting-squat",               orderIndex = 2, prescribedSets = 1, prescribedSeconds = 60, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("standing-pancake-pulse",      orderIndex = 3, prescribedSets = 1, prescribedReps = 20, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("butterfly-stretch",           orderIndex = 4, prescribedSets = 1, prescribedSeconds = 60, circuitIndex = 1, circuitRounds = 2),
                ExercisePrescription("dead-bug",                    orderIndex = 5, prescribedSets = 1, prescribedReps = 8, perSide = true, circuitIndex = 2, circuitRounds = 3, hint = "Press the lower back gently into the floor and keep it there. Lower opposite arm and leg only as far as you can without the ribs flaring."),
                ExercisePrescription("side-plank",                  orderIndex = 6, prescribedSets = 1, prescribedSeconds = 30, perSide = true, circuitIndex = 2, circuitRounds = 3, hint = "Forearm under the shoulder, straight line head to feet, hips lifted. Drop to the bottom knee if the hips sag. Keep breathing."),
                ExercisePrescription("pallof-press",                orderIndex = 7, prescribedSets = 1, prescribedReps = 10, perSide = true, circuitIndex = 2, circuitRounds = 3, hint = "Band anchored at chest height, stand side-on. Press the handle straight out and resist the twist — the point is to NOT rotate."),
                ExercisePrescription("band-rotation",               orderIndex = 8, prescribedSets = 2, prescribedReps = 10, perSide = true, hint = "Band anchored at chest height, stand side-on. Rotate through torso AND hips, not just the arms. Control the way back."),
                ExercisePrescription("l-sit-progression",           orderIndex = 9, prescribedSets = 3, prescribedSeconds = 15, hint = "On the dip bars. Knees tucked first; shoulders pressed down, away from the ears."),
                ExercisePrescription("couch-stretch-lounge",        orderIndex = 10, prescribedSets = 1, prescribedSeconds = 60, perSide = true, hint = "1 Min Per Side"),
            ),
        ),
        SessionTemplateSeed(
            slug = "foundation-hinge-thu",
            name = "Hinge + Hips",
            equipment = listOf("Foot anchor", "Knee pad", "8 kg dumbbell", "Bench"),
            exercises = listOf(
                ExercisePrescription("nordic",                      orderIndex = 1, prescribedSets = 3, prescribedReps = 5, hint = "First two weeks only 2 sets of 3–4. Feet locked in, knees padded, hips straight. 3–5 s down, catch yourself with the hands and push back up. Stop if the knee hurts."),
                ExercisePrescription("single-leg-rdl",              orderIndex = 2, prescribedSets = 3, prescribedReps = 8, perSide = true, hint = "8 kg dumbbell in the hand opposite the standing leg. Hips level — no rounding or twisting."),
                ExercisePrescription("glute-bridge-single-leg",     orderIndex = 3, prescribedSets = 3, prescribedReps = 10, perSide = true, hint = "Shoulders on the bench (hip thrust). Drive through the planted heel, keep the pelvis level."),
                ExercisePrescription("mcgill-curlup",               orderIndex = 4, prescribedSets = 1, prescribedReps = 8, circuitIndex = 1, circuitRounds = 2, hint = "One knee bent, hands under the lower back to keep its natural curve. Lift only head and shoulders a few cm — do NOT round or flatten the spine."),
                ExercisePrescription("bird-dog",                    orderIndex = 5, prescribedSets = 1, prescribedReps = 8, perSide = true, circuitIndex = 1, circuitRounds = 2, hint = "Hands and knees. Extend opposite arm and leg to a straight line, slowly. Do not let the lower back sag or the hips rotate."),
                ExercisePrescription("elephant-walk",               orderIndex = 6, prescribedSets = 2, prescribedReps = 20, perSide = true),
                ExercisePrescription("hip-flexors",                 orderIndex = 7, prescribedSets = 1, prescribedSeconds = 60, perSide = true, hint = "1 Min Per Side"),
            ),
        ),
        SessionTemplateSeed(
            slug = "foundation-pull-fri",
            name = "Pull + Hang",
            equipment = listOf("Band", "Barbell + plates", "Bench", "8 kg dumbbell", "Mini dumbbell", "Pull-up bar"),
            exercises = listOf(
                ExercisePrescription("band-pull-apart",             orderIndex = 1, prescribedSets = 2, prescribedReps = 20),
                ExercisePrescription("barbell-row",                 orderIndex = 2, prescribedSets = 4, prescribedReps = 12, hint = "Barbell with all plates. Torso near parallel, back flat; pull to the lower ribs and pause 1 s at the top."),
                ExercisePrescription("pullover",                    orderIndex = 3, prescribedSets = 3, prescribedReps = 12, hint = "8 kg dumbbell, lying on the bench. Ribs down, reach long behind the head."),
                ExercisePrescription("trap-3-raise",                orderIndex = 4, prescribedSets = 1, prescribedReps = 10, perSide = true, circuitIndex = 1, circuitRounds = 3, hint = "1–3 kg dumbbell. Light and strict beats heavy."),
                ExercisePrescription("superman",                    orderIndex = 5, prescribedSets = 1, prescribedReps = 15, circuitIndex = 1, circuitRounds = 3),
                ExercisePrescription("dead-hang",                   orderIndex = 6, prescribedSets = 2, prescribedSeconds = 30, hint = "At the pull-up bar. Let the shoulders open, breathe."),
                ExercisePrescription("pullup",                      orderIndex = 7, prescribedSets = 3, prescribedReps = 8, asMaximum = true, hint = "Last, at the pull-up bar. Stop one rep before form breaks; lower for 3 s."),
            ),
        ),
    ),
    days = listOf(
        PlanDaySeed(dayIndex = 1, sessionTemplateSlug = "foundation-knees-mon", weekdayLabel = "Mon"),
        PlanDaySeed(dayIndex = 2, sessionTemplateSlug = "foundation-push-tue", weekdayLabel = "Tue"),
        PlanDaySeed(dayIndex = 3, sessionTemplateSlug = "foundation-mobility-wed", weekdayLabel = "Wed"),
        PlanDaySeed(dayIndex = 4, sessionTemplateSlug = "foundation-hinge-thu", weekdayLabel = "Thu"),
        PlanDaySeed(dayIndex = 5, sessionTemplateSlug = "foundation-pull-fri", weekdayLabel = "Fri"),
    ),
)
