package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FleetAppStateMergePolicyTest {
    private val localShift = ShiftSession(
        id = "00000000-0000-0000-0000-000000000301",
        startedAtEpochMillis = 100L,
        endedAtEpochMillis = 200L,
        accumulatedPauseMillis = 0L,
        pauseStartedAtEpochMillis = null,
        lastTransitionAtEpochMillis = 200L,
    )

    @Test
    fun importedShiftsAreAddedWithoutOverwritingLocalIDConflicts() {
        val local = FleetAppState(shiftSessions = listOf(localShift))
        val importedConflict = localShift.copy(accumulatedPauseMillis = 50L)
        val importedNew = ShiftSession(
            id = "00000000-0000-0000-0000-000000000302",
            startedAtEpochMillis = 300L,
            endedAtEpochMillis = 400L,
            accumulatedPauseMillis = 0L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = 400L,
        )
        val localOutcome = RideOutcome(
            id = "00000000-0000-0000-0000-000000000305",
            shiftId = localShift.id,
            provider = RideProvider.UBER,
            completedAtEpochMillis = 150L,
            driverPayoutEgp = 100.0,
            actualDistanceKm = 5.0,
            actualDurationMinutes = 20.0,
            additionalExpenseEgp = 0.0,
        )
        val importedOutcomeConflict = localOutcome.copy(driverPayoutEgp = 999.0)
        val importedOutcome = RideOutcome(
            id = "00000000-0000-0000-0000-000000000306",
            shiftId = importedNew.id,
            provider = RideProvider.DIDI,
            completedAtEpochMillis = 350L,
            driverPayoutEgp = 200.0,
            actualDistanceKm = 10.0,
            actualDurationMinutes = 30.0,
            additionalExpenseEgp = 5.0,
        )
        val localWithOutcome = local.copy(rideOutcomes = listOf(localOutcome))

        val merged = FleetAppStateMergePolicy.merge(
            localWithOutcome,
            FleetAppState(
                shiftSessions = listOf(importedConflict, importedNew),
                rideOutcomes = listOf(importedOutcomeConflict, importedOutcome),
            ),
        )

        assertEquals(2, merged.shiftSessions.size)
        assertEquals(localShift, merged.shiftSessions.first())
        assertEquals(importedNew, merged.shiftSessions.last())
        assertEquals(listOf(localOutcome, importedOutcome), merged.rideOutcomes)
    }

    @Test
    fun twoDifferentOpenShiftsCannotBeMergedIntoOneDeviceState() {
        val openLocal = ShiftSession(
            id = "00000000-0000-0000-0000-000000000303",
            startedAtEpochMillis = 100L,
            endedAtEpochMillis = null,
            accumulatedPauseMillis = 0L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = 100L,
        )
        val openImported = openLocal.copy(id = "00000000-0000-0000-0000-000000000304")
        assertThrows(IllegalArgumentException::class.java) {
            FleetAppStateMergePolicy.merge(
                FleetAppState(shiftSessions = listOf(openLocal)),
                FleetAppState(shiftSessions = listOf(openImported)),
            )
        }
    }

    @Test
    fun duplicateImportedShiftIDsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ShiftSessionMergePolicy.merge(emptyList(), listOf(localShift, localShift))
        }
    }


    @Test
    fun importedOutcomeForUnknownShiftIsRejected() {
        val unknownShiftOutcome = RideOutcome(
            id = "00000000-0000-0000-0000-000000000307",
            shiftId = "00000000-0000-0000-0000-000000000308",
            provider = RideProvider.UBER,
            completedAtEpochMillis = 150L,
            driverPayoutEgp = 50.0,
            actualDistanceKm = 2.0,
            actualDurationMinutes = 5.0,
            additionalExpenseEgp = 0.0,
        )
        assertThrows(IllegalArgumentException::class.java) {
            FleetAppStateMergePolicy.merge(
                FleetAppState(shiftSessions = listOf(localShift)),
                FleetAppState(rideOutcomes = listOf(unknownShiftOutcome)),
            )
        }
    }
}
