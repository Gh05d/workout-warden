package com.workoutwarden.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSchemeTest {
    /** Every Color-valued role of ColorScheme via reflection (value class → long getter),
     * so a role added by a future Material release can't slip through as baseline purple. */
    private fun roles(scheme: ColorScheme): Map<String, Color> =
        ColorScheme::class.java.methods
            .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == java.lang.Long.TYPE }
            .associate { it.name.removePrefix("get").substringBefore('-') to Color((it.invoke(scheme) as Long).toULong()) }

    @Test
    fun `every Material role is a Warden token`() {
        val allowed = WardenColors.byName.values.toSet() + setOf(Color.White, Color.Black, Color.Transparent)
        val r = roles(WardenColorScheme)
        assertTrue("reflection found only ${r.size} roles", r.size >= 30)
        val off = r.filterValues { it !in allowed }
        assertTrue("roles left on Material defaults: ${off.keys}", off.isEmpty())
    }
}
