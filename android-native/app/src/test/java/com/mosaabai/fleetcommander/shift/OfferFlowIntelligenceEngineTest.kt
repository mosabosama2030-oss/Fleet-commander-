package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferFlowIntelligenceEngineTest {
    private val now = 1_800_000_000_000L

    private fun snapshot(
        offerId: String,
        provider: String = "UBER",
        zoneId: String? = "h3-cell-a",
        capturedAt: Long = now - 60_000L,
        recommendation: ShiftRecommendation = ShiftRecommendation.ACCEPT,
        net: Double? = 100.0,
        perHour: Double? = 180.0,
        perKm: Double? = 20.0,
    ) = RideDecisionSnapshot(
        offerId = offerId,
        provider = provider,
        capturedAtEpochMillis = capturedAt,
        recommendation = recommendation,
        estimatedNetEgp = net,
        estimatedNetPerHourEgp = perHour,
        estimatedNetPerKmEgp = perKm,
        totalDistanceKm = 8.0,
        fareEgp = 150.0,
        fareBasis = "DRIVER_PAYOUT_AFTER_PLATFORM_FEE",
        commissionPercent = null,
        pickupDistanceKm = 1.0,
        tripDistanceKm = 6.0,
        emptyReturnDistanceKm = 1.0,
        durationMinutes = 30.0,
        fuelConsumptionLitersPer100Km = 10.0,
        fuelPriceEgpPerLiter = 20.0,
        maintenanceCostEgpPerKm = 1.0,
        otherCostEgp = 0.0,
        inputSources = emptyMap(),
        zoneId = zoneId,
        waitBeforeRideMinutes = zoneId?.let { 5.0 },
    )

    @Test
    fun aggregatesOnlyTheCurrentZoneAndReportsConfiguredOfferQuality() {
        val report = OfferFlowIntelligenceEngine.analyze(
            snapshots = listOf(
                snapshot("1", capturedAt = now - 25 * 60_000L, net = 100.0, perHour = 200.0, perKm = 20.0),
                snapshot("2", capturedAt = now - 20 * 60_000L, recommendation = ShiftRecommendation.WAIT, net = 50.0, perHour = 80.0, perKm = 10.0),
                snapshot("3", capturedAt = now - 15 * 60_000L, recommendation = ShiftRecommendation.SKIP, net = -20.0, perHour = -30.0, perKm = -4.0),
                snapshot("4", capturedAt = now - 10 * 60_000L, recommendation = ShiftRecommendation.WAIT, net = 70.0, perHour = 100.0, perKm = 15.0),
                snapshot("5", capturedAt = now - 5 * 60_000L, recommendation = ShiftRecommendation.ACCEPT, net = 90.0, perHour = 180.0, perKm = 18.0),
                snapshot("other-zone", zoneId = "h3-cell-b", capturedAt = now - 1_000L),
            ),
            currentZoneId = "h3-cell-a",
            nowEpochMillis = now,
        )

        val actual = requireNotNull(report)
        assertEquals(5, actual.observedDecisionCount)
        assertEquals(2, actual.acceptCount)
        assertEquals(2, actual.waitCount)
        assertEquals(1, actual.skipCount)
        assertEquals(0.6, actual.belowConfiguredFloorsShare, 0.0001)
        assertEquals(10.0, actual.observedDecisionRatePerHour, 0.0001)
        assertEquals(70.0, actual.medianEstimatedNetEgp!!, 0.0001)
        assertEquals(100.0, actual.medianEstimatedNetPerHourEgp!!, 0.0001)
        assertEquals(15.0, actual.medianEstimatedNetPerKmEgp!!, 0.0001)
        assertEquals(5.0, actual.medianInterDecisionGapMinutes!!, 0.0001)
        assertEquals(OfferFlowEvidenceStatus.MIXED, actual.evidenceStatus)
    }

    @Test
    fun flagsWeakObservedOfferQualityOnlyAfterMinimumEvidence() {
        val snapshots = listOf(
            snapshot("1", recommendation = ShiftRecommendation.WAIT),
            snapshot("2", recommendation = ShiftRecommendation.SKIP, capturedAt = now - 50_000L),
            snapshot("3", recommendation = ShiftRecommendation.WAIT, capturedAt = now - 40_000L),
            snapshot("4", recommendation = ShiftRecommendation.SKIP, capturedAt = now - 30_000L),
            snapshot("5", recommendation = ShiftRecommendation.ACCEPT, capturedAt = now - 20_000L),
        )

        val report = OfferFlowIntelligenceEngine.analyze(snapshots, "h3-cell-a", now)

        val actual = requireNotNull(report)
        assertEquals(0.8, actual.belowConfiguredFloorsShare, 0.0001)
        assertEquals(OfferFlowEvidenceStatus.LOW_QUALITY, actual.evidenceStatus)
    }

    @Test
    fun insufficientSampleCountDoesNotProduceAQualityVerdict() {
        val report = OfferFlowIntelligenceEngine.analyze(
            listOf(snapshot("1"), snapshot("2", capturedAt = now - 2_000L)),
            "h3-cell-a",
            now,
        )

        assertEquals(OfferFlowEvidenceStatus.INSUFFICIENT, report?.evidenceStatus)
        assertEquals(2, report?.observedDecisionCount)
    }

    @Test
    fun excludesStaleFutureAndUnmatchedAreaSnapshots() {
        val report = OfferFlowIntelligenceEngine.analyze(
            snapshots = listOf(
                snapshot("stale", capturedAt = now - 31 * 60_000L),
                snapshot("future", capturedAt = now + 1L),
                snapshot("other", zoneId = "h3-cell-b"),
            ),
            currentZoneId = "h3-cell-a",
            nowEpochMillis = now,
        )

        assertNull(report)
    }

    @Test
    fun deduplicatesWithinProviderButKeepsCrossProviderIdentifierCollisions() {
        val report = OfferFlowIntelligenceEngine.analyze(
            snapshots = listOf(
                snapshot("shared", provider = "Uber", capturedAt = now - 10_000L, recommendation = ShiftRecommendation.WAIT),
                snapshot("shared", provider = "UBER", capturedAt = now - 5_000L, recommendation = ShiftRecommendation.ACCEPT),
                snapshot("shared", provider = "DIDI", capturedAt = now - 1_000L, recommendation = ShiftRecommendation.ACCEPT),
            ),
            currentZoneId = "h3-cell-a",
            nowEpochMillis = now,
        )

        assertEquals(2, report?.observedDecisionCount)
        assertEquals(2, report?.acceptCount)
        assertEquals(0, report?.waitCount)
    }

    @Test
    fun noAreaKeyReturnsNoAreaSpecificResult() {
        assertNull(
            OfferFlowIntelligenceEngine.analyze(
                snapshots = listOf(snapshot("1")),
                currentZoneId = null,
                nowEpochMillis = now,
            )
        )
    }

    @Test
    fun validatesWindowAndQualityThreshold() {
        val invalidWindow = runCatching {
            OfferFlowIntelligenceEngine.analyze(emptyList(), "h3-cell-a", now, windowMillis = 0L)
        }.isFailure
        val invalidThreshold = runCatching {
            OfferFlowIntelligenceEngine.analyze(emptyList(), "h3-cell-a", now, lowQualityShareThreshold = Double.NaN)
        }.isFailure

        assertTrue(invalidWindow)
        assertTrue(invalidThreshold)
    }
}
