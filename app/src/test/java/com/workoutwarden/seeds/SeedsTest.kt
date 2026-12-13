package com.workoutwarden.seeds

import com.workoutwarden.domain.ACTIVITY_MET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedsTest {
    @Test
    fun `the shipped bundle validates`() = validateSeed(SeedBundle.DEFAULT)

    @Test
    fun `surf plan has five days, Mon and Fri share a template`() {
        val surf = PLANS.single { it.slug == "surf" }
        assertEquals(5, surf.days.size)
        val mon = surf.days.single { it.weekdayLabel == "Mon" }
        val fri = surf.days.single { it.weekdayLabel == "Fri" }
        assertEquals(mon.sessionTemplateSlug, fri.sessionTemplateSlug)
    }

    @Test
    fun `plans are surf, surf-2, strength, foundation in that order`() =
        assertEquals(listOf("surf", "surf-2", "strength", "foundation"), PLANS.map { it.slug })

    @Test
    fun `activities are surf, altinha, run, climb, snowboard with distinct legend names`() {
        assertEquals(
            listOf(
                ActivitySeed("surf", "Surfing"),
                ActivitySeed("altinha", "Altinha"),
                ActivitySeed("run", "Running"),
                ActivitySeed("climb", "Climbing"),
                ActivitySeed("snowboard", "Snowboarding"),
            ),
            ACTIVITIES,
        )
        // Activity names share legend space with plan names ("Surf", "Surf 2.0", "Strength").
        val planNames = PLANS.map { it.name }.toSet()
        assertTrue(ACTIVITIES.none { it.name in planNames })
    }

    @Test
    fun `every activity has a MET value`() {
        for (a in ACTIVITIES) assertTrue("MET for ${a.slug}", (ACTIVITY_MET[a.slug] ?: 0.0) > 0)
    }

    @Test
    fun `seed revision stays at 3`() = assertEquals(3, SEED_REVISION)
}
