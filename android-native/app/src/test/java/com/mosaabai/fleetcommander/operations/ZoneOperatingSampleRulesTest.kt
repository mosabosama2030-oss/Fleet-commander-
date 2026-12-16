package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ZoneOperatingSampleRulesTest {
    private fun sample(
        observed: Long = 1_000L,
        recorded: Long = 2_000L,
    ) = ZoneOperatingSample(
        id = UUID.randomUUID().toString(),
        zoneId = "nasr-city",
        observedAtEpochMillis = observed,
        recordedAtEpochMillis = recorded,
        actualNetEgp = 120.0,
        operatingMinutes = 60.0,
        operatingKilometers = 20.0,
    )

    @Test fun delayedEntryKeepsOriginalObservationTimestamp() {
        val value = sample(observed = 1_000L, recorded = 90_000L)
        ZoneOperatingSampleRules.validate(value, nowEpochMillis = 100_000L)
        assertEquals(1_000L, value.observedAtEpochMillis)
        assertEquals(90_000L, value.recordedAtEpochMillis)
    }

    @Test fun rejectsFutureObservation() {
        val error = runCatching {
            ZoneOperatingSampleRules.validate(sample(observed = 200_000L), nowEpochMillis = 100_000L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun rejectsEntryBeforeWindowEnded() {
        val error = runCatching {
            ZoneOperatingSampleRules.validate(sample(observed = 2_000L, recorded = 1_000L), nowEpochMillis = 100_000L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun rejectsAddressesAndWhitespaceAsZoneIdentifiers() {
        val error = runCatching {
            ZoneOperatingSampleRules.validate(sample().copy(zoneId = "شارع عباس"), nowEpochMillis = 100_000L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun oldEvidenceDoesNotBecomeFreshWhenEnteredToday() {
        val value = sample(observed = 1_000L, recorded = 90_000L)
        ZoneOperatingSampleRules.validate(value, nowEpochMillis = 100_000L)
        assertTrue(100_000L - value.observedAtEpochMillis > 15_000L)
    }

    @Test fun identifiesOverlappingIntervalsButAllowsAdjacentWindows() {
        val first = sample(observed = 3_600_000L, recorded = 3_601_000L)
        val overlapping = sample(observed = 5_400_000L, recorded = 5_401_000L)
        val adjacent = sample(observed = 7_200_000L, recorded = 7_201_000L)

        assertTrue(ZoneOperatingSampleRules.overlaps(first, overlapping))
        assertTrue(!ZoneOperatingSampleRules.overlaps(first, adjacent))
    }

    @Test fun appendRejectsOverlappingOperatingWindow() {
        val first = sample(observed = 3_600_000L, recorded = 3_601_000L)
        val overlapping = sample(observed = 5_400_000L, recorded = 5_401_000L)
        val state = DriverOperationsRules.appendZoneOperatingSample(DriverOperationsState(), first)

        val error = runCatching {
            DriverOperationsRules.appendZoneOperatingSample(state, overlapping)
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertEquals(1, state.zoneOperatingSamples.size)
    }
}
