package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ZoneEvidenceEngineTest {
    private val now = 1_800_000_000_000L
    private val engine = ZoneEvidenceEngine()

    private fun sample(
        zone: String,
        net: Double,
        minutes: Double = 30.0,
        kilometers: Double = 10.0,
        ageMinutes: Long = 2L,
    ) = ZoneOperatingSample(
        id = UUID.randomUUID().toString(),
        zoneId = zone,
        recordedAtEpochMillis = now - ageMinutes * 60_000L,
        actualNetEgp = net,
        operatingMinutes = minutes,
        operatingKilometers = kilometers,
    )

    @Test
    fun calculatesWeightedNetPerHourAndPerKilometerFromCompleteWindows() {
        val samples = listOf(
            sample("Nasr City", 100.0, minutes = 30.0, kilometers = 10.0),
            sample("Nasr City", 150.0, minutes = 60.0, kilometers = 15.0),
            sample("Nasr City", 50.0, minutes = 30.0, kilometers = 5.0),
            sample("Nasr City", 100.0, minutes = 60.0, kilometers = 10.0),
            sample("Nasr City", 100.0, minutes = 60.0, kilometers = 10.0),
        )

        val result = engine.assess(samples, "nasr city", now, 120.0, 80.0)
        val zone = result.currentZone!!

        assertEquals(5, zone.sampleCount)
        assertEquals(125.0, zone.realizedNetPerHourEgp, 0.0001)
        assertEquals(10.0, zone.realizedNetPerKmEgp, 0.0001)
        assertNull(result.bestAlternativeZone)
    }

    @Test
    fun fewerThanFiveWindowsCannotBecomeDecisionEvidence() {
        val result = engine.assess(
            (1..4).map { sample("Heliopolis", 100.0) },
            "Heliopolis",
            now,
            60.0,
            40.0,
        )

        assertNull(result.currentZone)
        assertEquals(4, result.currentSampleCount)
        assertEquals(0, result.eligibleZoneCount)
    }

    @Test
    fun recentCohortCanUseOlderWindowsButStaleOnlyAndFutureWindowsAreExcluded() {
        val samples = buildList {
            repeat(4) { add(sample("Current", 100.0)) }
            // Older windows remain in the six-hour cohort when its latest window is fresh.
            add(sample("Current", 100.0, ageMinutes = 20L))
            // Five stale windows cannot qualify a zone without a recent latest window.
            repeat(5) { add(sample("Stale only", 250.0, ageMinutes = 20L)) }
            // Future-dated records are always excluded.
            add(sample("Future", 500.0, ageMinutes = -1L))
        }

        val result = engine.assess(samples, "Current", now, 120.0, 100.0)

        assertEquals(5, result.currentZone!!.sampleCount)
        assertEquals(5, result.currentSampleCount)
        assertEquals(1, result.eligibleZoneCount)
        assertNull(result.bestAlternativeZone)
        assertEquals(1, result.excludedSampleCount)
    }

    @Test
    fun bestAlternativeUsesBothRemainingTimeAndDistanceCapacity() {
        val samples = buildList {
            repeat(5) { add(sample("Current", 120.0, minutes = 60.0, kilometers = 10.0)) }
            repeat(5) { add(sample("Hourly star", 300.0, minutes = 60.0, kilometers = 100.0)) }
            repeat(5) { add(sample("Balanced", 220.0, minutes = 60.0, kilometers = 12.0)) }
        }

        val result = engine.assess(samples, "Current", now, 60.0, 10.0)

        assertEquals("Balanced", result.bestAlternativeZone!!.zoneId)
    }

    @Test
    fun negativeNetWindowsRemainVisibleAsLossEvidence() {
        val samples = (1..5).map {
            sample("Loss zone", net = -20.0, minutes = 30.0, kilometers = 5.0)
        }

        val result = engine.assess(samples, "Loss zone", now, 60.0, 30.0)
        val zone = result.currentZone!!

        assertEquals(-40.0, zone.realizedNetPerHourEgp, 0.0001)
        assertEquals(-4.0, zone.realizedNetPerKmEgp, 0.0001)
    }

    @Test
    fun duplicateSampleIdentifiersCannotInflateZoneEvidence() {
        val repeated = sample("Duplicate zone", 100.0)
        val samples = listOf(repeated, repeated) +
            (1..3).map { sample("Duplicate zone", 100.0) }

        val result = engine.assess(samples, "Duplicate zone", now, 60.0, 30.0)

        assertNull(result.currentZone)
        assertEquals(4, result.currentSampleCount)
        assertEquals(1, result.excludedSampleCount)
    }

    @Test
    fun malformedAndOldRecordsDoNotCountTowardMinimumEvidence() {
        val samples = buildList {
            repeat(4) { add(sample("A", 90.0)) }
            add(sample("A", 90.0).copy(zoneId = " "))
            add(sample("A", 90.0).copy(operatingMinutes = Double.NaN))
        }

        val result = engine.assess(samples, "A", now, 60.0, 20.0)

        assertNull(result.currentZone)
        assertEquals(4, result.currentSampleCount)
        assertEquals(2, result.excludedSampleCount)
        assertTrue(result.eligibleZoneCount == 0)
    }
}
