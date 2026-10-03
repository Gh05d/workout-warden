package com.workoutwarden.ui.session

import com.workoutwarden.celebration.FinishOutcome
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.Session
import com.workoutwarden.data.Week
import com.workoutwarden.domain.formatClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

class SessionModelsTest {
    private fun ex(
        id: Long = 1,
        reps: Int? = null,
        seconds: Int? = null,
        sets: Int = 1,
        perSide: Boolean = false,
        asMax: Boolean = false,
        circuit: Int? = null,
        rounds: Int? = null,
    ) = ExerciseInstance(
        id = id, sessionId = 1, exerciseId = id, exerciseSlug = "e$id", exerciseName = "E$id",
        exerciseDescription = null, video = null, orderIndex = id.toInt(), circuitIndex = circuit,
        circuitRounds = rounds, prescribedReps = reps, prescribedSeconds = seconds, prescribedSets = sets,
        perSide = perSide, asMaximum = asMax, hint = null, finished = false, sets = emptyList(),
    )

    private fun session(day: Int, finished: Boolean, trainedAt: String? = null) =
        Session(day.toLong(), 7, day, null, "S$day", trainedAt, finished, null, null, emptyList())

    @Test
    fun `prescriptions read like the RN cards`() {
        assertEquals("3 × 5 / SIDE", formatPrescription(ex(reps = 5, sets = 3, perSide = true)))
        assertEquals("MAX 10", formatPrescription(ex(reps = 10, asMax = true)))
        assertEquals("45S / SIDE", formatPrescription(ex(seconds = 45, perSide = true)))
        assertEquals("2 × 1:30", formatPrescription(ex(seconds = 90, sets = 2)))
        assertEquals("", formatPrescription(ex()))
        assertEquals("1:05", formatClock(65))
    }

    @Test
    fun `consecutive rows of one circuit fold into one group`() {
        val rows = listOf(
            ex(1, reps = 5),
            ex(2, reps = 5, circuit = 1, rounds = 3),
            ex(3, reps = 5, circuit = 1, rounds = 3),
            ex(4, reps = 5, circuit = 2, rounds = 3),
            ex(5, reps = 5),
        )
        val groups = groupByCircuit(rows)
        assertEquals(listOf(null, 3, 3, null), groups.map { it.circuitRounds })
        assertEquals(listOf(listOf(1L), listOf(2L, 3L), listOf(4L), listOf(5L)), groups.map { g -> g.exercises.map { it.id } })
    }

    @Test
    fun `a PR beats every earlier weight`() {
        assertTrue(isPersonalRecord(82.5, 80.0))
        assertTrue(isPersonalRecord(20.0, null))
        assertFalse(isPersonalRecord(80.0, 80.0))
        assertFalse(isPersonalRecord(null, 80.0))
    }

    @Test
    fun `progress counts finished exercises`() {
        assertEquals(SessionProgress(3, 8, 38), sessionProgress(List(3) { true } + List(5) { false }))
        assertEquals(SessionProgress(0, 0, 0), sessionProgress(emptyList()))
    }

    @Test
    fun `week title uses local trained days`() {
        val bangkok = ZoneId.of("Asia/Bangkok")
        val week = Week(7, 1, "Surf", "2026-07-20 01:00:00", false, listOf(
            session(1, true, "2026-07-21 12:00:00"), session(2, true, "2026-07-22 18:30:00"), session(3, false),
        ))
        assertEquals("WEEK 7 · 21.07 – 23.07", sessionWeekTitle(week, bangkok))
        assertEquals("WEEK 7", sessionWeekTitle(week.copy(sessions = listOf(session(1, false))), ZoneOffset.UTC))
    }

    @Test
    fun `finish messages stand in for the Phase 5 celebrations`() {
        assertEquals("DAY UPDATED", finishMessage(FinishOutcome.UPDATED))
        assertEquals("DAY FINISHED", finishMessage(FinishOutcome.DAY))
        assertEquals("WEEK FINISHED", finishMessage(FinishOutcome.WEEK))
        assertEquals("There are still exercises open", OPEN_EXERCISES)
    }

    @Test
    fun `video links from every stored form`() {
        val url = "https://www.youtube.com/watch?v=abc123"
        assertEquals(url, youtubeWatchUrl("abc123"))
        assertEquals(url, youtubeWatchUrl("https://www.youtube.com/watch?v=abc123&t=10"))
        assertEquals(url, youtubeWatchUrl("https://youtube.com/shorts/abc123?feature=share"))
        assertEquals(url, youtubeWatchUrl("https://youtu.be/abc123"))
        assertNull(youtubeWatchUrl(null))
        assertNull(youtubeWatchUrl("  "))
    }

    @Test
    fun `day tabs and the page to open`() {
        val days = (1..5).map { PlanDay(it.toLong(), 1, 1, it, if (it == 1) "Mon" else null, "Day $it") }
        assertEquals("Day 1: Mon", dayTabLabel(days[0]))
        assertEquals("Day 2", dayTabLabel(days[1]))
        val week = Week(7, 1, "Surf", null, false, listOf(session(1, true), session(2, true), session(3, false), session(4, false), session(5, false)))
        assertEquals(3, initialDayPage(days, week, requestedDay = 4))
        assertEquals(2, initialDayPage(days, week, requestedDay = -1))
        assertEquals(2, initialDayPage(days, week, requestedDay = 99))
        assertEquals(0, initialDayPage(days, week.copy(sessions = week.sessions.map { it.copy(finished = true) }), requestedDay = -1))
    }
}
