package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Test

class RideOfferFreshnessPolicyTest {
    private val now = 100_000L
    private fun event(at: Long = now, source: String = RideProvider.UBER.packageName) = RideOfferEvent(
        id = "offer-1", provider = RideProvider.UBER, sourcePackage = source, receivedAtEpochMillis = at,
        fareAmount = 120.0, currency = "EGP", distanceKm = 8.0,
        distanceMeaning = RideDistanceMeaning.TRIP, pickup = null, destination = null,
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
    )

    @Test fun exactMaximumAgeRemainsFresh() {
        assertEquals(RideOfferFreshnessStatus.FRESH, RideOfferFreshnessPolicy.evaluate(event(now - 90_000L), now).status)
    }
    @Test fun ageBeyondMaximumIsStale() {
        assertEquals(RideOfferFreshnessStatus.STALE, RideOfferFreshnessPolicy.evaluate(event(now - 90_001L), now).status)
    }
    @Test fun futureTimestampIsInvalid() {
        assertEquals(RideOfferFreshnessStatus.INVALID, RideOfferFreshnessPolicy.evaluate(event(now + 1L), now).status)
    }
    @Test fun sourcePackageMustMatchDeclaredProvider() {
        assertEquals(RideOfferFreshnessStatus.INVALID, RideOfferFreshnessPolicy.evaluate(event(source = "unexpected.app"), now).status)
    }
    @Test fun nullOfferAndInvalidClockAreRejected() {
        assertEquals(RideOfferFreshnessStatus.STALE, RideOfferFreshnessPolicy.evaluate(null, now).status)
        assertEquals(RideOfferFreshnessStatus.INVALID, RideOfferFreshnessPolicy.evaluate(event(), 0L).status)
    }
}
