package com.mosaabai.fleetcommander.driving

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZoneIdentifierPolicyTest {
    private val validH3Cell = "8" + "a".repeat(14)

    @Test
    fun explicitDriverZoneLabelTakesPrecedenceOverGpsCell() {
        assertEquals(
            "nasr-city",
            ZoneIdentifierPolicy.resolve("  nasr-city  ", validH3Cell),
        )
    }

    @Test
    fun blankManualLabelFallsBackToCurrentValidH3Cell() {
        assertEquals(validH3Cell, ZoneIdentifierPolicy.resolve("   ", validH3Cell))
        assertEquals(validH3Cell, ZoneIdentifierPolicy.resolve(null, validH3Cell))
    }

    @Test
    fun malformedGpsCellCannotBecomeAnOperatingZoneId() {
        assertNull(ZoneIdentifierPolicy.resolve("", "not-an-h3-cell"))
        assertNull(ZoneIdentifierPolicy.resolve(null, "8" + "g".repeat(14)))
    }

    @Test
    fun missingManualAndGpsIdentifiersRemainUnknown() {
        assertNull(ZoneIdentifierPolicy.resolve(null, null))
        assertNull(ZoneIdentifierPolicy.resolve("   ", null))
    }
}
