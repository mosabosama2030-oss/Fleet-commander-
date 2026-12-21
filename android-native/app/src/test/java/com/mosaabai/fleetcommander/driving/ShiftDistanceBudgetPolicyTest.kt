package com.mosaabai.fleetcommander.driving

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShiftDistanceBudgetPolicyTest {
    @Test
    fun normalGpsSessionCalculatesRemainingDistance() {
        val result = ShiftDistanceBudgetPolicy.evaluate(
            maximumShiftKilometers = 180.0,
            distanceBeforeTrackingKm = 5.0,
            observedDistanceKm = 42.5,
            unobservedGapCount = 0,
            gpsGapDistanceCorrectionKm = null,
        )

        assertEquals(ShiftDistanceBudgetStatus.READY, result.status)
        assertEquals(47.5, result.accountedDistanceKm!!, 0.0001)
        assertEquals(132.5, result.remainingKilometers!!, 0.0001)
    }

    @Test
    fun anyUnreconciledGpsGapBlocksDistanceBudget() {
        val result = ShiftDistanceBudgetPolicy.evaluate(
            maximumShiftKilometers = 180.0,
            distanceBeforeTrackingKm = 5.0,
            observedDistanceKm = 42.5,
            unobservedGapCount = 1,
            gpsGapDistanceCorrectionKm = null,
        )

        assertEquals(ShiftDistanceBudgetStatus.NEEDS_GAP_RECONCILIATION, result.status)
        assertNull(result.accountedDistanceKm)
        assertNull(result.remainingKilometers)
    }

    @Test
    fun driverEnteredTripMeterCorrectionRestoresDistanceBudget() {
        val result = ShiftDistanceBudgetPolicy.evaluate(
            maximumShiftKilometers = 180.0,
            distanceBeforeTrackingKm = 5.0,
            observedDistanceKm = 42.5,
            unobservedGapCount = 2,
            gpsGapDistanceCorrectionKm = 12.0,
        )

        assertEquals(ShiftDistanceBudgetStatus.READY, result.status)
        assertEquals(59.5, result.accountedDistanceKm!!, 0.0001)
        assertEquals(120.5, result.remainingKilometers!!, 0.0001)
    }

    @Test
    fun explicitZeroCorrectionIsAllowedOnlyAfterDriverReconciliation() {
        val result = ShiftDistanceBudgetPolicy.evaluate(
            maximumShiftKilometers = 100.0,
            distanceBeforeTrackingKm = 0.0,
            observedDistanceKm = 20.0,
            unobservedGapCount = 1,
            gpsGapDistanceCorrectionKm = 0.0,
        )

        assertEquals(ShiftDistanceBudgetStatus.READY, result.status)
        assertEquals(80.0, result.remainingKilometers!!, 0.0001)
    }

    @Test
    fun missingOrInvalidShiftInputsFailClosed() {
        assertEquals(
            ShiftDistanceBudgetStatus.NEEDS_INPUT,
            ShiftDistanceBudgetPolicy.evaluate(null, 0.0, 20.0, 0, null).status,
        )
        assertEquals(
            ShiftDistanceBudgetStatus.INVALID,
            ShiftDistanceBudgetPolicy.evaluate(100.0, 0.0, Double.NaN, 0, null).status,
        )
        assertEquals(
            ShiftDistanceBudgetStatus.INVALID,
            ShiftDistanceBudgetPolicy.evaluate(100.0, 0.0, 20.0, 1, -1.0).status,
        )
    }

    @Test
    fun arithmeticOverflowDoesNotProduceAnInvalidRemainingBudget() {
        val result = ShiftDistanceBudgetPolicy.evaluate(
            maximumShiftKilometers = Double.MAX_VALUE,
            distanceBeforeTrackingKm = Double.MAX_VALUE,
            observedDistanceKm = Double.MAX_VALUE,
            unobservedGapCount = 0,
            gpsGapDistanceCorrectionKm = null,
        )

        assertEquals(ShiftDistanceBudgetStatus.INVALID, result.status)
        assertNull(result.remainingKilometers)
    }
}
