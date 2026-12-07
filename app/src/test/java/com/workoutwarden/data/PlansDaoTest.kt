package com.workoutwarden.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.domain.STRENGTH_MET
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.domain.estimateKcal
import com.workoutwarden.seeds.PLANS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Year

@RunWith(AndroidJUnit4::class)
class PlansDaoTest {
    private val profile = UserProfile(weightKg = 80.0, heightCm = 180.0, birthYear = 1990, sex = Sex.Male, sessionMinutes = 60)
    private val year = Year.now().value

    private fun seeded(): SQLiteDatabase = SQLiteDatabase.create(null).also {
        it.setForeignKeyConstraintsEnabled(true)
        initDB(it)
    }

    /** celebrationDb.test.ts fixture: plan 1 'Surf 2.0' with weeks 1+2; week 2 has open sessions 10–12. */
    private fun recapDb(): SQLiteDatabase = TestDb.empty().also { db ->
        db.execSQL("INSERT INTO plans (id, slug, name) VALUES (1, 'surf-2', 'Surf 2.0')")
        db.execSQL("INSERT INTO weeks (id, plan_id) VALUES (1, 1), (2, 1)")
        db.execSQL(
            """INSERT INTO sessions (id, week_id, day_index, session_name, finished) VALUES
                 (10, 2, 1, 'Foundation A', 0), (11, 2, 2, 'Foundation B', 0), (12, 2, 3, 'Foundation C', 0)""",
        )
        db.execSQL("INSERT INTO activities (id, slug, name) VALUES (1, 'surf', 'Surfing'), (2, 'altinha', 'Altinha')")
    }

    private fun weekFinished(db: SQLiteDatabase, weekId: Long) = db.scalarLong("SELECT finished FROM weeks WHERE id = $weekId")

    @Test
    fun `fetchPlans lists the seeded plans by id`() =
        assertEquals(listOf("surf", "surf-2", "strength", "foundation"), fetchPlans(seeded()).map { it.slug })

    @Test
    fun `fetchPlanDays returns the days with template names in day order`() {
        val db = seeded()
        val surf2 = PLANS.single { it.slug == "surf-2" }
        val days = fetchPlanDays(db, fetchPlans(db).single { it.slug == "surf-2" }.id)
        assertEquals(surf2.days.map { it.dayIndex }, days.map { it.dayIndex })
        assertEquals(surf2.days.map { it.weekdayLabel }, days.map { it.weekdayLabel })
        val names = surf2.sessionTemplates.associate { it.slug to it.name }
        assertEquals(surf2.days.map { names.getValue(it.sessionTemplateSlug) }, days.map { it.sessionTemplateName })
    }

    @Test
    fun `a session carries its template's equipment, none when the template names none`() {
        val db = seeded()
        val foundation = PLANS.single { it.slug == "foundation" }
        val bySlug = foundation.sessionTemplates.associateBy { it.slug }
        val week = fetchWeekById(db, createWeek(db, fetchPlans(db).single { it.slug == "foundation" }.id))!!
        assertEquals(foundation.days.map { bySlug.getValue(it.sessionTemplateSlug).equipment }, week.sessions.map { it.equipment })
        assertTrue(week.sessions.all { it.equipment.isNotEmpty() })
        val surf2 = fetchWeekById(db, createWeek(db, fetchPlans(db).single { it.slug == "surf-2" }.id))!!
        assertTrue(surf2.sessions.all { it.equipment.isEmpty() })
    }

    @Test
    fun `equipment reaches a database whose session_templates pre-date the column`() {
        val db = SQLiteDatabase.create(null)
        db.execSQL("CREATE TABLE session_templates (id INTEGER PRIMARY KEY AUTOINCREMENT, slug TEXT NOT NULL UNIQUE, name TEXT NOT NULL)")
        initDB(db)
        val week = fetchWeekById(db, createWeek(db, fetchPlans(db).single { it.slug == "foundation" }.id))!!
        assertEquals(listOf("Band", "Dip bars", "Bench", "Barbell + plates"), week.sessions.single { it.dayIndex == 2 }.equipment)
    }

