package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferDuplicatePolicyTest {
    private fun event(
        id: String, at: Long, provider: RideProvider = RideProvider.UBER,
        fare: Double? = 120.0, distance: Double? = 4.5,
        meaning: RideDistanceMeaning = RideDistanceMeaning.TRIP,
        pickup: String? = "Nasr City", destination: String? = "Dokki",
    ) = RideOfferEvent(
        id, provider, provider.packageName, at, fare,
        if (fare == null) null else "EGP", distance, meaning, pickup, destination,
        if (fare != null && distance != null) RideOfferParseStatus.DETECTED_WITH_DETAILS else RideOfferParseStatus.DETECTED_PARTIAL,
    )

    @Test fun detectsSameOfferAcrossNotificationAndScreenSources() {
        assertTrue(RideOfferDuplicatePolicy.isDuplicate(
            event("screen", 14_000L, pickup = "  NASR   CITY "),
            listOf(event("notification", 10_000L)),
        ))
    }

    @Test fun keepsDifferentProviderOrRoute() {
        val original = event("notification", 10_000L)
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(event("didi", 10_001L, provider = RideProvider.DIDI), listOf(original)))
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(event("route", 10_001L, destination = "Maadi"), listOf(original)))
    }

    @Test fun keepsOldAndOutOfOrderObservationsSeparate() {
        val original = event("old", 10_000L)
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(event("late", 18_001L), listOf(original)))
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(event("out-of-order", 9_999L), listOf(original)))
    }

    @Test fun incompleteOrUnknownDistanceOffersAreNeverCollapsed() {
        val unknown = event("unknown", 10_000L, meaning = RideDistanceMeaning.UNKNOWN)
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(event("screen", 10_100L, meaning = RideDistanceMeaning.UNKNOWN), listOf(unknown)))
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(event("no-route", 10_100L, pickup = null), listOf(event("complete", 10_000L))))
    }

    @Test fun roundsAtPrecisionAndHonorsCustomWindow() {
        val original = event("a", 10_000L, distance = 4.5001)
        val near = event("b", 10_001L, distance = 4.5002)
        assertTrue(RideOfferDuplicatePolicy.isDuplicate(near, listOf(original), windowMillis = 2_000L))
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(near, listOf(original), windowMillis = 0L))
    }

    @Test fun overflowingMoneyOrDistanceValuesAreNotCollapsed() {
        val original = event("extreme", 10_000L, fare = Double.MAX_VALUE)
        val candidate = event("extreme-copy", 10_001L, fare = Double.MAX_VALUE)
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(candidate, listOf(original)))

        val longDistance = event("long-distance", 10_000L, distance = Double.MAX_VALUE)
        val longDistanceCopy = event("long-distance-copy", 10_001L, distance = Double.MAX_VALUE)
        assertFalse(RideOfferDuplicatePolicy.isDuplicate(longDistanceCopy, listOf(longDistance)))
    }
}
