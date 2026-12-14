package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoarseZoneCellTest {
    @Test
    fun nearbyCairoCoordinatesMapToStableCoarseCell() {
        val first = CoarseZoneCell.fromCoordinates(30.0444, 31.2357)
        val nearby = CoarseZoneCell.fromCoordinates(30.0448, 31.2360)
        val distant = CoarseZoneCell.fromCoordinates(30.0550, 31.2500)
        assertEquals(first, nearby)
        assertNotEquals(first, distant)
        assertTrue(first.startsWith("grid01:v1:"))
    }

    @Test
    fun invalidCoordinatesAreRejected() {
        assertTrue(runCatching { CoarseZoneCell.fromCoordinates(91.0, 31.0) }.isFailure)
        assertTrue(runCatching { CoarseZoneCell.fromCoordinates(30.0, 181.0) }.isFailure)
        assertTrue(runCatching { CoarseZoneCell.fromCoordinates(Double.NaN, 31.0) }.isFailure)
    }
}