    @Test
    fun `createWeek copies the template prescriptions and pre-creates empty sets`() {
        val db = seeded()
        val planId = fetchPlans(db).single { it.slug == "surf-2" }.id
        val weekId = createWeek(db, planId)
        val week = fetchWeekById(db, weekId)!!
        val surf2 = PLANS.single { it.slug == "surf-2" }
        assertEquals(surf2.days.size, week.sessions.size)
        assertFalse(week.finished)
        val mon = week.sessions.first()
        val tpl = surf2.sessionTemplates.single { it.slug == surf2.days.first().sessionTemplateSlug }
        assertEquals(tpl.exercises.map { it.exerciseSlug }, mon.exercises.map { it.exerciseSlug })
        assertEquals(tpl.exercises.map { it.prescribedSets }, mon.exercises.map { it.sets.size })
        assertEquals(tpl.exercises.map { it.hint }, mon.exercises.map { it.hint })
        assertTrue(mon.exercises.flatMap { it.sets }.all { it.weight == null && it.reps == null && it.seconds == null })
        assertEquals(mon.exercises.first().sets.map { it.setIndex }, (1..tpl.exercises.first().prescribedSets).toList())
    }

    @Test
    fun `fetchWeeksByPlan lists newest first, deleteWeek cascades`() {
        val db = seeded()
        val planId = fetchPlans(db).first().id
        val older = createWeek(db, planId)
        val newer = createWeek(db, planId) // same created_at second — id breaks the tie
        assertEquals(listOf(newer, older), fetchWeeksByPlan(db, planId).map { it.id })
        assertEquals(listOf(newer, older), fetchAllWeeks(db).map { it.id })
        deleteWeek(db, newer)
        assertEquals(listOf(older), fetchWeeksByPlan(db, planId).map { it.id })
        assertEquals(0L, db.scalarLong("SELECT COUNT(*) FROM sessions WHERE week_id = $newer"))
        assertNull(fetchWeekById(db, newer))
    }

    @Test
    fun `updateSet changes only the given fields, null clears`() {
        val db = seeded()
        val week = fetchWeekById(db, createWeek(db, fetchPlans(db).first().id))!!
        val set = week.sessions.first().exercises.first().sets.first()
        updateSet(db, set.id, SetPatch(weight = Opt.Set(42.5), reps = Opt.Set(8)))
        updateSet(db, set.id, SetPatch(seconds = Opt.Set(30)))
        updateSet(db, set.id, SetPatch(reps = Opt.Set(null)))
        updateSet(db, set.id, SetPatch())
        val after = fetchWeekById(db, week.id)!!.sessions.first().exercises.first().sets.first()
        assertEquals(SetLog(set.id, set.sessionExerciseId, set.setIndex, 42.5, null, 30), after)
    }

    @Test
    fun `setSessionExerciseFinished toggles the flag`() {
        val db = seeded()
        val week = fetchWeekById(db, createWeek(db, fetchPlans(db).first().id))!!
        val se = week.sessions.first().exercises.first()
        setSessionExerciseFinished(db, se.id, true)
        assertTrue(fetchWeekById(db, week.id)!!.sessions.first().exercises.first().finished)
        setSessionExerciseFinished(db, se.id, false)
        assertFalse(fetchWeekById(db, week.id)!!.sessions.first().exercises.first().finished)
    }

    @Test
    fun `fetchExerciseHistory returns the latest values per set index and the max weight, excluding a session`() {
        val db = seeded()
        val planId = fetchPlans(db).first().id
        val w1 = fetchWeekById(db, createWeek(db, planId))!!
        val w2 = fetchWeekById(db, createWeek(db, planId))!!
        val w3 = fetchWeekById(db, createWeek(db, planId))!!
        val ex1 = w1.sessions.first().exercises.first()
        val ex2 = w2.sessions.first().exercises.first()
        val ex3 = w3.sessions.first().exercises.first()
        updateSet(db, ex1.sets[0].id, SetPatch(weight = Opt.Set(50.0), reps = Opt.Set(5)))
        updateSet(db, ex2.sets[0].id, SetPatch(weight = Opt.Set(45.0), reps = Opt.Set(6)))
        updateSet(db, ex3.sets[0].id, SetPatch(weight = Opt.Set(99.0), reps = Opt.Set(1))) // current session: excluded
        val history = fetchExerciseHistory(db, listOf(ex1.exerciseId, 999L), excludeSessionId = ex3.sessionId)
        val h = history.getValue(ex1.exerciseId)
        assertEquals(PrevSetValue(reps = 6, weight = 45.0), h.prevSetsByIndex[1]) // newest other session wins
        assertEquals(50.0, h.maxWeight!!, 0.0)
        assertEquals(ExerciseHistory(emptyMap(), null), history.getValue(999L))
        assertEquals(emptyMap<Long, ExerciseHistory>(), fetchExerciseHistory(db, emptyList(), 1L))
    }

