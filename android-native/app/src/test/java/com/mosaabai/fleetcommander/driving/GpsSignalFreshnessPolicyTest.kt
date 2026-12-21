package com.mosaabai.fleetcommander.driving

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsSignalFreshnessPolicyTest {
    @Test
    fun missingFixIsReportedAsNoFix() {
        assertEquals(
            GpsSignalFreshness(GpsSignalFreshnessStatus.NO_FIX, null),
            GpsSignalFreshnessPolicy.evaluate(null, 100_000L),
        )
    }

    @Test
    fun freshBoundaryIncludesFifteenSeconds() {
        assertEquals(
            GpsSignalFreshness(GpsSignalFreshnessStatus.FRESH, 15_000L),
            GpsSignalFreshnessPolicy.evaluate(85_000L, 100_000L),
        )
    }

    @Test
    fun agingBoundaryIncludesThirtySeconds() {
        assertEquals(
            GpsSignalFreshness(GpsSignalFreshnessStatus.AGING, 30_000L),
            GpsSignalFreshnessPolicy.evaluate(70_000L, 100_000L),
        )
    }

    @Test
    fun signalOlderThanDecisionFreshnessGateIsStale() {
        assertEquals(
            GpsSignalFreshness(GpsSignalFreshnessStatus.STALE, 30_001L),
            GpsSignalFreshnessPolicy.evaluate(69_999L, 100_000L),
        )
    }

    @Test
    fun onlyFreshOrAgingFixesAuthorizeMovementRecommendations() {
        assertTrue(
            GpsSignalFreshnessPolicy.evaluate(85_000L, 100_000L)
                .canAuthorizeMovementRecommendation,
        )
        assertTrue(
            GpsSignalFreshnessPolicy.evaluate(70_000L, 100_000L)
                .canAuthorizeMovementRecommendation,
        )
        assertFalse(
            GpsSignalFreshnessPolicy.evaluate(69_999L, 100_000L)
                .canAuthorizeMovementRecommendation,
        )
        assertFalse(
            GpsSignalFreshnessPolicy.evaluate(null, 100_000L)
                .canAuthorizeMovementRecommendation,
        )
        assertFalse(
            GpsSignalFreshnessPolicy.evaluate(100_001L, 100_000L)
                .canAuthorizeMovementRecommendation,
        )
    }

    @Test
    fun futureOrNonPositiveTimestampsFailClosed() {
        assertEquals(
            GpsSignalFreshness(GpsSignalFreshnessStatus.INVALID_TIME, null),
            GpsSignalFreshnessPolicy.evaluate(100_001L, 100_000L),
        )
        assertEquals(
            GpsSignalFreshness(GpsSignalFreshnessStatus.INVALID_TIME, null),
            GpsSignalFreshnessPolicy.evaluate(0L, 100_000L),
        )
        assertEquals(
            GpsSignalFreshness(GpsSignalFreshnessStatus.INVALID_TIME, null),
            GpsSignalFreshnessPolicy.evaluate(90_000L, 0L),
        )
    }
}
