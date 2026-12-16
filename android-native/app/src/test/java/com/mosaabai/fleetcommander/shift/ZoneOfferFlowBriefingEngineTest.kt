package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZoneOfferFlowBriefingEngineTest {
    private val zoneId = "h3-cell-a"
    private val start = 1_800_000_000_000L
    private val end = start + 30 * 60_000L

    private fun metrics(
        count: Int = 4,
        accept: Int = 1,
        wait: Int = 2,
        skip: Int = 1,
        share: Double = 0.75,
        status: OfferFlowEvidenceStatus = OfferFlowEvidenceStatus.LOW_QUALITY,
        zone: String = zoneId,
    ) = ZoneOfferFlowMetrics(
        zoneId = zone,
        windowStartEpochMillis = start,
        windowEndEpochMillis = end,
        observedDecisionCount = count,
        acceptCount = accept,
        waitCount = wait,
        skipCount = skip,
        belowConfiguredFloorsShare = share,
        observedDecisionRatePerHour = 8.0,
        medianEstimatedNetEgp = 45.0,
        medianEstimatedNetPerHourEgp = 90.0,
        medianEstimatedNetPerKmEgp = 12.0,
        medianInterDecisionGapMinutes = 7.5,
        mostRecentObservedAtEpochMillis = end - 1_000L,
        evidenceStatus = status,
    )

    @Test
    fun missingCurrentZoneDoesNotAttributeAnyOfferEvidence() {
        val result = ZoneOfferFlowBriefingEngine.build(null, metrics())

        assertEquals(ZoneOfferFlowBriefingStatus.NO_CURRENT_ZONE, result.status)
        assertNull(result.observedDecisionCount)
    }

    @Test
    fun noRecentRecordsDoesNotMeanNoMarketDemand() {
        val result = ZoneOfferFlowBriefingEngine.build(zoneId, null)

        assertEquals(ZoneOfferFlowBriefingStatus.NO_RECENT_OBSERVATIONS, result.status)
        assertEquals(true, result.detailArabic.contains("لا يعني عدم وجود عروض"))
    }

    @Test
    fun insufficientSamplesAreDisplayedWithoutAQualityVerdict() {
        val result = ZoneOfferFlowBriefingEngine.build(
            zoneId,
            metrics(count = 2, accept = 1, wait = 1, skip = 0, share = 0.5, status = OfferFlowEvidenceStatus.INSUFFICIENT),
        )

        assertEquals(ZoneOfferFlowBriefingStatus.INSUFFICIENT_EVIDENCE, result.status)
        assertEquals(2, result.observedDecisionCount)
    }

    @Test
    fun lowQualityBriefingUsesCountsAndConfiguredFloorShare() {
        val result = ZoneOfferFlowBriefingEngine.build(zoneId, metrics())

        assertEquals(ZoneOfferFlowBriefingStatus.LOW_QUALITY, result.status)
        assertEquals(75, result.belowConfiguredFloorsPercent)
        assertEquals(1, result.acceptCount)
        assertEquals(2, result.waitCount)
        assertEquals(1, result.skipCount)
        assertEquals(45.0, result.medianEstimatedNetEgp!!, 0.0001)
    }

    @Test
    fun promisingAndMixedSignalsRemainDescriptive() {
        val promising = ZoneOfferFlowBriefingEngine.build(
            zoneId,
            metrics(accept = 3, wait = 1, skip = 0, share = 0.25, status = OfferFlowEvidenceStatus.PROMISING),
        )
        val mixed = ZoneOfferFlowBriefingEngine.build(
            zoneId,
            metrics(
                count = 5,
                accept = 2,
                wait = 2,
                skip = 1,
                share = 0.6,
                status = OfferFlowEvidenceStatus.MIXED,
            ),
        )

        assertEquals(ZoneOfferFlowBriefingStatus.PROMISING, promising.status)
        assertEquals(ZoneOfferFlowBriefingStatus.MIXED, mixed.status)
        assertEquals(5, mixed.observedDecisionCount)
    }

    @Test
    fun mismatchedOrInternallyInconsistentMetricsFailClosed() {
        val wrongZone = ZoneOfferFlowBriefingEngine.build(zoneId, metrics(zone = "another-cell"))
        val wrongShare = ZoneOfferFlowBriefingEngine.build(zoneId, metrics(share = 0.5))
        val wrongStatus = ZoneOfferFlowBriefingEngine.build(
            zoneId,
            metrics(accept = 3, wait = 1, skip = 0, share = 0.25, status = OfferFlowEvidenceStatus.LOW_QUALITY),
        )

        assertEquals(ZoneOfferFlowBriefingStatus.INVALID_EVIDENCE, wrongZone.status)
        assertEquals(ZoneOfferFlowBriefingStatus.INVALID_EVIDENCE, wrongShare.status)
        assertEquals(ZoneOfferFlowBriefingStatus.INVALID_EVIDENCE, wrongStatus.status)
        assertNull(wrongShare.observedDecisionCount)
    }
}
