package com.workoutwarden.domain

// Typed text → number for the set, duration and distance fields. Invalid input stays on
// screen and is never written; empty means "cleared" (NULL), never 0.

sealed interface Parsed<out T> {
    data class Valid<out T>(val value: T?) : Parsed<T>

    data object Invalid : Parsed<Nothing>
}

fun parseWholeNumber(text: String, maxDigits: Int = 4): Parsed<Int> {
    val t = text.trim()
    if (t.isEmpty()) return Parsed.Valid(null)
    return if (Regex("^\\d{1,$maxDigits}$").matches(t)) Parsed.Valid(t.toInt()) else Parsed.Invalid
}

/** Comma or dot as decimal separator (German keyboards); "82." is 82 while typing. */
fun parseDecimal(text: String, maxDecimals: Int = 2): Parsed<Double> {
    val t = text.trim()
    if (t.isEmpty()) return Parsed.Valid(null)
    if (!Regex("^\\d{1,4}([.,]\\d{0,$maxDecimals})?$").matches(t)) return Parsed.Invalid
    return Parsed.Valid(t.replace(',', '.').toDouble())
}

/** 82.0 → "82", 82.5 → "82.5" — how stored numbers go back into a text field. */
fun plainNumber(d: Double): String = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
