package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneRepositionRankingEngineTest {
    private val now = 1_000_000L
    private val current = InMotionZoneEstimate("current", 100.0, 5.0, 8, now)
    private val shift = InMotionShiftBudget(1_000.0, 300.0, 120.0, 50.0)
    private val vehicle = InMotionVehicleCosts(8.0, 17.0, 1.0, 15.0)

    @Test
    fun ranksZonesAfterDeductingFuelWearAndTravelTime() {
        val report = ZoneRepositionRankingEngine().rank(
            current,
            listOf(
                ZoneRepositionRouteCandidate(InMotionZoneEstimate("weak", 110.0, 4.0, 8, now), 1.0, 10.0),
                ZoneRepositionRouteCandidate(InMotionZoneEstimate("strong", 160.0, 6.0, 8, now), 1.0, 10.0),
            ),
            shift,
            vehicle,
            now,
        )
        assertEquals("strong", report.recommendedZoneId)
        assertEquals("strong", report.assessments.first().zoneId)
        assertEquals(ZoneRepositionAssessmentStatus.RECOMMEND_MOVE, report.assessments.first().status)
        assertTrue(report.assessments.first().repositionCostEgp!! > 0.0)
        assertTrue(report.assessments.first().expectedAdvantageEgp!! > 20.0)
    }

    @Test
    fun staleEvidenceAndMissingRoutesCannotRecommendMovement() {
        val report = ZoneRepositionRankingEngine().rank(
            current,
            listOf(
                ZoneRepositionRouteCandidate(InMotionZoneEstimate("stale", 200.0, 8.0, 8, now - 1_000_000L), 1.0, 10.0),
                ZoneRepositionRouteCandidate(InMotionZoneEstimate("no-route", 200.0, 8.0, 8, now), null, null),
            ),
            shift,
            vehicle,
            now,
        )
        assertNull(report.recommendedZoneId)
        assertTrue(report.assessments.any { it.status == ZoneRepositionAssessmentStatus.UNUSABLE_EVIDENCE })
        assertTrue(report.assessments.any { it.status == ZoneRepositionAssessmentStatus.NEEDS_ROUTE })
    }

    @Test
    fun infeasibleMovesAndThinSamplesAreNotRecommended() {
        val report = ZoneRepositionRankingEngine().rank(
            current,
            listOf(
                ZoneRepositionRouteCandidate(InMotionZoneEstimate("too-far", 300.0, 12.0, 8, now), 60.0, 20.0),
                ZoneRepositionRouteCandidate(InMotionZoneEstimate("thin", 300.0, 12.0, 2, now), 1.0, 5.0),
            ),
            shift,
            vehicle,
            now,
        )
        assertNull(report.recommendedZoneId)
        assertTrue(report.assessments.any { it.status == ZoneRepositionAssessmentStatus.INFEASIBLE })
        assertTrue(report.assessments.any { it.status == ZoneRepositionAssessmentStatus.UNUSABLE_EVIDENCE })
    }

    @Test
    fun missingCurrentZoneBlocksAllMoves() {
        val report = ZoneRepositionRankingEngine().rank(
            null,
            listOf(ZoneRepositionRouteCandidate(InMotionZoneEstimate("target", 300.0, 12.0, 8, now), 1.0, 5.0)),
            shift,
            vehicle,
            now,
        )
        assertNull(report.recommendedZoneId)
        assertTrue(report.blockingReason!!.contains("المنطقة الحالية"))
    }
}
