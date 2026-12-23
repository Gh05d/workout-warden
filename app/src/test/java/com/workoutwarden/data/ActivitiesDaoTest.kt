package com.workoutwarden.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.domain.ACTIVITY_MET
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.estimateKcal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Year

@RunWith(AndroidJUnit4::class)
class ActivitiesDaoTest {
    private val profile = UserProfile(weightKg = 80.0, heightCm = 180.0, birthYear = 1990, sex = Sex.Male, sessionMinutes = 60)
    private val year = Year.now().value

    private fun draft(
        activityId: Long = 1,
        performedAt: String = "2026-08-05",
        durationMinutes: Int? = null,
        spot: String? = null,
        note: String? = null,
        rating: Int? = null,
        distanceKm: Double? = null,
    ) = ActivitySessionDraft(activityId, performedAt, durationMinutes, spot, note, rating, distanceKm)

    @Test
    fun `creates a session and reads it back joined with the activity`() {
        val db = TestDb.fixture()
        val id = createActivitySession(db, draft(durationMinutes = 90, spot = "Uluwatu", note = "offshore, hip high"), year)
        assertTrue(id > 0)
        val s = fetchActivitySessions(db).single()
        assertEquals(
            listOf(id, 1L, "surf", "Surfing", "2026-08-05", 90, "Uluwatu", "offshore, hip high"),
            listOf(s.id, s.activityId, s.activitySlug, s.activityName, s.performedAt, s.durationMinutes, s.spot, s.note),
        )
    }

