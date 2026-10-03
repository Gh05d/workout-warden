package com.workoutwarden.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * App-wide colour tokens, ported 1:1 from the RN app's theme.ts (tag rn-final). The visual
 * language is "Tactical Logbook": dark surfaces, bright orange accents, sharp
 * corners, off-white paper. Use these instead of hex literals in composables.
 */
object WardenColors {
    val primary = Color(0xFFFF9800) // orange — active / progress / highlight
    val primaryDeep = Color(0xFFE68A00) // pressed-state orange
    val secondary = Color(0xFF4CAF50) // green — completion / success

    val ink = Color(0xFF111111) // dark surface backgrounds (cards, tab bar)
    val inkSoft = Color(0xFF1F1F22) // slightly raised dark surface
    val paper = Color(0xFFFFFFFF) // pure white inputs, modal sheets
    val cream = Color(0xFFFAFAF7) // off-white app background
    val rule = Color(0xFFE5E5E5) // hairline borders
    val muted = Color(0xFF666666) // secondary body text
    val faint = Color(0xFF999999) // tertiary text / placeholders
    val ghost = Color(0xFFBBBBBB) // placeholder text in inputs

    val warn = Color(0xFFF57C00)
    val warnBg = Color(0xFFFFF3E0)
    val hintAccent = Color(0xFFFFC080)
    /** Kotlin-only (not in theme.ts, so not in byName): expired timer digits, RN InlineTimer digitsExpired. */
    val alarm = Color(0xFFFF5252)

    val byName: Map<String, Color> = mapOf(
        "primary" to primary, "primaryDeep" to primaryDeep, "secondary" to secondary,
        "ink" to ink, "inkSoft" to inkSoft, "paper" to paper, "cream" to cream,
        "rule" to rule, "muted" to muted, "faint" to faint, "ghost" to ghost,
        "warn" to warn, "warnBg" to warnBg, "hintAccent" to hintAccent,
    )
}
