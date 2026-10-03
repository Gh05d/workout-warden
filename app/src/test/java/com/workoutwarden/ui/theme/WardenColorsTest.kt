package com.workoutwarden.ui.theme

import androidx.compose.ui.graphics.Color
import com.workoutwarden.ui.components.TacticalVariant
import org.junit.Assert.assertEquals
import org.junit.Test

class WardenColorsTest {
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