    @Test
    fun `lists newest first and respects fromDate`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(performedAt = "2026-08-01"), year)
        createActivitySession(db, draft(activityId = 2, performedAt = "2026-08-05", durationMinutes = 60), year)
        assertEquals(listOf("2026-08-05", "2026-08-01"), fetchActivitySessions(db).map { it.performedAt })
        assertEquals(listOf("altinha"), fetchActivitySessions(db, fromDate = "2026-08-03").map { it.activitySlug })
    }

    @Test
    fun `allows two sessions on the same day`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(durationMinutes = 60), year)
        createActivitySession(db, draft(durationMinutes = 45), year)
        assertEquals(2, fetchActivitySessions(db).size)
    }

    @Test
    fun `round-trips a rating through create, fetch and update`() {
        val db = TestDb.fixture()
        val id = createActivitySession(db, draft(durationMinutes = 120, spot = "Batukaras", rating = 4), year)
        assertEquals(4, fetchActivitySessions(db).single().rating)
        updateActivitySession(db, id, ActivitySessionPatch(rating = Opt.Set(2)), year)
        assertEquals(2, fetchActivitySessions(db).single().rating)
        updateActivitySession(db, id, ActivitySessionPatch(rating = Opt.Set(null)), year)
        assertNull(fetchActivitySessions(db).single().rating)
    }

    @Test
    fun `stores no rating and no distance when the draft omits them`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(), year)
        val s = fetchActivitySessions(db).single()
        assertNull(s.rating)
        assertNull(s.distanceKm)
    }

    @Test
    fun `drills round-trip in order, survive other edits and go with the entry`() {
        val db = TestDb.fixture()
        val drills = listOf(
            Drill("All tricks", DrillSide.LEFT, DrillUnit.SONGS, 1),
            Drill("Juggling", DrillSide.RIGHT, DrillUnit.MINUTES, 4),
            Drill("Chest stall", DrillSide.BOTH, DrillUnit.REPS, null),
        )
        val id = createActivitySession(db, draft(activityId = 2).copy(drills = drills), year)
        createActivitySession(db, draft(activityId = 2, performedAt = "2026-08-01"), year)
        assertEquals(listOf(drills, emptyList()), fetchActivitySessions(db).map { it.drills })
        updateActivitySession(db, id, ActivitySessionPatch(rating = Opt.Set(3)), year)
        assertEquals(drills, fetchActivitySessions(db).first().drills)
        updateActivitySession(db, id, ActivitySessionPatch(drills = Opt.Set(drills.reversed().take(2))), year)
        assertEquals(drills.reversed().take(2), fetchActivitySessions(db).first().drills)
        deleteActivitySession(db, id)
        assertEquals(0L, db.scalarLong("SELECT COUNT(*) FROM activity_session_drills"))
    }

    @Test
    fun `round-trips a running distance`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO activities (id, slug, name) VALUES (3, 'run', 'Running')")
        val id = createActivitySession(db, draft(activityId = 3, durationMinutes = 50, distanceKm = 10.5), year)
        assertEquals(10.5, fetchActivitySessions(db).single().distanceKm!!, 0.0)
        updateActivitySession(db, id, ActivitySessionPatch(distanceKm = Opt.Set(null)), year)
        assertNull(fetchActivitySessions(db).single().distanceKm)
    }

    @Test
    fun `partially updates only the given fields`() {
        val db = TestDb.fixture()
        val id = createActivitySession(db, draft(durationMinutes = 90, spot = "Uluwatu"), year)
        updateActivitySession(db, id, ActivitySessionPatch(durationMinutes = Opt.Set(120), note = Opt.Set("long one")), year)
        val s = fetchActivitySessions(db).single()
        assertEquals(listOf(120, "long one", "Uluwatu", "2026-08-05"), listOf(s.durationMinutes, s.note, s.spot, s.performedAt))
    }

    @Test
    fun `deletes a session`() {
        val db = TestDb.fixture()
        val id = createActivitySession(db, draft(), year)
        deleteActivitySession(db, id)
        assertEquals(0, fetchActivitySessions(db).size)
    }

    @Test
    fun `activity heatmap groups per day and activity, honoring fromDate`() {
        val db = TestDb.fixture()
        for ((act, day) in listOf(1L to "2026-08-05", 1L to "2026-08-05", 2L to "2026-08-05", 1L to "2026-08-01", 1L to "2026-06-01")) {
            createActivitySession(db, draft(activityId = act, performedAt = day), year)
        }
        val map = fetchActivityHeatmapData(db, "2026-07-01")
        assertEquals(listOf("2026-08-01", "2026-08-05"), map.keys.toList())
        assertEquals(listOf(ActivityDayEntry(1, 2), ActivityDayEntry(2, 1)), map["2026-08-05"])
        assertEquals(listOf(ActivityDayEntry(1, 1)), map["2026-08-01"])
    }

    @Test
    fun `recent spots group per activity, most recent first, without nulls`() {
        val db = TestDb.fixture()
        for ((act, day, spot) in listOf(
            Triple(1L, "2026-08-01", "Uluwatu"),
            Triple(1L, "2026-08-03", "Padang Padang"),
            Triple(1L, "2026-08-05", "Uluwatu"),
            Triple(2L, "2026-08-04", "Praia do Forte"),
            Triple(1L, "2026-08-02", null),
        )) {
            createActivitySession(db, draft(activityId = act, performedAt = day, spot = spot), year)
        }
        val map = fetchRecentSpots(db)
        assertEquals(listOf("Uluwatu", "Padang Padang"), map[1L])
        assertEquals(listOf("Praia do Forte"), map[2L])
    }

    @Test
    fun `recent spots cap at 8 per activity`() {
        val db = TestDb.fixture()
        for (i in 1..10) createActivitySession(db, draft(performedAt = "2026-07-%02d".format(i), spot = "Spot $i"), year)
        val spots = fetchRecentSpots(db).getValue(1L)
        assertEquals(RECENT_SPOTS_LIMIT, spots.size)
        assertEquals("Spot 10", spots.first())
        assertTrue("Spot 1" !in spots)
    }

    @Test
    fun `recent spots are empty when nothing has a spot`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(durationMinutes = 60), year)
        assertEquals(emptyMap<Long, List<String>>(), fetchRecentSpots(db))
    }

    @Test
    fun `recent spots break a same-day tie toward the newer row and stay per activity`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(spot = "Older Spot"), year)
        createActivitySession(db, draft(spot = "Newer Spot"), year)
        createActivitySession(db, draft(activityId = 2, spot = "Older Spot"), year)
        val map = fetchRecentSpots(db)
        assertEquals(listOf("Newer Spot", "Older Spot"), map[1L])
        assertEquals(listOf("Older Spot"), map[2L])
    }

    @Test
    fun `kcal is null without a profile`() {
        val db = TestDb.fixture()
        createActivitySession(db, draft(durationMinutes = 90), year)
        assertNull(fetchActivitySessions(db).single().kcal)
    }

    @Test
    fun `kcal is computed at create time from duration, profile and activity MET`() {
        val db = TestDb.fixture()
        saveProfile(db, profile, year)
        createActivitySession(db, draft(durationMinutes = 90), year)
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("surf"), 90, profile, year), fetchActivitySessions(db).single().kcal)
    }

    @Test
    fun `kcal is null for untimed entries even with a profile`() {
        val db = TestDb.fixture()
        saveProfile(db, profile, year)
        createActivitySession(db, draft(), year)
        assertNull(fetchActivitySessions(db).single().kcal)
    }

    @Test
    fun `kcal is recomputed on every update`() {
        val db = TestDb.fixture()
        db.execSQL("INSERT INTO activities (id, slug, name) VALUES (4, 'climb', 'Climbing')")
        saveProfile(db, profile, year)
        val id = createActivitySession(db, draft(durationMinutes = 60), year)
        updateActivitySession(db, id, ActivitySessionPatch(durationMinutes = Opt.Set(120)), year)
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("surf"), 120, profile, year), fetchActivitySessions(db).single().kcal)
        updateActivitySession(db, id, ActivitySessionPatch(activityId = Opt.Set(4L)), year)
        assertEquals(estimateKcal(ACTIVITY_MET.getValue("climb"), 120, profile, year), fetchActivitySessions(db).single().kcal)
        updateActivitySession(db, id, ActivitySessionPatch(durationMinutes = Opt.Set(null)), year)
        assertNull(fetchActivitySessions(db).single().kcal)
    }
}
