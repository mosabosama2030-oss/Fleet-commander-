package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertThrows
import org.junit.Test

class RideOutcomeRulesTest {
    private val shift = ShiftSession(
        id = "00000000-0000-0000-0000-000000000401",
        startedAtEpochMillis = 100L,
        endedAtEpochMillis = 1_000L,
        accumulatedPauseMillis = 0L,
        pauseStartedAtEpochMillis = null,
        lastTransitionAtEpochMillis = 1_000L,
    )

    private val record = RideOutcome(
        id = "00000000-0000-0000-0000-000000000402",
        shiftId = shift.id,
        provider = RideProvider.UBER,
        completedAtEpochMillis = 500L,
        driverPayoutEgp = 240.0,
        actualDistanceKm = 15.5,
        actualDurationMinutes = 42.0,
        additionalExpenseEgp = 10.0,
    )

    @Test
    fun acceptsValidCompletedTripLinkedToItsShift() {
        RideOutcomeRules.validate(record, shift)
        RideOutcomeRules.validateAll(listOf(record), listOf(shift))
    }

    @Test
    fun rejectsUnknownShiftAndCompletionOutsideShiftWindow() {
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validateAll(listOf(record), emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validate(record.copy(completedAtEpochMillis = 1_001L), shift)
        }
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validate(record.copy(completedAtEpochMillis = 99L), shift)
        }
    }

    @Test
    fun rejectsNonFiniteAndOutOfRangeFinancialOrDistanceInputs() {
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validate(record.copy(driverPayoutEgp = Double.NaN), shift)
        }
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validate(record.copy(actualDistanceKm = 0.0), shift)
        }
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validate(record.copy(actualDurationMinutes = 721.0), shift)
        }
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validate(record.copy(additionalExpenseEgp = -1.0), shift)
        }
    }

    @Test
    fun rejectsTripCompletionInsideAnOpenShiftPause() {
        val pausedShift = ShiftSession(
            id = "00000000-0000-0000-0000-000000000403",
            startedAtEpochMillis = 100L,
            endedAtEpochMillis = null,
            accumulatedPauseMillis = 0L,
            pauseStartedAtEpochMillis = 700L,
            lastTransitionAtEpochMillis = 700L,
        )
        val priorTrip = record.copy(shiftId = pausedShift.id, completedAtEpochMillis = 650L)
        val duringPause = record.copy(shiftId = pausedShift.id, completedAtEpochMillis = 701L)

        RideOutcomeRules.validate(priorTrip, pausedShift)
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validate(duringPause, pausedShift)
        }
    }

    @Test
    fun rejectsDuplicateOutcomeIds() {
        val duplicate = record.copy(shiftId = shift.id)
        assertThrows(IllegalArgumentException::class.java) {
            RideOutcomeRules.validateAll(listOf(record, duplicate), listOf(shift))
        }
    }
}
