package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class RentalPeriodLedgerRulesTest {
    private fun profile(mode: VehicleRentalMode = VehicleRentalMode.PER_SHIFT) =
        VehicleOperatingProfile(
            updatedAtEpochMillis = 100L,
            blendedFuelCostEgpPerKm = 1.50,
            rentalPerShiftEgp = 500.0,
            rentalFullDayEgp = 800.0,
            rentalMode = mode,
            shiftCoverageMinutes = 600.0,
            fullDayCoverageMinutes = 1_440.0,
        )

    private fun activity(type: RentalActivityType, minutes: Double, timestamp: Long) =
        RentalPeriodActivity(UUID.randomUUID().toString(), type, minutes, timestamp)

    @Test
    fun shiftLedgerReconcilesPickupRideReturnSearchAndIdleToOne500Charge() {
        var state = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(),
            profile(),
            startedAtEpochMillis = 1_000L,
        )
        val period = state.rentalPeriods.single()
        assertEquals(VehicleRentalMode.PER_SHIFT, period.mode)
        assertEquals(500.0, period.amountEgp, 0.0001)

        listOf(
            activity(RentalActivityType.PICKUP_APPROACH, 30.0, 1_100L),
            activity(RentalActivityType.PASSENGER_RIDE, 240.0, 1_400L),
            activity(RentalActivityType.EMPTY_RETURN, 45.0, 1_700L),
            activity(RentalActivityType.SEARCH_WAIT, 180.0, 1_800L),
            activity(RentalActivityType.IDLE_OR_UNUSED, 105.0, 2_000L),
        ).forEach { state = DriverOperationsRules.appendRentalActivity(state, period.id, it) }

        val open = state.rentalPeriods.single()
        assertEquals(600.0, open.recordedMinutes, 0.0001)
        assertEquals(0.0, open.remainingMinutes, 0.0001)
        assertEquals(500.0, open.allocatedCostEgp!!, 0.0001)

        state = DriverOperationsRules.closeRentalPeriod(state, period.id, 2_100L)
        val closed = state.rentalPeriods.single()
        assertEquals(RentalPeriodStatus.CLOSED, closed.status)
        assertEquals(500.0, closed.allocatedCostEgp!!, 0.0001)
        DriverOperationsRules.validateState(state)
    }

    @Test
    fun fullDayLedgerUses800OnlyAndReconcilesToCoveredMinutes() {
        var state = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(),
            profile(VehicleRentalMode.FULL_DAY),
            startedAtEpochMillis = 10_000L,
        )
        val period = state.rentalPeriods.single()
        assertEquals(800.0, period.amountEgp, 0.0001)
        assertEquals(1_440.0, period.coverageMinutes, 0.0001)

        state = DriverOperationsRules.appendRentalActivity(
            state, period.id, activity(RentalActivityType.PASSENGER_RIDE, 720.0, 11_000L),
        )
        state = DriverOperationsRules.appendRentalActivity(
            state, period.id, activity(RentalActivityType.SEARCH_WAIT, 360.0, 20_000L),
        )
        state = DriverOperationsRules.appendRentalActivity(
            state, period.id, activity(RentalActivityType.IDLE_OR_UNUSED, 360.0, 30_000L),
        )
        state = DriverOperationsRules.closeRentalPeriod(state, period.id, 40_000L)
        val closed = state.rentalPeriods.single()
        assertEquals(800.0, closed.allocatedCostEgp!!, 0.0001)
        assertEquals(1_440.0, closed.recordedMinutes, 0.0001)
    }

    @Test
    fun periodCannotCloseWhileAnyCoveredMinutesRemain() {
        var state = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(), profile(), 100L,
        )
        val period = state.rentalPeriods.single()
        state = DriverOperationsRules.appendRentalActivity(
            state, period.id, activity(RentalActivityType.PASSENGER_RIDE, 599.0, 200L),
        )
        val error = runCatching {
            DriverOperationsRules.closeRentalPeriod(state, period.id, 300L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertEquals(RentalPeriodStatus.OPEN, state.rentalPeriods.single().status)
    }

    @Test
    fun activityCannotPushAllocatedMinutesBeyondPaidCoverage() {
        var state = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(), profile(), 100L,
        )
        val period = state.rentalPeriods.single()
        state = DriverOperationsRules.appendRentalActivity(
            state, period.id, activity(RentalActivityType.PASSENGER_RIDE, 500.0, 200L),
        )
        val before = state
        val error = runCatching {
            DriverOperationsRules.appendRentalActivity(
                state, period.id, activity(RentalActivityType.SEARCH_WAIT, 100.1, 300L),
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertEquals(before, state)
    }

    @Test
    fun incorrectActivityCanBeRemovedBeforeCloseAndClosedActivityCannotBeRemoved() {
        var state = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(), profile(), 100L,
        )
        val period = state.rentalPeriods.single()
        val mistaken = activity(RentalActivityType.SEARCH_WAIT, 500.0, 200L)
        state = DriverOperationsRules.appendRentalActivity(state, period.id, mistaken)
        state = DriverOperationsRules.removeRentalActivity(state, period.id, mistaken.id)
        assertTrue(state.rentalPeriods.single().activities.isEmpty())
        assertEquals(600.0, state.rentalPeriods.single().remainingMinutes, 0.0001)

        state = DriverOperationsRules.appendRentalActivity(
            state, period.id, activity(RentalActivityType.IDLE_OR_UNUSED, 600.0, 300L),
        )
        state = DriverOperationsRules.closeRentalPeriod(state, period.id, 400L)
        val closedActivityId = state.rentalPeriods.single().activities.single().id
        val error = runCatching {
            DriverOperationsRules.removeRentalActivity(state, period.id, closedActivityId)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun aSecondOpenPeriodAndMutationOfClosedPeriodAreRejected() {
        var state = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(), profile(), 100L,
        )
        val period = state.rentalPeriods.single()
        val second = runCatching {
            DriverOperationsRules.startRentalPeriod(state, profile(), 200L)
        }.exceptionOrNull()
        assertTrue(second is IllegalArgumentException)

        state = DriverOperationsRules.appendRentalActivity(
            state, period.id, activity(RentalActivityType.IDLE_OR_UNUSED, 600.0, 300L),
        )
        state = DriverOperationsRules.closeRentalPeriod(state, period.id, 400L)
        val closed = state
        val mutation = runCatching {
            DriverOperationsRules.appendRentalActivity(
                state, period.id, activity(RentalActivityType.SEARCH_WAIT, 1.0, 450L),
            )
        }.exceptionOrNull()
        assertTrue(mutation is IllegalArgumentException)
        assertEquals(closed, state)
    }

    @Test
    fun timedActivitiesCannotOverlapAndReplayIsIdempotent() {
        val started = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(), profile(), 1_000L,
        )
        val period = started.rentalPeriods.single()
        val activity = RentalPeriodActivity(
            id = "00000000-0000-4000-8000-000000000021",
            type = RentalActivityType.PASSENGER_RIDE,
            durationMinutes = 30.0,
            recordedAtEpochMillis = 1_801_000L,
            startedAtEpochMillis = 1_000L,
            endedAtEpochMillis = 1_801_000L,
        )
        val once = DriverOperationsRules.appendRentalActivity(started, period.id, activity)
        val replay = DriverOperationsRules.appendRentalActivity(once, period.id, activity)
        assertEquals(once, replay)

        val overlap = activity.copy(
            id = "00000000-0000-4000-8000-000000000022",
            type = RentalActivityType.SEARCH_WAIT,
            durationMinutes = 10.0,
            startedAtEpochMillis = 1_500_000L,
            endedAtEpochMillis = 2_100_000L,
            recordedAtEpochMillis = 2_100_000L,
        )
        val error = runCatching {
            DriverOperationsRules.appendRentalActivity(once, period.id, overlap)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun legacyDurationOnlyActivitiesMustBeReenteredBeforeTimedActivitiesCanBeAdded() {
        var state = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(), profile(), 1_000L,
        )
        val period = state.rentalPeriods.single()
        val legacy = activity(RentalActivityType.SEARCH_WAIT, 10.0, 601_000L)
        state = DriverOperationsRules.appendRentalActivity(state, period.id, legacy)

        val timed = RentalPeriodActivity(
            id = UUID.randomUUID().toString(),
            type = RentalActivityType.PASSENGER_RIDE,
            durationMinutes = 10.0,
            recordedAtEpochMillis = 1_201_000L,
            startedAtEpochMillis = 601_000L,
            endedAtEpochMillis = 1_201_000L,
        )
        val mixed = runCatching {
            DriverOperationsRules.appendRentalActivity(state, period.id, timed)
        }.exceptionOrNull()
        assertTrue(mixed is IllegalArgumentException)

        state = DriverOperationsRules.removeRentalActivity(state, period.id, legacy.id)
        state = DriverOperationsRules.appendRentalActivity(state, period.id, timed)
        assertEquals(timed, state.rentalPeriods.single().activities.single())
    }

    @Test
    fun intervalDurationMustMatchItsActualWindow() {
        val started = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(), profile(), 1_000L,
        )
        val period = started.rentalPeriods.single()
        val invalid = RentalPeriodActivity(
            id = UUID.randomUUID().toString(),
            type = RentalActivityType.REPOSITION,
            durationMinutes = 20.0,
            recordedAtEpochMillis = 1_501_000L,
            startedAtEpochMillis = 1_000L,
            endedAtEpochMillis = 1_501_000L,
        )
        val error = runCatching {
            DriverOperationsRules.appendRentalActivity(started, period.id, invalid)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun startingPeriodRequiresExplicitRentalModeAndCoverageMinutes() {
        val missingCoverage = profile().copy(shiftCoverageMinutes = null)
        val error = runCatching {
            DriverOperationsRules.startRentalPeriod(
                DriverOperationsState(), missingCoverage, 100L,
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
