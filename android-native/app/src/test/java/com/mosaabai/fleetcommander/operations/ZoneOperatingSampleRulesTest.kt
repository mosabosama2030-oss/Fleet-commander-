package com.mosaabai.fleetcommander.operations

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
