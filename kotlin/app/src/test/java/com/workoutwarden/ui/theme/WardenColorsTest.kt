package com.workoutwarden.ui.theme

import androidx.compose.ui.graphics.Color
import com.workoutwarden.ui.components.TacticalVariant
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class WardenColorsTest {
    // Unit tests run with the module dir (kotlin/app) as working directory.
    private val themeTs = File("../../src/common/theme.ts")

    @Test
    fun `every theme_ts token exists with the same hex`() {
        // Sync guard while the RN app is the reference; skipped after the
        // Phase 6 cutover deletes src/.
        assumeTrue("RN theme.ts gone (post-cutover)", themeTs.exists())
        val tokens = Regex("""(\w+): '#([0-9A-Fa-f]{6})'""")
            .findAll(themeTs.readText())
            .associate { it.groupValues[1] to Color(0xFF000000 or it.groupValues[2].toLong(16)) }
        assertEquals(14, tokens.size)
        assertEquals(tokens.keys, WardenColors.byName.keys)
        tokens.forEach { (name, color) -> assertEquals(name, color, WardenColors.byName[name]) }
    }

    @Test
    fun `tactical variants match the RN button`() {
        assertEquals(WardenColors.primary, TacticalVariant.Primary.bg)
        assertEquals(WardenColors.ink, TacticalVariant.Dark.bg)
        assertEquals(WardenColors.secondary, TacticalVariant.Green.bg)
        assertEquals(Color.Transparent, TacticalVariant.Outline.bg)
        assertEquals(WardenColors.primary, TacticalVariant.Outline.fg)
        listOf(TacticalVariant.Primary, TacticalVariant.Dark, TacticalVariant.Green)
            .forEach { assertEquals(Color.White, it.fg) }
    }
}
