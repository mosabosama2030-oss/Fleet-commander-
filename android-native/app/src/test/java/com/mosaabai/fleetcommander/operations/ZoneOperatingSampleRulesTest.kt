package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ZoneOperatingSampleRulesTest {
    private fun sample() = ZoneOperatingSample(
        id = UUID.randomUUID().toString(),
        zoneId = "Nasr City",
        recordedAtEpochMillis = 1_800_000_000_000L,
        actualNetEgp = 120.0,
        operatingMinutes = 45.0,
        operatingKilometers = 12.0,
    )

    @Test
    fun acceptsTrimmedNamedZoneAndRealizedLoss() {
        val record = sample().copy(actualNetEgp = -15.0)
        ZoneOperatingSampleRules.validate(record)
        assertTrue(record.actualNetEgp < 0.0)
    }

    @Test
    fun rejectsBlankOrUntrimmedZoneLabels() {
        assertFalse(runCatching {
            ZoneOperatingSampleRules.validate(sample().copy(zoneId = " "))
        }.isSuccess)
        assertFalse(runCatching {
            ZoneOperatingSampleRules.validate(sample().copy(zoneId = " Nasr City"))
        }.isSuccess)
    }

    @Test
    fun appendRetainsZoneEvidenceAndRejectsDuplicatesOrSilentEviction() {
        val first = sample()
        val state = DriverOperationsRules.appendZoneOperatingSample(
            DriverOperationsState(),
            first,
        )
        assertTrue(state.zoneOperatingSamples.single() == first)
        assertFalse(runCatching {
            DriverOperationsRules.appendZoneOperatingSample(state, first)
        }.isSuccess)

        val full = DriverOperationsState(
            zoneOperatingSamples = (0 until DriverOperationsRules.MAX_ZONE_OPERATING_SAMPLES).map { index ->
                sample().copy(
                    id = UUID.randomUUID().toString(),
                    recordedAtEpochMillis = 1_800_000_000_000L + index,
                )
            },
        )
        val rejected = runCatching {
            DriverOperationsRules.appendZoneOperatingSample(full, sample())
        }
        assertFalse(rejected.isSuccess)
        assertEquals(DriverOperationsRules.MAX_ZONE_OPERATING_SAMPLES, full.zoneOperatingSamples.size)
    }

    @Test
    fun rejectsIncompleteOrNonFiniteOperatingTotals() {
        assertFalse(runCatching {
            ZoneOperatingSampleRules.validate(sample().copy(operatingMinutes = 0.0))
        }.isSuccess)
        assertFalse(runCatching {
            ZoneOperatingSampleRules.validate(sample().copy(operatingKilometers = Double.NaN))
        }.isSuccess)
        assertFalse(runCatching {
            ZoneOperatingSampleRules.validate(sample().copy(actualNetEgp = Double.POSITIVE_INFINITY))
        }.isSuccess)
    }
}
