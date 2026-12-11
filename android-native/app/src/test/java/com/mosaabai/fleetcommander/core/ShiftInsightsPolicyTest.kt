package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShiftInsightsPolicyTest {
    @Test
    fun emptyHistoryReturnsZeroTotalsAndNoAverage() {
        val summary = ShiftInsightsPolicy.summarize(emptyList(), 10_000L)
        assertEquals(0, summary.shiftCount)
        assertEquals(0L, summary.totalWallClockMillis)
        assertEquals(0L, summary.totalActiveMillis)
        assertEquals(0L, summary.totalPausedMillis)
        assertNull(summary.averageCompletedActiveMillis)
    }

    @Test
    fun completedShiftAggregatesElapsedActiveAndPausedTime() {
        val completed = ShiftSession(
            id = "00000000-0000-0000-0000-000000000401",
            startedAtEpochMillis = 1_000L,
            endedAtEpochMillis = 21_000L,
            accumulatedPauseMillis = 5_000L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = 21_000L,
        )
        val summary = ShiftInsightsPolicy.summarize(listOf(completed), 50_000L)
        assertEquals(1, summary.completedShiftCount)
        assertEquals(20_000L, summary.totalWallClockMillis)
        assertEquals(15_000L, summary.totalActiveMillis)
        assertEquals(5_000L, summary.totalPausedMillis)
        assertEquals(15_000L, summary.averageCompletedActiveMillis)
    }

    @Test
    fun openPausedShiftUsesNowWithoutCountingCurrentBreakAsWork() {
        val paused = ShiftSession(
            id = "00000000-0000-0000-0000-000000000402",
            startedAtEpochMillis = 1_000L,
            endedAtEpochMillis = null,
            accumulatedPauseMillis = 2_000L,
            pauseStartedAtEpochMillis = 8_000L,
            lastTransitionAtEpochMillis = 8_000L,
        )
        val summary = ShiftInsightsPolicy.summarize(listOf(paused), 18_000L)
        assertEquals(1, summary.openShiftCount)
        assertEquals(17_000L, summary.totalWallClockMillis)
        assertEquals(5_000L, summary.totalActiveMillis)
        assertEquals(12_000L, summary.totalPausedMillis)
        assertNull(summary.averageCompletedActiveMillis)
    }

    @Test
    fun runningShiftDoesNotLoseActiveTimeWhenWallClockMovesBeforeLastResume() {
        val resumed = ShiftSession(
            id = "00000000-0000-0000-0000-000000000406",
            startedAtEpochMillis = 1_000L,
            endedAtEpochMillis = null,
            accumulatedPauseMillis = 5_000L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = 7_000L,
        )

        val summary = ShiftInsightsPolicy.summarize(listOf(resumed), 6_000L)

        assertEquals(6_000L, summary.totalWallClockMillis)
        assertEquals(1_000L, summary.totalActiveMillis)
        assertEquals(5_000L, summary.totalPausedMillis)
    }

    @Test
    fun averageUsesOnlyCompletedShiftsAndHistoryIsNewestFirst() {
        val first = ShiftSession(
            id = "00000000-0000-0000-0000-000000000403",
            startedAtEpochMillis = 1_000L,
            endedAtEpochMillis = 11_000L,
            accumulatedPauseMillis = 0L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = 11_000L,
        )
        val second = ShiftSession(
            id = "00000000-0000-0000-0000-000000000404",
            startedAtEpochMillis = 20_000L,
            endedAtEpochMillis = 40_000L,
            accumulatedPauseMillis = 5_000L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = 40_000L,
        )
        val open = ShiftSession(
            id = "00000000-0000-0000-0000-000000000405",
            startedAtEpochMillis = 50_000L,
            endedAtEpochMillis = null,
            accumulatedPauseMillis = 0L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = 50_000L,
        )
        val summary = ShiftInsightsPolicy.summarize(listOf(first, second, open), 55_000L)
        assertEquals(3, summary.shiftCount)
        assertEquals(2, summary.completedShiftCount)
        assertEquals(12_500L, summary.averageCompletedActiveMillis)
        assertEquals(open.id, summary.newestFirst.first().id)
        assertEquals(second.id, summary.newestFirst[1].id)
        assertEquals(first.id, summary.newestFirst.last().id)
    }
}
