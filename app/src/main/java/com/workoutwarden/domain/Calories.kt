package com.workoutwarden.domain

import java.util.Locale

// Pure calorie approximation: BMR-corrected MET formula, ported from calories.ts.
// kcal = MET × (BMR / 24) × hours — one hour at MET 1 equals one hour of resting
// metabolism. BMR via revised Harris-Benedict (Roza & Shizgal 1984). Rendered
// values carry a ~ prefix: this is an approximation by design.

/** MET per activity slug. Constants, not a seed column: kcal is computed at write
 * time. SeedsTest keeps this map in sync with the activity seed. */
val ACTIVITY_MET: Map<String, Double> = mapOf(
    "surf" to 4.0,
    "altinha" to 5.0,
    "run" to 8.0,
    "climb" to 7.5,
    "snowboard" to 5.3,
)

const val DEFAULT_ACTIVITY_MET = 4.0

/** Resistance training including rests between sets. */
const val STRENGTH_MET = 4.0

fun activityMet(slug: String): Double = ACTIVITY_MET[slug] ?: DEFAULT_ACTIVITY_MET

fun bmrKcalPerDay(profile: UserProfile, currentYear: Int): Double {
    val age = currentYear - profile.birthYear
    return if (profile.sex == Sex.Male) {
        88.362 + 13.397 * profile.weightKg + 4.799 * profile.heightCm - 5.677 * age
    } else {
        447.593 + 9.247 * profile.weightKg + 3.098 * profile.heightCm - 4.33 * age
    }
}

/** Rounded kcal for [minutes] at [met], or null when profile/duration is missing or
 * the estimate is not positive (an implausible profile can drive BMR negative) —
 * NULL means "unknown", never 0 or negative. Java's Math.round rounds ties up, like JS Math.round. */
fun estimateKcal(met: Double, minutes: Int?, profile: UserProfile?, currentYear: Int): Int? {
    if (profile == null || minutes == null || minutes <= 0) return null
    val kcal = Math.round(met * bmrKcalPerDay(profile, currentYear) / 24 * (minutes / 60.0))
    return if (kcal > 0) kcal.toInt() else null
}

/** '455' or '123.5K' — compact display for large totals. */
fun formatKcal(n: Int): String = if (n >= 10000) String.format(Locale.ROOT, "%.1fK", n / 1000.0) else n.toString()
