package com.workoutwarden.celebration

import com.workoutwarden.celebration.characters.CHARACTERS
import com.workoutwarden.celebration.characters.NAMI_CLOSE
import com.workoutwarden.celebration.characters.flyOff
import com.workoutwarden.domain.activityColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterInvariantsTest {
    private val all = CHARACTERS.map { (id, def) -> id.name to def } + ("NAMI_CLOSE" to NAMI_CLOSE)
    private val sampleT = listOf(0.0, 200.0, DayShow.P2 - 1, DayShow.P2, 1600.0, 2016.0, DayShow.HOLD, DayShow.DURATION)
    private val sampleClock = listOf(0.0, 777.0, 123456.0)

    private fun walk(layers: List<Layer>, visit: (Layer) -> Unit) {
        for (l in layers) {
            visit(l)
            walk(l.children, visit)
        }
    }

    @Test
    fun `every crew member is registered`() = assertEquals(CharacterId.entries.toSet(), CHARACTERS.keys)

    @Test
    fun `an activity character stands on its activity colour`() {
        for ((slug, id) in ACTIVITY_CHARACTER) assertEquals(slug, activityColor(slug).bg, CHARACTERS.getValue(id).bg.color)
    }

    @Test
    fun `only well-formed SVG paths`() {
        for ((name, def) in all) {
            walk(def.back + def.body + def.front) { l ->
                for (s in l.shapes) {
                    assertTrue("$name ${s.d}", s.d.startsWith("M"))
                    assertFalse("$name ${s.d}", Regex("NaN|Infinity").containsMatchIn(s.d))
                }
                l.clip?.let { assertTrue(name, it.startsWith("M")) }
            }
        }
    }

    @Test
    fun `animates to finite numbers at every sample time`() {
        for ((name, def) in all) {
            walk(def.back + def.body + def.front) { l ->
                val anim = l.anim ?: return@walk
                for (t in sampleT) for (c in sampleClock) {
                    val s = anim(t, c)
                    for (v in listOf(s.opacity, s.tx, s.ty, s.rot, s.sx, s.sy, s.ox, s.oy)) assertTrue("$name t=$t c=$c", v.isFinite())
                }
            }
        }
    }

    @Test
    fun `SFX settled by DayShow HOLD (the finale freezes there)`() {
        for ((name, def) in all) assertTrue(name, def.sfx.t0 + 256 <= DayShow.HOLD)
    }

    @Test
    fun `every character has a body to outline`() {
        for ((name, def) in all) assertTrue(name, def.body.isNotEmpty())
    }

    @Test
    fun `capi's yuzu stays put before phase 2 and is gone by HOLD`() {
        assertEquals(LayerState(), flyOff(120.0, 52.0)(DayShow.P2 - 1, 0.0))
        assertEquals(0.0, flyOff(120.0, 52.0)(DayShow.HOLD, 0.0).opacity, 0.0)
    }
}
