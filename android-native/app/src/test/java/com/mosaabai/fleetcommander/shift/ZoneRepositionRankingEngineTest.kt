package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneRepositionRankingEngineTest {
    private val now = 1_000_000L
    private val shift = InMotionShiftBudget(
        targetNetEgp = 1_000.0,
        actualNetEgp = 300.0,
        remainingMinutes = 120.0,
        remainingKilometers = 50.0,
    )
    private val vehicle = InMotionVehicleCosts(
        fuelConsumptionLitersPer100Km = 8.0,
        fuelPriceEgpPerLiter = 17.0,
        maintenanceCostEgpPerKm = 1.0,
        timeValueEgpPerHour = 15.0,
    )

    private fun metrics(
        id: String,
        perHour: Double,
        perKm: Double,
        count: Int = 8,
        observedAt: Long = now,
    ) = ZonePerformanceMetrics(
        zoneId = id,
        completedSampleCount = count,
        medianNetPerHourEgp = perHour,
        medianNetPerKmEgp = perKm,
        medianWaitBeforeRideMinutes = 10.0,
        medianNetPerRideEgp = 80.0,
        mostRecentObservedAtEpochMillis = observedAt,
        evidenceMaturity = if (count >= 20) ZoneEvidenceMaturity.PROVISIONAL
            else if (count >= 5) ZoneEvidenceMaturity.LIMITED
            else ZoneEvidenceMaturity.EXPLORATORY,
        observations = List(count) { index ->
            ZonePerformanceObservation(
                netPerHourEgp = perHour,
                netPerKmEgp = perKm,
                waitBeforeRideMinutes = 10.0,
                netPerRideEgp = 80.0,
                observedAtEpochMillis = observedAt - count + index + 1,
            )
        },
    )

    private fun report(vararg zones: ZonePerformanceMetrics) = ZonePerformanceReport(
        completedRideCount = zones.sumOf { it.completedSampleCount },
        taggedCompletedRideCount = zones.sumOf { it.completedSampleCount },
        untaggedCompletedRideCount = 0,
        zones = zones.toList(),
    )

    private fun route(
        id: String,
        km: Double? = 1.0,
        minutes: Double? = 10.0,
        observedAt: Long? = now,
    ) = ZoneRepositionRouteInput(id, km, minutes, observedAt)

    @Test
    fun ranksSeveralDestinationsAfterFuelWearTimeAndGoalGap() {
        val result = ZoneRepositionRankingEngine().rank(
            zoneReport = report(
                metrics("current", 100.0, 5.0),
                metrics("weak", 110.0, 4.0),
                metrics("strong", 160.0, 6.0),
            ),
            currentZoneId = "current",
            destinations = listOf(route("weak"), route("strong")),
            shift = shift,
            vehicle = vehicle,
            nowEpochMillis = now,
        )

        assertEquals(200.0, result.currentExpectedNetIfStayingEgp!!, 0.0001)
        assertEquals(700.0, result.goalGapEgp!!, 0.0001)
        assertEquals("strong", result.recommendedZoneId)
        assertEquals(ZoneRepositionStatus.RECOMMEND_MOVE, result.assessments.first {
            it.zoneId == "strong"
        }.status)
        assertEquals(4.86, result.assessments.first { it.zoneId == "strong" }.repositionCostEgp!!, 0.0001)
    }

    @Test
    fun missingOrStaleRouteCannotRecommendMovement() {
        val result = ZoneRepositionRankingEngine().rank(
            zoneReport = report(metrics("current", 100.0, 5.0), metrics("no-route", 200.0, 8.0)),
            currentZoneId = "current",
            destinations = listOf(route("no-route", km = null, minutes = null, observedAt = null)),
            shift = shift,
            vehicle = vehicle,
            nowEpochMillis = now,
        )
        assertNull(result.recommendedZoneId)
        assertEquals(ZoneRepositionStatus.NEEDS_ROUTE, result.assessments.single().status)

        val stale = ZoneRepositionRankingEngine().rank(
            zoneReport = report(metrics("current", 100.0, 5.0), metrics("stale-route", 200.0, 8.0)),
            currentZoneId = "current",
            destinations = listOf(route("stale-route", observedAt = now - 180_000L)),
            shift = shift,
            vehicle = vehicle,
            nowEpochMillis = now,
        )
        assertNull(stale.recommendedZoneId)
        assertEquals(ZoneRepositionStatus.STALE_ROUTE, stale.assessments.single().status)

        val future = ZoneRepositionRankingEngine().rank(
            zoneReport = report(metrics("current", 100.0, 5.0), metrics("future-route", 200.0, 8.0)),
            currentZoneId = "current",
            destinations = listOf(route("future-route", observedAt = now + 1L)),
            shift = shift,
            vehicle = vehicle,
            nowEpochMillis = now,
        )
        assertNull(future.recommendedZoneId)
        assertEquals(ZoneRepositionStatus.STALE_ROUTE, future.assessments.single().status)
    }

    @Test
    fun staleOrThinZoneEvidenceCannotBeUsedForRepositioning() {
        val result = ZoneRepositionRankingEngine().rank(
            zoneReport = report(
                metrics("current", 100.0, 5.0),
                metrics("old", 200.0, 8.0, observedAt = now - 20L * 60L * 1000L),
                metrics("thin", 200.0, 8.0, count = 2),
            ),
            currentZoneId = "current",
            destinations = listOf(route("old"), route("thin")),
            shift = shift,
            vehicle = vehicle,
            nowEpochMillis = now,
        )
        assertNull(result.recommendedZoneId)
        assertTrue(result.assessments.all { it.status == ZoneRepositionStatus.UNUSABLE_ZONE_EVIDENCE })
    }

    @Test
    fun missingCurrentEvidenceOrCompletedShiftGoalBlocksAllMovement() {
        val noCurrent = ZoneRepositionRankingEngine().rank(
            zoneReport = report(metrics("target", 200.0, 8.0)),
            currentZoneId = "unknown-current",
            destinations = listOf(route("target")),
            shift = shift,
            vehicle = vehicle,
            nowEpochMillis = now,
        )
        assertNull(noCurrent.recommendedZoneId)
        assertTrue(!noCurrent.blockingReason.isNullOrBlank())

        val goalReached = ZoneRepositionRankingEngine().rank(
            zoneReport = report(metrics("current", 100.0, 5.0), metrics("target", 200.0, 8.0)),
            currentZoneId = "current",
            destinations = listOf(route("target")),
            shift = shift.copy(actualNetEgp = 1_000.0),
            vehicle = vehicle,
            nowEpochMillis = now,
        )
        assertNull(goalReached.recommendedZoneId)
        assertTrue(goalReached.blockingReason!!.contains("تحقيق"))
    }

    @Test
    fun infeasibleTravelAndInvalidVehicleDoNotProduceRecommendation() {
        val far = ZoneRepositionRankingEngine().rank(
            zoneReport = report(metrics("current", 100.0, 5.0), metrics("far", 300.0, 12.0)),
            currentZoneId = "current",
            destinations = listOf(route("far", km = 60.0, minutes = 20.0)),
            shift = shift,
            vehicle = vehicle,
            nowEpochMillis = now,
        )
        assertNull(far.recommendedZoneId)
        assertEquals(ZoneRepositionStatus.INFEASIBLE, far.assessments.single().status)

        val invalidVehicle = ZoneRepositionRankingEngine().rank(
            zoneReport = report(metrics("current", 100.0, 5.0), metrics("target", 200.0, 8.0)),
            currentZoneId = "current",
            destinations = listOf(route("target")),
            shift = shift,
            vehicle = vehicle.copy(fuelPriceEgpPerLiter = Double.NaN),
            nowEpochMillis = now,
        )
        assertNull(invalidVehicle.recommendedZoneId)
        assertTrue(invalidVehicle.blockingReason!!.contains("تكاليف"))
    }
}
