package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ZoneOutcomeIntelligenceEngineTest {
    private fun completed(
        zone: String? = "Nasr City",
        wait: Double? = 30.0,
        net: Double = 80.0,
        distance: Double = 10.0,
        rideMinutes: Double = 30.0,
        recordedAt: Long = 999_000L,
    ) = RideHistoryRecord(
        id = UUID.randomUUID().toString(),
        provider = RideLogProvider.UBER,
        status = RideLogStatus.COMPLETED,
        recordedAtEpochMillis = recordedAt,
        actualDriverPayoutEgp = net + 20.0,
        actualTotalDistanceKm = distance,
        actualDurationMinutes = rideMinutes,
        actualFuelCostEgp = 10.0,
        actualMaintenanceCostEgp = 5.0,
        actualOtherCostsEgp = 5.0,
        originZoneId = zone,
        preOfferWaitMinutes = wait,
    )

    @Test
    fun calculatesWeightedRealizedNetIncludingSearchWait() {
        val report = ZoneOutcomeIntelligenceEngine.analyze(
            listOf(
                completed(net = 80.0, distance = 10.0, rideMinutes = 30.0, wait = 30.0),
                completed(net = 120.0, distance = 20.0, rideMinutes = 60.0, wait = 30.0),
            ),
            nowEpochMillis = 1_000_000L,
        )
        val zone = report.zones.single()
        assertEquals(2, zone.rideCount)
        assertEquals(200.0, zone.totalActualNetEgp, 0.0001)
        assertEquals(150.0, zone.totalOnlineMinutes, 0.0001)
        assertEquals(80.0, zone.realizedNetPerHourEgp, 0.0001)
        assertEquals(200.0 / 30.0, zone.realizedNetPerKmEgp, 0.0001)
        assertEquals(ZoneEvidenceMaturity.EXPLORATORY, zone.maturity)
    }

    @Test
    fun missingZoneAndWaitDoNotBecomeZeroes() {
        val report = ZoneOutcomeIntelligenceEngine.analyze(
            listOf(completed(zone = null), completed(wait = null), completed()),
            nowEpochMillis = 1_000_000L,
        )
        assertEquals(1, report.eligibleRideCount)
        assertEquals(1, report.missingZoneIdCount)
        assertEquals(1, report.missingWaitTimeCount)
    }

    @Test
    fun staleAndFutureRecordsAreExcluded() {
        val report = ZoneOutcomeIntelligenceEngine.analyze(
            listOf(
                completed(recordedAt = 100L),
                completed(recordedAt = 1_000_001L),
                completed(recordedAt = 999_000L),
            ),
            nowEpochMillis = 1_000_000L,
            maximumAgeMillis = 50_000L,
        )
        assertEquals(1, report.eligibleRideCount)
        assertEquals(2, report.outsideWindowCount)
    }

    @Test
    fun liveZoneEstimateRequiresFreshEvidenceAndEnoughSamples() {
        val zone = ZoneOutcomeIntelligenceEngine.analyze(
            List(5) { completed(recordedAt = 999_000L) },
            nowEpochMillis = 1_000_000L,
        ).zones.single()
        assertEquals("Nasr City", zone.toInMotionEstimate(
            1_000_000L, maximumAgeMillis = 2_000L, minimumSamples = 5
        )!!.zoneId)
        assertNull(zone.toInMotionEstimate(1_000_000L, 2_000L, 6))
        assertNull(zone.toInMotionEstimate(1_010_000L, 2_000L, 5))
        assertTrue(zone.realizedNetPerHourEgp >= 0.0)
    }
}
