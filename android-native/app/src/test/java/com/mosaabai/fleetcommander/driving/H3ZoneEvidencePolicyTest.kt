package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class H3ZoneEvidencePolicyTest {
    private fun sample(id: String, cell: String, net: Double, minutes: Double, km: Double) =
        ZoneOperatingSample(
            id = id,
            zoneId = cell,
            observedAtEpochMillis = 1_000L,
            recordedAtEpochMillis = 1_000L,
            actualNetEgp = net,
            operatingMinutes = minutes,
            operatingKilometers = km,
        )

    @Test
    fun computesMedianHourlyAndDistanceNet() {
        val cell = "8828308281fffff"
        val result = H3ZoneEvidencePolicy.summarizeByCell(
            listOf(
                sample("00000000-0000-0000-0000-000000000001", cell, 120.0, 60.0, 10.0),
                sample("00000000-0000-0000-0000-000000000002", cell, 180.0, 120.0, 10.0),
            ),
        )
        assertEquals(2, result[cell]?.sampleCount)
        assertEquals(105.0, result[cell]?.medianNetPerHourEgp ?: Double.NaN, 0.001)
        assertEquals(15.0, result[cell]?.medianNetPerKmEgp ?: Double.NaN, 0.001)
    }

    @Test
    fun preservesNegativeNetAsLossEvidence() {
        val cell = "8828308281fffff"
        val result = H3ZoneEvidencePolicy.summarizeByCell(
            listOf(sample("00000000-0000-0000-0000-000000000003", cell, -60.0, 60.0, 10.0)),
        )
        assertEquals(-60.0, result[cell]?.medianNetPerHourEgp ?: Double.NaN, 0.001)
        assertEquals(-6.0, result[cell]?.medianNetPerKmEgp ?: Double.NaN, 0.001)
    }

    @Test
    fun ignoresNamedZonesAndDoesNotCreateMissingEvidence() {
        val result = H3ZoneEvidencePolicy.summarizeByCell(
            listOf(sample("00000000-0000-0000-0000-000000000004", "Nasr_City", 250.0, 60.0, 10.0)),
        )
        assertTrue(result.isEmpty())
        assertNull(result["8828308281fffff"])
        assertFalse(H3ZoneCellAdapter.isCellAddress("Nasr_City"))
    }

    @Test
    fun keepsEachCellIndependentAndRetainsActualZero() {
        val first = "8828308281fffff"
        val second = "8828308283fffff"
        val result = H3ZoneEvidencePolicy.summarizeByCell(
            listOf(
                sample("00000000-0000-0000-0000-000000000005", first, 100.0, 60.0, 10.0),
                sample("00000000-0000-0000-0000-000000000006", second, 0.0, 60.0, 10.0),
            ),
        )
        assertEquals(1, result[first]?.sampleCount)
        assertEquals(1, result[second]?.sampleCount)
        assertEquals(0.0, result[second]?.medianNetPerHourEgp ?: Double.NaN, 0.001)
    }
}
