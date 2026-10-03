package com.workoutwarden.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberInputTest {
    @Test
    fun `whole numbers`() {
        assertEquals(Parsed.Valid(12), parseWholeNumber("12"))
        assertEquals(Parsed.Valid(12), parseWholeNumber(" 12 "))
        assertEquals(Parsed.Valid<Int>(null), parseWholeNumber(""))
        assertEquals(Parsed.Invalid, parseWholeNumber("1.5"))
        assertEquals(Parsed.Invalid, parseWholeNumber("abc"))
        assertEquals(Parsed.Invalid, parseWholeNumber("-3"))
        assertEquals(Parsed.Invalid, parseWholeNumber("12345"))
        assertEquals(Parsed.Valid(12345), parseWholeNumber("12345", maxDigits = 5))
    }

    @Test
    fun `decimals take a comma or a dot`() {
        assertEquals(Parsed.Valid(82.5), parseDecimal("82,5"))
        assertEquals(Parsed.Valid(82.5), parseDecimal("82.5"))
        assertEquals(Parsed.Valid(82.0), parseDecimal("82."))
        assertEquals(Parsed.Valid(82.0), parseDecimal("82"))
        assertEquals(Parsed.Valid<Double>(null), parseDecimal("  "))
        assertEquals(Parsed.Invalid, parseDecimal("1.2.3"))
        assertEquals(Parsed.Invalid, parseDecimal(",5"))
        assertEquals(Parsed.Invalid, parseDecimal("82,555"))
        assertEquals(Parsed.Invalid, parseDecimal("82kg"))
    }

    @Test
    fun `plain numbers drop a trailing zero fraction`() {
        assertEquals("82", plainNumber(82.0))
        assertEquals("82.5", plainNumber(82.5))
        assertEquals("0.1", plainNumber(0.1))
    }
}
