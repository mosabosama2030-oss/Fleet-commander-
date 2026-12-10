package com.mosaabai.fleetcommander.core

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

        val merged = FleetAppStateMergePolicy.merge(
            local,
            FleetAppState(shiftSessions = listOf(importedConflict, importedNew)),
        )

        assertEquals(2, merged.shiftSessions.size)
        assertEquals(localShift, merged.shiftSessions.first())
        assertEquals(importedNew, merged.shiftSessions.last())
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
}
