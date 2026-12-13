package com.workoutwarden.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaloriesTest {
    private val male = UserProfile(weightKg = 80.0, heightCm = 180.0, birthYear = 1990, sex = Sex.Male, sessionMinutes = 60)
    private val female = UserProfile(weightKg = 60.0, heightCm = 165.0, birthYear = 1992, sex = Sex.Female, sessionMinutes = 60)

    @Test
    fun `bmr male 80kg 180cm age 36`() {
        // 88.362 + 13.397*80 + 4.799*180 - 5.677*36
        assertEquals(1819.57, bmrKcalPerDay(male, 2026), 0.005)
    }

    @Test
    fun `bmr female 60kg 165cm age 34`() {
        // 447.593 + 9.247*60 + 3.098*165 - 4.330*34
        assertEquals(1366.36, bmrKcalPerDay(female, 2026), 0.005)
    }

    @Test
    fun `MET 4 for 90 min male is 455`() {
        // 4.0 * (1819.57/24) * 1.5 = 454.89…
        assertEquals(455, estimateKcal(4.0, 90, male, 2026))
    }

    @Test
    fun `MET 5 for 60 min female is 285`() {
        assertEquals(285, estimateKcal(5.0, 60, female, 2026))
    }

    @Test
    fun `null without a profile`() {
        assertNull(estimateKcal(4.0, 90, null, 2026))
    }

    @Test
    fun `null without a duration`() {
        assertNull(estimateKcal(4.0, null, male, 2026))
        assertNull(estimateKcal(4.0, 0, male, 2026))
    }

    @Test
    fun `null for an implausible profile that drives BMR negative`() {
        val nonsense = UserProfile(weightKg = 1.0, heightCm = 1.0, birthYear = 1900, sex = Sex.Male, sessionMinutes = 60)
        assertNull(estimateKcal(4.0, 60, nonsense, 2026))
    }

    @Test
    fun `MET table has the four activities and a fallback`() {
        assertEquals(mapOf("surf" to 4.0, "altinha" to 5.0, "run" to 8.0, "climb" to 7.5, "snowboard" to 5.3), ACTIVITY_MET)
        assertEquals(DEFAULT_ACTIVITY_MET, activityMet("spikeball"), 0.0)
        assertEquals(4.0, activityMet("surf"), 0.0)
        assertTrue(STRENGTH_MET > 0)
    }

    @Test
    fun `formatKcal renders small totals verbatim and compacts from 10k`() {
        assertEquals("455", formatKcal(455))
        assertEquals("9999", formatKcal(9999))
        assertEquals("123.5K", formatKcal(123456))
        assertEquals("10.0K", formatKcal(10000))
    }

    @Test
    fun `sex keys round-trip`() {
        assertEquals(Sex.Male, Sex.fromKey("male"))
        assertEquals(Sex.Female, Sex.fromKey("female"))
        assertNull(Sex.fromKey("other"))
        assertNull(Sex.fromKey(null))
    }
}