    @Test
    fun `finishSession reports weekFinished only when this call finished the week`() {
        val db = recapDb()
        assertEquals(FinishResult(false), finishSession(db, 10, year))
        assertEquals(0L, weekFinished(db, 2))
        assertEquals(FinishResult(false), finishSession(db, 11, year))
        assertEquals(FinishResult(true), finishSession(db, 12, year))
        assertEquals(1L, weekFinished(db, 2))
        assertEquals(FinishResult(false), finishSession(db, 11, year)) // "Update Day" never re-fires
        assertTrue(db.scalarString("SELECT trained_at FROM sessions WHERE id = 10") != null)
    }

    @Test
    fun `finishSession on an unknown session reports false`() {
        // RN returned weekFinished=true here (0 total == 0 done) and would fire the finale.
        val db = recapDb()
        assertEquals(FinishResult(false), finishSession(db, 999, year))
    }

    @Test
    fun `finishSession writes the flat kcal estimate when a profile exists`() {
        val db = recapDb()
        saveProfile(db, profile.copy(sessionMinutes = 75), year)
        finishSession(db, 10, year)
        assertEquals(
            estimateKcal(STRENGTH_MET, 75, profile.copy(sessionMinutes = 75), year)?.toLong(),
            db.scalarLong("SELECT kcal FROM sessions WHERE id = 10"),
        )
    }

    @Test
    fun `finishSession writes null kcal without a profile and still cascades`() {
        val db = recapDb()
        db.execSQL("DELETE FROM sessions WHERE id IN (11, 12)")
        assertEquals(FinishResult(true), finishSession(db, 10, year))
        assertNull(db.scalarLong("SELECT kcal FROM sessions WHERE id = 10"))
    }

    @Test
    fun `fetchWeekRecap counts, numbers the week and sums known kcal`() {
        val db = recapDb()
        db.execSQL("UPDATE sessions SET finished = 1, kcal = 300 WHERE id = 10")
        db.execSQL("UPDATE sessions SET finished = 1, kcal = NULL WHERE id = 11")
        db.execSQL("UPDATE sessions SET kcal = 777 WHERE id = 12")
        db.execSQL(
            """INSERT INTO activity_sessions (activity_id, performed_at, kcal) VALUES
                 (1, '2026-09-21', 200), (2, '2026-09-27', NULL), (1, '2026-09-20', 999), (1, '2026-09-28', 999)""",
        )
        assertEquals(
            WeekRecap(planName = "Surf 2.0", weekNumber = 2, sessionsDone = 2, sessionsTotal = 3, activityCount = 2, kcal = 500),
            fetchWeekRecap(db, 2, "2026-09-21", "2026-09-27"),
        )
    }

    @Test
    fun `fetchWeekRecap kcal is null when every snapshot is unknown`() {
        val db = recapDb()
        db.execSQL("UPDATE sessions SET finished = 1 WHERE id = 10")
        val recap = fetchWeekRecap(db, 2, "2026-09-21", "2026-09-27")
        assertNull(recap.kcal)
        assertEquals(0, recap.activityCount)
        assertEquals(1, recap.sessionsDone)
    }

    @Test
    fun `fetchWeekRecap throws for an unknown week`() {
        val e = assertThrows(NoSuchElementException::class.java) { fetchWeekRecap(recapDb(), 99, "2026-09-21", "2026-09-27") }
        assertEquals("Week 99 not found", e.message)
    }

    @Test
    fun `newest week id follows fetchWeeksByPlan's order without loading the weeks`() {
        val db = seeded()
        val plan = fetchActivePlanId(db)!!
        assertNull(fetchNewestWeekId(db, plan))
        createWeek(db, plan)
        val second = createWeek(db, plan)
        // Same created_at second: the id breaks the tie, exactly like fetchWeeksByPlan.
        assertEquals(fetchWeeksByPlan(db, plan).first().id, fetchNewestWeekId(db, plan))
        assertEquals(second, fetchNewestWeekId(db, plan))
    }
}
