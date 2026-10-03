package com.workoutwarden.celebration

import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.Font
import java.io.File

/** The bundled Dela Gothic One subset covers every SFX glyph. Android falls back to another
 * font silently for a missing one, so only this test notices. Re-subset with
 * kotlin/scripts/subset-sfx-font.py when a word gets new glyphs. */
class SfxFontTest {
    private val font = Font.createFont(Font.TRUETYPE_FONT, File("src/main/res/font/dela_gothic_one_celebration.ttf"))

    @Test
    fun `every SFX word and the banner render in the subset font`() {
        val text = WORDS.values.flatten().joinToString("") + BANNER_WORD + BANNER_SUB + SFX_GLYPHS
        val missing = text.toSet().filterNot { font.canDisplay(it) }
        assertEquals(emptyList<Char>(), missing)
    }
}
