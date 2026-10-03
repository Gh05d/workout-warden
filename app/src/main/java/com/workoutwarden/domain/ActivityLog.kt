package com.workoutwarden.domain

// Notes are stored newline-joined in activity_sessions.note with no bullet
// prefixes — the renderer adds the bullets. Ported from activityLog.ts.

/** 1..5 scale, worst → best. Index = rating - 1. */
val RATING_EMOJIS: List<String> = listOf("😖", "😕", "😐", "🙂", "🤩")

/** One stored note → list of entries. NULL means no notes. */
fun splitNotes(note: String?): List<String> = note?.split("\n") ?: emptyList()

/** Entry list → stored form: trimmed, empties dropped, newline-joined. */
fun joinNotes(notes: List<String>): String? =
    notes.map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.isNotEmpty() }?.joinToString("\n")

// A bullet is a dash FOLLOWED BY whitespace — "-5 degrees" stays untouched.
private val LEGACY_BULLET = Regex("^\\s*[-–—]\\s+")

/** One-shot migration for notes hand-written as "- item" lines in the old multiline
 * field: strip the bullets, drop blank lines. Plain notes pass through unchanged. */
fun normalizeLegacyNote(note: String): String =
    note.split(Regex("\r?\n"))
        .map { it.replaceFirst(LEGACY_BULLET, "").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")

fun ratingEmoji(rating: Int?): String? = rating?.let { RATING_EMOJIS.getOrNull(it - 1) }
