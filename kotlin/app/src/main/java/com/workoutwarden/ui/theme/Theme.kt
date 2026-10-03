package com.workoutwarden.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Square corners everywhere — Tactical Logbook has no rounded cards. */
val Square = RoundedCornerShape(0.dp)

private val WardenColorScheme = lightColorScheme(
    primary = WardenColors.primary,
    onPrimary = Color.White,
    secondary = WardenColors.secondary,
    onSecondary = Color.White,
    background = WardenColors.cream,
    onBackground = WardenColors.ink,
    surface = WardenColors.paper,
    onSurface = WardenColors.ink,
    outline = WardenColors.rule,
    error = WardenColors.warn,
)

@Composable
fun WardenTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WardenColorScheme,
        shapes = Shapes(
            extraSmall = Square, small = Square, medium = Square,
            large = Square, extraLarge = Square,
        ),
        content = content,
    )
}
