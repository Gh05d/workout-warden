package com.workoutwarden.domain

enum class Sex(val key: String) {
    Male("male"),
    Female("female"),
    ;

    companion object {
        fun fromKey(key: String?): Sex? = entries.firstOrNull { it.key == key }
    }
}

/** Body profile driving calorie estimation. Stored as settings rows (profile_*
 * keys); birthYear instead of age so it never goes stale. */
data class UserProfile(
    val weightKg: Double,
    val heightCm: Double,
    val birthYear: Int,
    val sex: Sex,
    /** Flat duration assumed for one finished plan workout. Default 60. */
    val sessionMinutes: Int,
)

/** Length of a strength session when the profile does not say (sessions store none). */
const val DEFAULT_SESSION_MINUTES = 60
