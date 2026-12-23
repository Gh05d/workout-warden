package com.workoutwarden.ui.activities

import com.workoutwarden.data.ActivitySession
import com.workoutwarden.data.Drill
import com.workoutwarden.data.DrillSide
import com.workoutwarden.data.DrillUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrillModelsTest {
    private val form = ActivityForm(2, "2026-12-23")
    private val chest = Drill("Chest stall", DrillSide.BOTH, DrillUnit.REPS, 10)

    private fun session(id: Long, vararg drills: Drill) =
        ActivitySession(id, 2, "altinha", "Altinha", "2026-12-2$id", 60, null, null, null, null, null, null, drills.toList())

    @Test
    fun `both routines start with the warm-up, then the weak right foot, and save as they are`() {
        assertEquals(listOf("OUTDOOR", "INDOOR SOFTBALL"), ALTINHA_ROUTINES.map { it.label })
        for (r in ALTINHA_ROUTINES) {
            assertEquals("Warm-up", r.drills[0].name)
            assertEquals(DrillSide.RIGHT, r.drills[1].side)
            assertTrue(form.copy(drills = r.drills).check(runSelected = false, altinhaSelected = true).ok)
        }
    }

    @Test
    fun `the set is drilled on its own before the combo`() {
        for (r in ALTINHA_ROUTINES) {
            val names = r.drills.map { it.name }
            assertTrue(names.indexOf("Set to hip height, catch") in 0 until names.indexOf("Hop the world"))
        }
    }

    @Test
    fun `nothing indoors goes over the head`() {
        assertTrue(ALTINHA_ROUTINES[0].drills.any { it.name == "Over the head" })
        assertFalse(ALTINHA_ROUTINES[1].drills.any { it.name == "Over the head" })
    }

    @Test
    fun `drills are trimmed, blank rows dropped and other activities save none`() {
        val f = form.copy(drills = listOf(DrillForm(" Chest stall ", amount = "10"), DrillForm()))
        assertEquals(listOf(chest), f.toDraft(runSelected = false, altinhaSelected = true)!!.drills)
        assertTrue(f.toDraft(runSelected = false, altinhaSelected = false)!!.drills.isEmpty())
    }

    @Test
    fun `a drill without an amount is valid, garbage, zero or a missing name is not`() {
        fun ok(d: DrillForm) = form.copy(drills = listOf(d)).check(runSelected = false, altinhaSelected = true).ok
        assertTrue(ok(DrillForm("Chest stall")))
        assertFalse(ok(DrillForm("Chest stall", amount = "abc")))
        assertFalse(ok(DrillForm("Chest stall", amount = "0")))
        assertFalse(ok(DrillForm("", amount = "5")))
        val bad = form.copy(drills = listOf(DrillForm("x", amount = "abc")))
        assertNull(bad.toDraft(runSelected = false, altinhaSelected = true))
        assertTrue(bad.check(runSelected = false, altinhaSelected = false).ok) // hidden rows never block
    }

    @Test
    fun `editing brings the drills back into the form`() {
        assertEquals(listOf(DrillForm("Chest stall", DrillSide.BOTH, DrillUnit.REPS, "10")), ActivityForm.edit(session(1, chest)).drills)
    }

    @Test
    fun `last time is the newest other entry that has drills`() {
        val older = Drill("Warm-up", DrillSide.BOTH, DrillUnit.SONGS, null)
        val sessions = listOf(session(3), session(2, chest), session(1, older)) // newest first
        assertEquals(listOf(DrillForm("Chest stall", amount = "10")), lastDrills(sessions, editingId = null))
        assertEquals(listOf(DrillForm("Warm-up", unit = DrillUnit.SONGS)), lastDrills(sessions, editingId = 2))
        assertTrue(lastDrills(listOf(session(3)), editingId = null).isEmpty())
    }

    @Test
    fun `suggestions list own drills first, then the routine's, each once`() {
        val own = Drill("Neck stall", DrillSide.BOTH, DrillUnit.REPS, 3)
        val names = drillSuggestions(listOf(session(2, own, chest.copy(name = "chest STALL")), session(1, own)))
        assertEquals(
            listOf(
                "Neck stall", "chest STALL", "Warm-up", "Juggling & technique", "Set to hip height, catch", "Hop the world",
                "Hop the world + 3 touches", "Over the head", "All tricks", "Alternating feet", "Foot stall", "Thigh stall",
            ),
            names,
        )
    }

    @Test
    fun `the summary names side and amount`() {
        assertEquals(
            "Warm-up · All tricks L 1 song · Juggling R 2 songs · Chest stall 10 reps · Neck stall 5 min",
            drillSummary(
                listOf(
                    Drill("Warm-up", DrillSide.BOTH, DrillUnit.SONGS, null),
                    Drill("All tricks", DrillSide.LEFT, DrillUnit.SONGS, 1),
                    Drill("Juggling", DrillSide.RIGHT, DrillUnit.SONGS, 2),
                    chest,
                    Drill("Neck stall", DrillSide.BOTH, DrillUnit.MINUTES, 5),
                ),
            ),
        )
    }
}
