package com.workoutwarden.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.domain.ACTIVITY_MET
import com.workoutwarden.domain.STRENGTH_MET
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.estimateKcal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Year

@RunWith(AndroidJUnit4::class)
class SettingsDaoTest {
    private val profile = UserProfile(weightKg = 80.0, heightCm = 180.0, birthYear = 1990, sex = Sex.Male, sessionMinutes = 60)
    private val year = Year.now().value

    @Test
    fun `getSetting is null for a missing key`() = assertNull(getSetting(TestDb.fixture(), "nope"))

    @Test
    fun `setSetting round-trips and overwrites`() {
        val db = TestDb.fixture()
        setSetting(db, "profile_weight_kg", "80")
        assertEquals("80", getSetting(db, "profile_weight_kg"))
        setSetting(db, "profile_weight_kg", "82.5")
        assertEquals("82.5", getSetting(db, "profile_weight_kg"))
    }

    @Test
    fun `active plan id reads RN-written settings and writes back`() {
        val db = TestDb.fixture()
        assertEquals(1L, fetchActivePlanId(db))
        setActivePlanId(db, 3L)
        assertEquals("3", getSetting(db, "active_plan_id"))
    }

    @Test
    fun `fetchProfile is null when nothing or only part is stored`() {
        val db = TestDb.fixture()
        assertNull(fetchProfile(db))
        setSetting(db, ProfileKeys.WEIGHT_KG, "80")
        setSetting(db, ProfileKeys.HEIGHT_CM, "180")
        assertNull(fetchProfile(db))
    }

    @Test
    fun `saveProfile round-trips`() {
        val db = TestDb.fixture()
        saveProfile(db, profile)
        assertEquals(profile, fetchProfile(db))
    }

    @Test
    fun `numbers are stored the way RN stored them`() {
        // A rollback to the RN app (and the RN-written device values) use "80", not "80.0".
        val db = TestDb.fixture()
        saveProfile(db, profile.copy(weightKg = 82.5))
        assertEquals("82.5", getSetting(db, ProfileKeys.WEIGHT_KG))
        assertEquals("180", getSetting(db, ProfileKeys.HEIGHT_CM))
        assertEquals("1990", getSetting(db, ProfileKeys.BIRTH_YEAR))
        assertEquals("male", getSetting(db, ProfileKeys.SEX))
        assertEquals("60", getSetting(db, ProfileKeys.SESSION_MINUTES))
    }

    @Test
    fun `sessionMinutes defaults to 60 when the key is missing`() {
        val db = TestDb.fixture()
        setSetting(db, ProfileKeys.WEIGHT_KG, "80")
        setSetting(db, ProfileKeys.HEIGHT_CM, "180")
        setSetting(db, ProfileKeys.BIRTH_YEAR, "1990")
        setSetting(db, ProfileKeys.SEX, "male")
        assertEquals(60, fetchProfile(db)!!.sessionMinutes)
    }

    @Test
    fun `fetchProfile rejects an unknown sex and non-positive numbers`() {
        val db = TestDb.fixture()
        saveProfile(db, profile)
        setSetting(db, ProfileKeys.SEX, "x")
        assertNull(fetchProfile(db))
        setSetting(db, ProfileKeys.SEX, "female")
        setSetting(db, ProfileKeys.WEIGHT_KG, "0")
        assertNull(fetchProfile(db))
    }

    @Test
    fun `saveProfile fills timed activity rows without kcal, per activity MET`() {
        val db = TestDb.fixture()
        db.execSQL(
            """INSERT INTO activity_sessions (id, activity_id, performed_at, duration_minutes, kcal) VALUES
                 (1, 1, '2026-08-01', 90, NULL),
                 (2, 2, '2026-08-02', 60, NULL),
                 (3, 1, '2026-08-03', NULL, NULL),
                 (4, 1, '2026-08-04', 60, 999)""",
        )
        saveProfile(db, profile, year)
        val kcal = db.query("SELECT kcal FROM activity_sessions ORDER BY id") { it.intOrNull("kcal") }
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("surf"), 90, profile, year), kcal[0])
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("altinha"), 60, profile, year), kcal[1])
        assertNull(kcal[2]) // untimed stays unknown
        assertEquals(999, kcal[3]) // existing snapshot untouched
    }

    @Test
    fun `saveProfile fills finished plan sessions with the flat estimate, skips unfinished`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1)")
        db.execSQL(
            """INSERT INTO sessions (id, week_id, day_index, session_name, finished, kcal) VALUES
                 (10, 1, 1, 'Lower', 1, NULL),
                 (11, 1, 2, 'Upper', 0, NULL),
                 (12, 1, 3, 'Lower', 1, 777)""",
        )
        saveProfile(db, profile, year)
        val kcal = db.query("SELECT kcal FROM sessions ORDER BY id") { it.intOrNull("kcal") }
        assertEquals(listOf(estimateKcal(STRENGTH_MET, 60, profile, year), null, 777), kcal)
    }

    @Test
    fun `fetchActivities returns the catalogue ordered by id`() {
        assertEquals(
            listOf(Activity(1, "surf", "Surfing"), Activity(2, "altinha", "Altinha")),
            fetchActivities(TestDb.fixture()),
        )
    }
}
