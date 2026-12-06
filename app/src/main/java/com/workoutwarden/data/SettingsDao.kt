package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import com.workoutwarden.domain.DEFAULT_SESSION_MINUTES
import com.workoutwarden.domain.STRENGTH_MET
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.activityMet
import com.workoutwarden.domain.bmrKcalPerDay
import com.workoutwarden.domain.estimateKcal
import java.time.Year

object ProfileKeys {
    const val WEIGHT_KG = "profile_weight_kg"
    const val HEIGHT_CM = "profile_height_cm"
    const val BIRTH_YEAR = "profile_birth_year"
    const val SEX = "profile_sex"
    const val SESSION_MINUTES = "profile_session_minutes"
}

fun getSetting(db: SQLiteDatabase, key: String): String? =
    db.query("SELECT value FROM settings WHERE key = ?", key) { it.strOrNull("value") }.firstOrNull()

fun setSetting(db: SQLiteDatabase, key: String, value: String) {
    db.exec(
        """INSERT INTO settings (key, value) VALUES (?, ?)
           ON CONFLICT(key) DO UPDATE SET value = excluded.value""",
        key,
        value,
    )
}

fun fetchActivePlanId(db: SQLiteDatabase): Long? = getSetting(db, "active_plan_id")?.toLongOrNull()

fun setActivePlanId(db: SQLiteDatabase, planId: Long) = setSetting(db, "active_plan_id", planId.toString())

/** Null until all four BMR fields are set and plausible. */
fun fetchProfile(db: SQLiteDatabase): UserProfile? {
    val keys = arrayOf(ProfileKeys.WEIGHT_KG, ProfileKeys.HEIGHT_CM, ProfileKeys.BIRTH_YEAR, ProfileKeys.SEX, ProfileKeys.SESSION_MINUTES)
    val map = db.query("SELECT key, value FROM settings WHERE key IN (?, ?, ?, ?, ?)", *keys) {
        it.str("key") to it.strOrNull("value")
    }.toMap()
    fun positive(key: String): Double? = map[key]?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val weightKg = positive(ProfileKeys.WEIGHT_KG) ?: return null
    val heightCm = positive(ProfileKeys.HEIGHT_CM) ?: return null
    val birthYear = positive(ProfileKeys.BIRTH_YEAR)?.toInt() ?: return null
    val sex = Sex.fromKey(map[ProfileKeys.SEX]) ?: return null
    val sessionMinutes = positive(ProfileKeys.SESSION_MINUTES)?.toInt() ?: DEFAULT_SESSION_MINUTES
    return UserProfile(weightKg, heightCm, birthYear, sex, sessionMinutes)
}

/** Persists the profile, then backfills kcal snapshots for rows that never had one
 * (kcal IS NULL). Existing snapshots are deliberately untouched — per-entry kcal is
 * frozen at write time; profile edits only fill gaps. */
fun saveProfile(db: SQLiteDatabase, profile: UserProfile, currentYear: Int = Year.now().value) {
    db.inTransaction {
        setSetting(db, ProfileKeys.WEIGHT_KG, profile.weightKg.plain())
        setSetting(db, ProfileKeys.HEIGHT_CM, profile.heightCm.plain())
        setSetting(db, ProfileKeys.BIRTH_YEAR, profile.birthYear.toString())
        setSetting(db, ProfileKeys.SEX, profile.sex.key)
        setSetting(db, ProfileKeys.SESSION_MINUTES, profile.sessionMinutes.toString())

        val bmr = bmrKcalPerDay(profile, currentYear)
        for (a in fetchActivities(db)) {
            val perMinute = activityMet(a.slug) * bmr / 24 / 60
            // A nonsense profile (BMR ≤ 0) must not write 0/negative kcal over NULLs.
            if (!(perMinute > 0)) continue
            db.exec(
                """UPDATE activity_sessions
                   SET kcal = CAST(ROUND(duration_minutes * ?) AS INTEGER)
                   WHERE kcal IS NULL AND duration_minutes IS NOT NULL AND duration_minutes > 0 AND activity_id = ?""",
                perMinute,
                a.id,
            )
        }
        estimateKcal(STRENGTH_MET, profile.sessionMinutes, profile, currentYear)?.let { sessionKcal ->
            db.exec("UPDATE sessions SET kcal = ? WHERE kcal IS NULL AND finished = 1", sessionKcal)
        }
    }
}

/** "80" instead of "80.0" — the format RN wrote (String(80)) and reads back. */
private fun Double.plain(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()
