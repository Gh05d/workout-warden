package com.workoutwarden.celebration

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.characters.CAPI
import com.workoutwarden.celebration.characters.MOCHI
import com.workoutwarden.celebration.characters.NAMI
import com.workoutwarden.celebration.characters.NAMI_CLOSE
import com.workoutwarden.celebration.characters.TARO
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The Kotlin art against golden.json — golden.json is the frozen 1:1 oracle of the RN art (exporter deleted with the RN code at the 3.0.0 cutover).
 * Robolectric only for org.json. */
@RunWith(AndroidJUnit4::class)
class CelebrationGoldenTest {
    @Test
    fun `taro matches RN`() = assertCharacter("taro", TARO)

    @Test
    fun `mochi matches RN`() = assertCharacter("mochi", MOCHI)

    @Test
    fun `capi matches RN`() = assertCharacter("capi", CAPI)

    @Test
    fun `nami matches RN`() = assertCharacter("nami", NAMI)

    @Test
    fun `nami close-up matches RN`() = assertCharacter("namiClose", NAMI_CLOSE)

    @Test
    fun `finale page layers match RN`() =
        assertScene("finale", golden.getJSONObject("finale"), listOf("page" to listOf(PAGE_BG, DIM, FLASH, FLASH2), "confetti" to CONFETTI))

    @Test
    fun `finale banner and panel layout match RN`() {
        val f = golden.getJSONObject("finale")
        assertPathEquals("banner bar", f.getString("bannerBar"), BANNER_BAR)
        val panels = f.getJSONArray("panels")
        assertEquals(panels.length(), PANELS.size)
        PANELS.forEachIndexed { i, p ->
            val j = panels.getJSONObject(i)
            for ((k, v) in listOf("x" to p.x, "y" to p.y, "w" to p.w, "h" to p.h, "sc" to p.sc, "x0" to p.x0, "y0" to p.y0, "cx" to p.cx, "cy" to p.cy)) {
                assertEquals("panel $i $k", j.getDouble(k), v, 1e-9)
            }
            assertEquals("panel $i rot", j.getDouble("rot"), p.spec.rot, 1e-9)
            assertPathEquals("panel $i outline", j.getString("outline"), p.outline)
            assertPathEquals("panel $i dots", j.getString("dotsPath"), p.dotsPath)
        }
    }
}
