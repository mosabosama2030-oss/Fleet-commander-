package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ZonePerformanceIntelligenceEngineTest {
    private fun ride(
        zone: String? = "nasr-city",
        net: Double = 120.0,
        durationMinutes: Double = 30.0,
        waitMinutes: Double? = 30.0,
        recordedAt: Long = 1_000L,
    ): RideHistoryRecord {
        val fuelCost = if (net < 0.0) 30.0 else 1.0
        return RideHistoryRecord(
            id = UUID.randomUUID().toString(),
            provider = RideLogProvider.UBER,
            status = RideLogStatus.COMPLETED,
            recordedAtEpochMillis = recordedAt,
            actualDriverPayoutEgp = net + fuelCost + 2.0,
            actualTotalDistanceKm = 10.0,
            actualDurationMinutes = durationMinutes,
            actualFuelCostEgp = fuelCost,
            actualMaintenanceCostEgp = 1.0,
            actualOtherCostsEgp = 1.0,
            zoneId = zone,
            waitBeforeRideMinutes = if (zone == null) null else waitMinutes,
        )
    }

    @Test
    fun hourlyRateIncludesRecordedSearchWait() {
        val report = ZonePerformanceIntelligenceEngine.analyze(
            listOf(ride(net = 120.0, durationMinutes = 30.0, waitMinutes = 30.0)),
        )
        assertEquals(120.0, report.zones.single().medianNetPerHourEgp, 0.0001)
        assertEquals(12.0, report.zones.single().medianNetPerKmEgp, 0.0001)
        assertEquals(30.0, report.zones.single().medianWaitBeforeRideMinutes, 0.0001)
    }

    @Test
    fun completedRidesWithoutZoneAreCountedButNeverAssignedToAnArea() {
        val report = ZonePerformanceIntelligenceEngine.analyze(
            listOf(ride(zone = null), ride(zone = "nasr-city")),
        )
        assertEquals(2, report.completedRideCount)
        assertEquals(1, report.taggedCompletedRideCount)
        assertEquals(1, report.untaggedCompletedRideCount)
        assertEquals("nasr-city", report.zones.single().zoneId)
    }

    @Test
    fun onlyFiveRecentNonNegativeSamplesCanBecomeLiveEstimate() {
        val four = ZonePerformanceIntelligenceEngine.analyze(
            (1..4).map { ride(recordedAt = it * 1_000L) },
        )
        assertNull(
            ZonePerformanceIntelligenceEngine.toLiveEstimate(
                four.zones.single(), nowEpochMillis = 4_000L,
            ),
        )

        val five = ZonePerformanceIntelligenceEngine.analyze(
            (1..5).map { ride(recordedAt = it * 1_000L) },
        )
        val estimate = ZonePerformanceIntelligenceEngine.toLiveEstimate(
            five.zones.single(), nowEpochMillis = 5_000L,
        )
        assertEquals(5, estimate?.sampleCount)
        assertEquals("nasr-city", estimate?.zoneId)
        assertNull(
            ZonePerformanceIntelligenceEngine.toLiveEstimate(
                five.zones.single(), nowEpochMillis = 20_000L, maximumAgeMillis = 1_000L,
            ),
        )
    }

    @Test
    fun futureEvidenceIsNotUsedForLiveGuidance() {
        val report = ZonePerformanceIntelligenceEngine.analyze(listOf(ride(recordedAt = 5_000L)))
        assertNull(
            ZonePerformanceIntelligenceEngine.toLiveEstimate(
                report.zones.single(), nowEpochMillis = 4_000L, minimumSamples = 1,
            ),
        )
    }

    @Test
    fun bestAlternativeExcludesCurrentZoneAndRanksByMedianHourlyNet() {
        val rides = buildList {
            repeat(5) { add(ride(zone = "current", net = 60.0, recordedAt = 1_000L + it)) }
            repeat(5) { add(ride(zone = "better-km", net = 100.0, recordedAt = 2_000L + it)) }
            repeat(5) { add(ride(zone = "best-hour", net = 180.0, recordedAt = 3_000L + it)) }
        }.map { record ->
            if (record.zoneId == "better-km") record.copy(actualTotalDistanceKm = 5.0) else record
        }
        val report = ZonePerformanceIntelligenceEngine.analyze(rides)
        val selected = ZonePerformanceIntelligenceEngine.bestAlternative(
            report, currentZoneId = "current", nowEpochMillis = 4_000L,
        )
        assertEquals("best-hour", selected?.zoneId)
        assertFalse(selected?.zoneId == "current")
    }

    @Test
    fun negativeZoneProfitabilityIsVisibleButNotPassedIntoLiveDecisionEngine() {
        val report = ZonePerformanceIntelligenceEngine.analyze(
            (1..5).map { ride(net = -20.0, recordedAt = it * 1_000L) },
        )
        assertTrue(report.zones.single().medianNetPerHourEgp < 0.0)
        assertNull(
            ZonePerformanceIntelligenceEngine.toLiveEstimate(
                report.zones.single(), nowEpochMillis = 5_000L,
            ),
        )
    }

    @Test
    fun zoneIdsAndWaitTimeMustBeValidAndProvidedTogether() {
        val invalidZone = runCatching {
            DriverOperationsRules.validateRecord(ride(zone = "nasr city"))
        }.exceptionOrNull()
        val missingWait = runCatching {
            DriverOperationsRules.validateRecord(ride().copy(waitBeforeRideMinutes = null))
        }.exceptionOrNull()
        assertTrue(invalidZone is IllegalArgumentException)
        assertTrue(missingWait is IllegalArgumentException)
    }
}
