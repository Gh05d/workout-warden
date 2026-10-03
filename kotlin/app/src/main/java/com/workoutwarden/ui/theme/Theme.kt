package com.workoutwarden.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/** Square corners everywhere — Tactical Logbook has no rounded cards. */
val Square = RoundedCornerShape(0.dp)

/** Tabular figures for numbers that change in place (counts, dates, kcal). Text() has no
 * fontFeatureSettings parameter — pass this as its style. */
val TabularNums = TextStyle(fontFeatureSettings = "tnum")

/** Every role mapped to a Warden token — sheets, text fields, switches and dialogs must
 * never fall back to Material's baseline lavender (spec: "Material 3 only where it can be
 * fully recolored"). ColorSchemeTest guards this by reflection. */
internal val WardenColorScheme = lightColorScheme(
    primary = WardenColors.primary,
    onPrimary = Color.White,
    primaryContainer = WardenColors.warnBg,
    onPrimaryContainer = WardenColors.ink,
    inversePrimary = WardenColors.hintAccent,
    secondary = WardenColors.secondary,
    onSecondary = Color.White,
    secondaryContainer = WardenColors.cream,
    onSecondaryContainer = WardenColors.ink,
    tertiary = WardenColors.primaryDeep,
    onTertiary = Color.White,
    tertiaryContainer = WardenColors.warnBg,
    onTertiaryContainer = WardenColors.ink,
    background = WardenColors.cream,
    onBackground = WardenColors.ink,
    surface = WardenColors.paper,
    onSurface = WardenColors.ink,
    surfaceVariant = WardenColors.cream,
    onSurfaceVariant = WardenColors.muted,
    surfaceTint = Color.Transparent,
    inverseSurface = WardenColors.ink,
    inverseOnSurface = WardenColors.paper,
    error = WardenColors.warn,
    onError = Color.White,
    errorContainer = WardenColors.warnBg,
    onErrorContainer = WardenColors.warn,
    outline = WardenColors.rule,
    outlineVariant = WardenColors.rule,
    scrim = Color.Black,
    surfaceBright = WardenColors.paper,
    surfaceDim = WardenColors.cream,
    surfaceContainer = WardenColors.paper,
    surfaceContainerHigh = WardenColors.paper,
    surfaceContainerHighest = WardenColors.cream,
    surfaceContainerLow = WardenColors.cream,
    surfaceContainerLowest = WardenColors.paper,
    primaryFixed = WardenColors.warnBg,
    primaryFixedDim = WardenColors.hintAccent,
    onPrimaryFixed = WardenColors.ink,
    onPrimaryFixedVariant = WardenColors.ink,
    secondaryFixed = WardenColors.cream,
    secondaryFixedDim = WardenColors.rule,
    onSecondaryFixed = WardenColors.ink,
    onSecondaryFixedVariant = WardenColors.ink,
    tertiaryFixed = WardenColors.warnBg,
    tertiaryFixedDim = WardenColors.hintAccent,
    onTertiaryFixed = WardenColors.ink,
    onTertiaryFixedVariant = WardenColors.ink,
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
