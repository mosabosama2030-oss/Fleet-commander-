package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftGoalForecastEngineTest {
    private val now = 1_000_000L
    private val shift = InMotionShiftBudget(
        targetNetEgp = 1_000.0,
        actualNetEgp = 500.0,
        remainingMinutes = 120.0,
        remainingKilometers = 60.0,
    )

    private fun zone(
        perHour: Double = 300.0,
        perKm: Double = 10.0,
        count: Int = 5,
        observedAt: Long = now,
        source: ZonePerformanceEvidenceSource = ZonePerformanceEvidenceSource.COMPLETED_RIDES,
    ) = InMotionZoneEstimate(
        zoneId = "current",
        realizedNetPerHourEgp = perHour,
        realizedNetPerKmEgp = perKm,
        sampleCount = count,
        observedAtEpochMillis = observedAt,
        evidenceSource = source,
    )

    @Test
    fun reportsOnTrackWhenBothTimeAndDistanceCanCoverGoalGap() {
        val result = ShiftGoalForecastEngine.evaluate(shift, zone(), now)
        assertEquals(ShiftForecastStatus.ON_TRACK, result.status)
        assertEquals(500.0, result.goalGapEgp!!, 0.0001)
        assertEquals(250.0, result.requiredNetPerHourEgp!!, 0.0001)
        assertEquals(8.3333333, result.requiredNetPerKmEgp!!, 0.0001)
        assertEquals(500.0, result.projectedAdditionalNetEgp!!, 0.0001)
        assertEquals(ShiftForecastConstraint.NONE, result.limitingConstraint)
    }

    @Test
    fun identifiesTimeAsTheBindingConstraint() {
        val result = ShiftGoalForecastEngine.evaluate(
            shift.copy(remainingMinutes = 60.0),
            zone(perHour = 100.0, perKm = 20.0),
            now,
        )
        assertEquals(ShiftForecastStatus.AT_RISK, result.status)
        assertEquals(ShiftForecastConstraint.TIME, result.limitingConstraint)
        assertEquals(100.0, result.projectedAdditionalNetEgp!!, 0.0001)
    }

    @Test
    fun identifiesDistanceAsTheBindingConstraint() {
        val result = ShiftGoalForecastEngine.evaluate(
            shift.copy(remainingKilometers = 10.0),
            zone(perHour = 500.0, perKm = 10.0),
            now,
        )
        assertEquals(ShiftForecastStatus.AT_RISK, result.status)
        assertEquals(ShiftForecastConstraint.DISTANCE, result.limitingConstraint)
        assertEquals(100.0, result.projectedAdditionalNetEgp!!, 0.0001)
    }

    @Test
    fun retainsNegativeZonePerformanceAsLossEvidence() {
        val result = ShiftGoalForecastEngine.evaluate(
            shift,
            zone(perHour = -40.0, perKm = -2.0),
            now,
        )
        assertEquals(ShiftForecastStatus.AT_RISK, result.status)
        assertEquals(-120.0, result.projectedAdditionalNetEgp!!, 0.0001)
    }

    @Test
    fun doesNotForecastFromMissingThinStaleOrFutureEvidence() {
        assertEquals(
            ShiftForecastStatus.NEEDS_EVIDENCE,
            ShiftGoalForecastEngine.evaluate(shift, null, now).status,
        )
        assertEquals(
            ShiftForecastStatus.NEEDS_EVIDENCE,
            ShiftGoalForecastEngine.evaluate(shift, zone(count = 4), now).status,
        )
        assertEquals(
            ShiftForecastStatus.NEEDS_EVIDENCE,
            ShiftGoalForecastEngine.evaluate(shift, zone(observedAt = now - 901_000L), now).status,
        )
        assertEquals(
            ShiftForecastStatus.NEEDS_EVIDENCE,
            ShiftGoalForecastEngine.evaluate(shift, zone(observedAt = now + 1L), now).status,
        )
    }

    @Test
    fun handlesGoalReachedAndNoRemainingCapacityWithoutDivisionByZero() {
        val reached = ShiftGoalForecastEngine.evaluate(shift.copy(actualNetEgp = 1_000.0), zone(), now)
        assertEquals(ShiftForecastStatus.GOAL_REACHED, reached.status)
        assertEquals(0.0, reached.goalGapEgp!!, 0.0)

        val exhausted = ShiftGoalForecastEngine.evaluate(
            shift.copy(remainingMinutes = 0.0),
            zone(),
            now,
        )
        assertEquals(ShiftForecastStatus.NO_CAPACITY, exhausted.status)
        assertNull(exhausted.requiredNetPerHourEgp)
        assertTrue(exhausted.reasonArabic.isNotBlank())
    }

    @Test
    fun invalidBudgetDoesNotProduceNumbers() {
        val result = ShiftGoalForecastEngine.evaluate(
            shift.copy(remainingKilometers = Double.NaN),
            zone(),
            now,
        )
        assertEquals(ShiftForecastStatus.INVALID_INPUT, result.status)
        assertNull(result.projectedAdditionalNetEgp)
    }
}
