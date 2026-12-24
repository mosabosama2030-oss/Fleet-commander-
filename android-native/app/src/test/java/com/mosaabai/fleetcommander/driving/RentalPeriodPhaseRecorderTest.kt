package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.operations.RentalPeriodLedger
import com.mosaabai.fleetcommander.operations.RentalPeriodStatus
import com.mosaabai.fleetcommander.operations.RentalActivityType
import com.mosaabai.fleetcommander.operations.VehicleRentalMode
import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.operations.DriverOperationsState
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RentalPeriodPhaseRecorderTest {
    private fun period(start: Long = 1_000_000L) = RentalPeriodLedger(
        id = "00000000-0000-4000-8000-000000000001",
        mode = VehicleRentalMode.PER_SHIFT,
        amountEgp = 500.0,
        coverageMinutes = 600.0,
        startedAtEpochMillis = start,
    )

    private fun snapshot(
        phase: DrivingPhase,
        start: Long?,
        fix: Long?,
        phaseStartGapCount: Int = 0,
        gapCount: Int = 0,
    ) = DrivingTelemetrySnapshot(
        phase = phase,
        shiftId = "shift-1",
        lastFixEpochMillis = fix,
        phaseStartedAtEpochMillis = start,
        phaseStartGapCountAtStart = if (start == null) null else phaseStartGapCount,
        unobservedGapCount = gapCount,
    )

    @Test
    fun everyExplicitActivityPhaseMapsToTheCorrectRentalType() {
        val expected = listOf(
            DrivingPhase.SEARCHING_EMPTY to RentalActivityType.SEARCH_WAIT,
            DrivingPhase.APPROACHING_PICKUP_UNPAID to RentalActivityType.PICKUP_APPROACH,
            DrivingPhase.PASSENGER_ONBOARD to RentalActivityType.PASSENGER_RIDE,
            DrivingPhase.EMPTY_RETURNING to RentalActivityType.EMPTY_RETURN,
            DrivingPhase.REPOSITIONING to RentalActivityType.REPOSITION,
        )
        expected.forEachIndexed { index, (phase, type) ->
            val start = 1_000_000L + index * 10_000L
            val result = RentalPeriodPhaseRecorder.createActivity(
                snapshot(phase, start, start + 20_000L),
                start + 30_000L,
                period(),
            )!!
            assertEquals(type, result.type)
            assertEquals(start, result.startedAtEpochMillis)
            assertEquals(start + 30_000L, result.endedAtEpochMillis)
            assertEquals(0.5, result.durationMinutes, 0.0001)
        }
    }

    @Test
    fun phaseIsClippedToRentalStartAndFreshGpsWindow() {
        val result = RentalPeriodPhaseRecorder.createActivity(
            snapshot(DrivingPhase.SEARCHING_EMPTY, 900_000L, 1_030_000L),
            1_500_000L,
            period(),
        )!!
        assertEquals(1_000_000L, result.startedAtEpochMillis)
        assertEquals(1_090_000L, result.endedAtEpochMillis)
        assertEquals(1.5, result.durationMinutes, 0.0001)
    }

    @Test
    fun staleGpsUnknownPhaseClosedPeriodAndMissingStartProduceNoActivity() {
        val closed = period().copy(closedAtEpochMillis = 2_000_000L)
        assertNull(RentalPeriodPhaseRecorder.createActivity(
            snapshot(DrivingPhase.SEARCHING_EMPTY, 1_000_000L, 1_000_000L),
            1_100_000L,
            closed,
        ))
        assertNull(RentalPeriodPhaseRecorder.createActivity(
            snapshot(DrivingPhase.UNKNOWN, 1_000_000L, 1_050_000L),
            1_100_000L,
            period(),
        ))
        assertNull(RentalPeriodPhaseRecorder.createActivity(
            snapshot(DrivingPhase.SEARCHING_EMPTY, null, 1_050_000L),
            1_100_000L,
            period(),
        ))
        assertNull(RentalPeriodPhaseRecorder.createActivity(
            snapshot(
                DrivingPhase.SEARCHING_EMPTY,
                1_000_000L,
                1_050_000L,
                phaseStartGapCount = 0,
                gapCount = 1,
            ),
            1_100_000L,
            period(),
        ))
    }

    @Test
    fun gpsPhasesPlusManualIdleReconcileAFullShiftToExactlyOneRentalCharge() {
        val shiftStart = 1_700_000_000_000L
        val profile = VehicleOperatingProfile(
            updatedAtEpochMillis = shiftStart,
            blendedFuelCostEgpPerKm = 1.50,
            rentalPerShiftEgp = 500.0,
            rentalFullDayEgp = 800.0,
            rentalMode = VehicleRentalMode.PER_SHIFT,
            shiftCoverageMinutes = 600.0,
            fullDayCoverageMinutes = 1_440.0,
        )
        var state = DriverOperationsRules.startRentalPeriod(
            DriverOperationsState(),
            profile,
            shiftStart,
        )
        val periodId = state.rentalPeriods.single().id
        val phases = listOf(
            DrivingPhase.SEARCHING_EMPTY,
            DrivingPhase.APPROACHING_PICKUP_UNPAID,
            DrivingPhase.PASSENGER_ONBOARD,
            DrivingPhase.EMPTY_RETURNING,
            DrivingPhase.REPOSITIONING,
        )
        phases.forEachIndexed { index, phase ->
            val start = shiftStart + index * 60L * 60_000L
            val end = start + 60L * 60_000L
            val gpsSnapshot = snapshot(
                phase = phase,
                start = start,
                fix = end - 30_000L,
            )
            val periodBefore = state.rentalPeriods.single()
            val activity = RentalPeriodPhaseRecorder.createActivity(
                gpsSnapshot,
                end,
                periodBefore,
            )!!
            state = DriverOperationsRules.appendRentalActivity(state, periodId, activity)
        }

        val idleStart = shiftStart + 300L * 60_000L
        val shiftEnd = shiftStart + 600L * 60_000L
        val idle = com.mosaabai.fleetcommander.operations.RentalPeriodActivity(
            id = "00000000-0000-4000-8000-000000000099",
            type = RentalActivityType.IDLE_OR_UNUSED,
            durationMinutes = 300.0,
            recordedAtEpochMillis = shiftEnd,
            startedAtEpochMillis = idleStart,
            endedAtEpochMillis = shiftEnd,
        )
        state = DriverOperationsRules.appendRentalActivity(state, periodId, idle)
        state = DriverOperationsRules.closeRentalPeriod(state, periodId, shiftEnd)

        val closed = state.rentalPeriods.single()
        assertEquals(RentalPeriodStatus.CLOSED, closed.status)
        assertEquals(6, closed.activities.size)
        assertEquals(600.0, closed.recordedMinutes, 0.0001)
        assertEquals(0.0, closed.remainingMinutes, 0.0001)
        assertEquals(500.0, closed.allocatedCostEgp!!, 0.0001)
    }

    @Test
    fun eventIdIsStableAcrossRetries() {
        val input = snapshot(DrivingPhase.EMPTY_RETURNING, 1_100_000L, 1_150_000L)
        val one = RentalPeriodPhaseRecorder.createActivity(input, 1_180_000L, period())
        val two = RentalPeriodPhaseRecorder.createActivity(input, 1_180_000L, period())
        assertEquals(one, two)
    }
}
