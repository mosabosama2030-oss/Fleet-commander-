package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShiftProtocolInputTest {
    @Test fun money() {
        assertEquals(12_550L, ShiftProtocolInput.piasters("125.5"))
        assertEquals(12_550L, ShiftProtocolInput.piasters("١٢٥٫٥٠"))
        assertEquals(29L, ShiftProtocolInput.piasters("0.29"))
        assertEquals(0L, ShiftProtocolInput.piasters("0"))
    }

    @Test fun badMoneyIsNull() =
        listOf("", "abc", "-5", "1.005", "1e20").forEach { assertNull(it, ShiftProtocolInput.piasters(it)) }

    @Test fun odometer() {
        assertEquals(152_300L, ShiftProtocolInput.odometerKm("152,300"))
        listOf("", "-1", "10.5", "1e20").forEach { assertNull(it, ShiftProtocolInput.odometerKm(it)) }
    }
}
