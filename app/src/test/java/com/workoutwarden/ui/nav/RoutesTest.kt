package com.workoutwarden.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class RoutesTest {
    @Test
    fun `five tabs in the RN order with their titles`() {
        assertEquals(listOf("Home", "Weeks", "Activities", "Sessions", "Statistics"), Tab.entries.map { it.title })
    }

    @Test
    fun `sessions route carries optional week and day`() {
        assertEquals("sessions", Routes.sessions())
        assertEquals("sessions?weekId=3&dayIndex=2", Routes.sessions(3, 2))
        assertEquals("sessions?dayIndex=2", Routes.sessions(dayIndex = 2))
    }

    @Test
    fun `session detail route is week and day`() {
        assertEquals("session/7/4", Routes.sessionDetail(7, 4))
    }

    @Test
    fun `titles resolve for tabs, patterns and the detail screen`() {
        assertEquals("Home", Routes.titleFor("home"))
        assertEquals("Sessions", Routes.titleFor(Routes.SESSIONS_PATTERN))
        assertEquals("Session", Routes.titleFor(Routes.SESSION_DETAIL_PATTERN))
        assertEquals("Workout Warden", Routes.titleFor(null))
    }

    @Test
    fun `every route highlights its tab, the session detail belongs to Weeks`() {
        assertEquals(Tab.HOME, Routes.tabFor("home"))
        assertEquals(Tab.SESSIONS, Routes.tabFor(Routes.SESSIONS_PATTERN))
        assertEquals(Tab.WEEKS, Routes.tabFor(Routes.SESSION_DETAIL_PATTERN))
        assertEquals(null, Routes.tabFor(null))
    }

    @Test
    fun `statistics detail routes stay on the statistics tab`() {
        assertEquals("statistics/exercise/bench-press", Routes.statsExercise("bench-press"))
        assertEquals("statistics/activity/run", Routes.statsActivity("run"))
        for (r in listOf(Routes.STATS_EXERCISE_PATTERN, Routes.STATS_ACTIVITY_PATTERN, Routes.STATS_RECORDS)) assertEquals(Tab.STATISTICS, Routes.tabFor(r))
        assertEquals("Exercise", Routes.titleFor(Routes.STATS_EXERCISE_PATTERN))
        assertEquals("Activity", Routes.titleFor(Routes.STATS_ACTIVITY_PATTERN))
        assertEquals("Records", Routes.titleFor(Routes.STATS_RECORDS))
    }
}
