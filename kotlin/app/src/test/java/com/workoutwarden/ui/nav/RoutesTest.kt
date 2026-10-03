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
}
