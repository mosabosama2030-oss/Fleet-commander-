package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneRouteFreshnessPolicyTest {
    private val confirmedAt = 100_000L

    private fun route(
        distanceKm: Double? = 3.0,
        durationMinutes: Double? = 12.0,
        at: Long? = confirmedAt,
        now: Long = confirmedAt,
    ) = ZoneRouteFreshnessPolicy.evaluate(distanceKm, durationMinutes, at, now)

    @Test
    fun onlyExplicitlyConfirmedRouteIsUsable() {
        assertTrue(route().isUsable)
        assertEquals(ZoneRouteFreshnessStatus.MISSING, route(at = null).status)
        assertEquals(ZoneRouteFreshnessStatus.MISSING, route(distanceKm = null).status)
        assertEquals(ZoneRouteFreshnessStatus.MISSING, route(durationMinutes = null).status)
    }

    @Test
    fun routeRemainsFreshAtExactTwoMinuteBoundary() {
        assertEquals(
            ZoneRouteFreshnessStatus.READY,
            route(now = confirmedAt + ZoneRouteFreshnessPolicy.MAX_ROUTE_AGE_MILLIS).status,
        )
        assertTrue(route(now = confirmedAt + ZoneRouteFreshnessPolicy.MAX_ROUTE_AGE_MILLIS).isUsable)
    }

    @Test
    fun routeExpiresImmediatelyAfterTwoMinutes() {
        val result = route(now = confirmedAt + ZoneRouteFreshnessPolicy.MAX_ROUTE_AGE_MILLIS + 1L)
        assertEquals(ZoneRouteFreshnessStatus.STALE, result.status)
        assertFalse(result.isUsable)
    }

    @Test
    fun callerCanApplyAStricterFreshnessWindowWithoutChangingTheDefault() {
        val strict = ZoneRouteFreshnessPolicy.evaluate(
            distanceKm = 3.0,
            durationMinutes = 12.0,
            confirmedAtEpochMillis = confirmedAt,
            nowEpochMillis = confirmedAt + 30_001L,
            maximumAgeMillis = 30_000L,
        )
        assertEquals(ZoneRouteFreshnessStatus.STALE, strict.status)
        assertEquals(ZoneRouteFreshnessStatus.READY, route(now = confirmedAt + 30_001L).status)
    }

    @Test
    fun futureTimestampAndInvalidRouteValuesFailClosed() {
        assertEquals(ZoneRouteFreshnessStatus.FUTURE, route(at = confirmedAt + 1L).status)
        assertEquals(ZoneRouteFreshnessStatus.INVALID, route(distanceKm = Double.NaN).status)
        assertEquals(ZoneRouteFreshnessStatus.INVALID, route(durationMinutes = 0.0).status)
        assertEquals(ZoneRouteFreshnessStatus.INVALID, route(distanceKm = 501.0).status)
    }
}
