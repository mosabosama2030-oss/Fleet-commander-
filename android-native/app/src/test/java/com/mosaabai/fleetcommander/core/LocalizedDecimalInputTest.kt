package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalizedDecimalInputTest {
    @Test
    fun parsesArabicIndicDigitsAndArabicSeparators() {
        assertEquals(1234.5, LocalizedDecimalInput.parse("١٬٢٣٤٫٥")!!, 0.0001)
        assertEquals(0.75, LocalizedDecimalInput.parse("۰٫۷۵")!!, 0.0001)
        assertEquals(123.45, LocalizedDecimalInput.parse("١٢٣٫٤٥")!!, 0.0001)
    }

    @Test
    fun distinguishesThousandsFromDecimalCommas() {
        assertEquals(1200.0, LocalizedDecimalInput.parse("1,200")!!, 0.0001)
        assertEquals(17.5, LocalizedDecimalInput.parse("17,5")!!, 0.0001)
        assertEquals(1234.56, LocalizedDecimalInput.parse("1,234.56")!!, 0.0001)
        assertEquals(1234567.0, LocalizedDecimalInput.parse("1,234,567")!!, 0.0001)
    }

    @Test
    fun rejectsAmbiguousOrMalformedSeparators() {
        assertNull(LocalizedDecimalInput.parse("1,23,4"))
        assertNull(LocalizedDecimalInput.parse("1.2.3"))
        assertNull(LocalizedDecimalInput.parse("1.234,56"))
        assertNull(LocalizedDecimalInput.parse("1,2345"))
        assertNull(LocalizedDecimalInput.parse(""))
    }

    @Test
    fun rejectsNonFiniteNumbers() {
        assertNull(LocalizedDecimalInput.parse("NaN"))
        assertNull(LocalizedDecimalInput.parse("Infinity"))
    }
}
