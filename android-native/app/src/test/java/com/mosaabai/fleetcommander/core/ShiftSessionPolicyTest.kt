package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ShiftSessionPolicyTest {
    private val shiftId = "00000000-0000-0000-0000-000000000101"

    @Test
    fun startCreatesOneOpenShiftAndRejectsSecondOpenShift() {
        val started = ShiftSessionPolicy.start(emptyList(), 1_000L, shiftId)
        assertEquals(1, started.size)
        assertEquals(1_000L, started.single().startedAtEpochMillis)
        assertNull(started.single().endedAtEpochMillis)

        assertThrows(IllegalArgumentException::class.java) {
            ShiftSessionPolicy.start(started, 2_000L, "00000000-0000-0000-0000-000000000102")
        }
    }

    @Test
    fun activeTimeExcludesAnOpenPause() {
        val started = ShiftSessionPolicy.start(emptyList(), 1_000L, shiftId)
        val paused = ShiftSessionPolicy.pause(started, shiftId, 11_000L).single()

        assertEquals(20_000L, ShiftSessionPolicy.wallClockElapsedMillis(paused, 21_000L))
        assertEquals(10_000L, ShiftSessionPolicy.activeElapsedMillis(paused, 21_000L))
    }

    @Test
    fun resumeAccumulatesPauseExactlyOnce() {
        val started = ShiftSessionPolicy.start(emptyList(), 1_000L, shiftId)
        val paused = ShiftSessionPolicy.pause(started, shiftId, 11_000L)
        val resumed = ShiftSessionPolicy.resume(paused, shiftId, 25_000L).single()

        assertEquals(14_000L, resumed.accumulatedPauseMillis)
        assertNull(resumed.pauseStartedAtEpochMillis)
        assertEquals(15_000L, ShiftSessionPolicy.activeElapsedMillis(resumed, 30_000L))
        assertThrows(IllegalArgumentException::class.java) {
            ShiftSessionPolicy.resume(listOf(resumed), shiftId, 31_000L)
        }
    }

    @Test
    fun endingDuringPauseClosesPauseAndPreservesActiveDuration() {
        val started = ShiftSessionPolicy.start(emptyList(), 0L, shiftId)
        val paused = ShiftSessionPolicy.pause(started, shiftId, 10_000L)
        val ended = ShiftSessionPolicy.end(paused, shiftId, 30_000L).single()

        assertEquals(30_000L, ended.endedAtEpochMillis)
        assertEquals(20_000L, ended.accumulatedPauseMillis)
        assertNull(ended.pauseStartedAtEpochMillis)
        assertEquals(10_000L, ShiftSessionPolicy.activeElapsedMillis(ended, 99_000L))
    }

    @Test
    fun invalidOrOutOfOrderTransitionsFailClosed() {
        val started = ShiftSessionPolicy.start(emptyList(), 5_000L, shiftId)
        assertThrows(IllegalArgumentException::class.java) {
            ShiftSessionPolicy.pause(started, shiftId, 4_999L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ShiftSessionPolicy.resume(started, shiftId, 6_000L)
        }
        val paused = ShiftSessionPolicy.pause(started, shiftId, 6_000L)
        assertThrows(IllegalArgumentException::class.java) {
            ShiftSessionPolicy.pause(paused, shiftId, 7_000L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ShiftSessionPolicy.end(paused, shiftId, 5_999L)
        }
    }

    @Test
    fun onlyOneOpenShiftIsAllowedWhenValidatingImportedHistory() {
        val first = ShiftSessionPolicy.start(emptyList(), 1_000L, shiftId).single()
        val second = ShiftSessionPolicy.start(emptyList(), 1_000L, "00000000-0000-0000-0000-000000000102").single()
        assertThrows(IllegalArgumentException::class.java) {
            ShiftSessionRules.validateAll(listOf(first, second))
        }
    }
}
