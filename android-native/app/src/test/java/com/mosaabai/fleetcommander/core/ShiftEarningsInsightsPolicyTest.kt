package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Test

class ShiftEarningsInsightsPolicyTest {
    private val shift = ShiftSession(
        id = "00000000-0000-0000-0000-000000000501",
        startedAtEpochMillis = 100L,
        endedAtEpochMillis = 3_600_100L,
        accumulatedPauseMillis = 0L,
        pauseStartedAtEpochMillis = null,
        lastTransitionAtEpochMillis = 3_600_100L,
    )

    private val outcomes = listOf(
        RideOutcome(
            id = "00000000-0000-0000-0000-000000000502",
            shiftId = shift.id,
            provider = RideProvider.UBER,
            completedAtEpochMillis = 1_000L,
            driverPayoutEgp = 100.0,
            actualDistanceKm = 10.0,
            actualDurationMinutes = 30.0,
            additionalExpenseEgp = 5.0,
        ),
        RideOutcome(
            id = "00000000-0000-0000-0000-000000000503",
            shiftId = shift.id,
            provider = RideProvider.DIDI,
            completedAtEpochMillis = 2_000L,
            driverPayoutEgp = 200.0,
            actualDistanceKm = 20.0,
            actualDurationMinutes = 60.0,
            additionalExpenseEgp = 10.0,
        ),
    )

    @Test
    fun aggregatesRecordedPayoutDistanceDurationAndAdditionalExpenses() {
        val result = ShiftEarningsInsightsPolicy.summarize(
            shifts = listOf(shift),
            outcomes = outcomes,
            nowEpochMillis = 3_600_100L,
        )
        val summary = result.shiftsNewestFirst.single()

        assertEquals(2, summary.rideCount)
        assertEquals(300.0, summary.driverPayoutTotalEgp, 0.001)
        assertEquals(15.0, summary.additionalExpensesTotalEgp, 0.001)
        assertEquals(285.0, summary.balanceBeforeFuelAndWearEgp, 0.001)
        assertEquals(30.0, summary.actualDistanceTotalKm, 0.001)
        assertEquals(90.0, summary.actualTripDurationTotalMinutes, 0.001)
        assertEquals(150.0, summary.averagePayoutPerRideEgp!!, 0.001)
        assertEquals(300.0, summary.payoutPerActiveShiftHourEgp!!, 0.001)
        assertEquals(300.0, result.totalDriverPayoutEgp, 0.001)
        assertEquals(2, result.totalRideCount)
    }

    @Test
    fun preservesZeroOutcomeShiftsWithoutInventingRevenue() {
        val result = ShiftEarningsInsightsPolicy.summarize(
            shifts = listOf(shift),
            outcomes = emptyList(),
            nowEpochMillis = 3_600_100L,
        )
        val summary = result.shiftsNewestFirst.single()
        assertEquals(0, summary.rideCount)
        assertEquals(0.0, summary.driverPayoutTotalEgp, 0.001)
        assertEquals(null, summary.averagePayoutPerRideEgp)
    }
}
