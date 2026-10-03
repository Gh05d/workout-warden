package com.workoutwarden.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityLogTest {
    @Test
    fun `splitNotes returns empty for null`() = assertEquals(emptyList<String>(), splitNotes(null))

    @Test
    fun `splitNotes splits newline-joined entries`() {
        assertEquals(
            listOf("Ultra High Tide", "super leer", "Strong Current"),
            splitNotes("Ultra High Tide\nsuper leer\nStrong Current"),
        )
        assertEquals(listOf("Pretty tired at the end"), splitNotes("Pretty tired at the end"))
    }

    @Test
    fun `joinNotes trims and drops empties`() {
        assertEquals("No skills\nFeet bleeding", joinNotes(listOf(" No skills ", "", "Feet bleeding")))
        assertNull(joinNotes(emptyList()))
        assertNull(joinNotes(listOf("", "   ")))
    }

    @Test
    fun `normalizeLegacyNote strips dash bullets`() {
        assertEquals(
            "Tons of people\nlongboard\nmaybe 4 waves surfed",
            normalizeLegacyNote("- Tons of people\n- longboard\n- maybe 4 waves surfed"),
        )
    }

    @Test
    fun `normalizeLegacyNote leaves plain notes and dash-without-space alone`() {
        assertEquals(
            "With indo boys and one tourist before. Easy",
            normalizeLegacyNote("With indo boys and one tourist before. Easy"),
        )
        assertEquals("-5 degrees this morning", normalizeLegacyNote("-5 degrees this morning"))
    }

    @Test
    fun `normalizeLegacyNote handles en-dash bullets, CRLF and blank lines`() {
        assertEquals("one\ntwo", normalizeLegacyNote("– one\n\n- two"))
        assertEquals("one\ntwo", normalizeLegacyNote("- one\r\n- two"))
    }

    @Test
    fun `ratingEmoji maps 1 to 5 and rejects the rest`() {
        assertEquals(5, RATING_EMOJIS.size)
        assertEquals(RATING_EMOJIS[0], ratingEmoji(1))
        assertEquals(RATING_EMOJIS[4], ratingEmoji(5))
        assertNull(ratingEmoji(null))
        assertNull(ratingEmoji(0))
        assertNull(ratingEmoji(6))
    }
}
