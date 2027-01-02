package com.mosaabai.fleetcommander.notifications

import com.mosaabai.fleetcommander.shift.LiveVerdictAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The minutes a notification prints on their own.
 *
 * A driver-app notification often shows only `على بعد 6 د` or `مشوار لمدة 17 د`,
 * without the distance the parser needs to read a leg. Those minutes are the
 * difference between an hourly verdict and "مش متأكد".
 */
class NotificationOfferTimeFactsTest {

    @Test
    fun arabicPickupLineIsReadAsTheApproachLeg() {
        val facts = NotificationOfferTimeFacts.extract(
            title = "عرض رحلة جديدة",
            body = "45.20 ج.م. · على بعد 6 د",
        )
        assertEquals(6.0, facts.pickupEtaMinutes!!, 0.001)
        assertNull(facts.tripDurationMinutes)
    }

    @Test
    fun arabicTripLineIsReadAsThePaidLeg() {
        val facts = NotificationOfferTimeFacts.extract(
            title = null,
            body = "52.00 ج.م. · مشوار لمدة 17 د",
        )
        assertEquals(17.0, facts.tripDurationMinutes!!, 0.001)
        assertNull(facts.pickupEtaMinutes)
    }

    @Test
    fun englishNotificationIsRead() {
        val facts = NotificationOfferTimeFacts.extract(
            title = "New trip request",
            body = "EGP 61.40 · 6 min away · trip 17 min",
        )
        assertEquals(6.0, facts.pickupEtaMinutes!!, 0.001)
        assertEquals(17.0, facts.tripDurationMinutes!!, 0.001)
    }

    @Test
    fun arabicIndicDigitsAreRead() {
        val facts = NotificationOfferTimeFacts.extract(null, "على بعد ٦ د")
        assertEquals(6.0, facts.pickupEtaMinutes!!, 0.001)
    }

    @Test
    fun aCountdownIsNotADuration() {
        val facts = NotificationOfferTimeFacts.extract(
            title = "عرض رحلة",
            body = "العرض ينتهي بعد 5 ث · 5s left · 30 ج.م.",
        )
        assertTrue(facts.isEmpty)
    }

    @Test
    fun anUnlabeledNumberIsNeverTurnedIntoALeg() {
        val facts = NotificationOfferTimeFacts.extract(
            title = "عرض رحلة جديدة",
            body = "6 د · 30 ج.م.",
        )
        assertTrue(facts.isEmpty)
    }

    @Test
    fun aDistanceIsNotReadAsMinutes() {
        val facts = NotificationOfferTimeFacts.extract(
            title = "عرض رحلة",
            body = "على بعد 3.1 كم · 30 ج.م.",
        )
        assertTrue(facts.isEmpty)
    }

    @Test
    fun enrichFillsOnlyTheMissingDurations() {
        val parsed = RideOfferParser.parse(
            provider = RideProvider.UBER,
            title = "New trip request",
            body = "EGP 61.40 · 6 min away · trip 17 min",
            receivedAtEpochMillis = 1_000L,
            stableId = NotificationOfferSource.idFor("abc"),
        )
        assertNotNull(parsed)
        val withTrip = parsed!!.copy(tripDurationMinutes = 21.0)
        val enriched = NotificationOfferTimeFacts.enrich(withTrip, null, "على بعد 4 د")

        assertEquals(4.0, enriched.pickupEtaMinutes!!, 0.001)
        // The parser's own value is never replaced by a second reading.
        assertEquals(21.0, enriched.tripDurationMinutes!!, 0.001)
        assertEquals(withTrip.id, enriched.id)
        assertEquals(withTrip.fareAmount!!, enriched.fareAmount!!, 0.001)
        assertEquals(withTrip.system, enriched.system)
    }

    @Test
    fun enrichLeavesAnEventAloneWhenNothingIsReadable() {
        val parsed = RideOfferParser.parse(
            provider = RideProvider.DIDI,
            title = null,
            body = "عرض رحلة · 45.00 ج.م.",
            receivedAtEpochMillis = 1_000L,
            stableId = NotificationOfferSource.idFor("abc"),
        )
        assertNotNull(parsed)
        assertEquals(parsed, NotificationOfferTimeFacts.enrich(parsed!!, null, "عرض رحلة · 45.00 ج.م."))
    }

    @Test
    fun aFullNotificationKeepsItsParsedLegsAndGainsNothing() {
        val body = "على بعد 6 د (3.1 كم) · مشوار لمدة 17 د (لمسافة 9.9 كم)"
        val parsed = RideOfferParser.parse(
            provider = RideProvider.UBER,
            title = "New trip request",
            body = "EGP 100.16 · $body",
            receivedAtEpochMillis = 1_000L,
            stableId = NotificationOfferSource.idFor("abc"),
        )
        assertNotNull(parsed)
        val enriched = NotificationOfferTimeFacts.enrich(parsed!!, null, body)
        assertEquals(parsed, enriched)
        assertTrue(enriched.hasCompleteLegs)
        assertFalse(NotificationOfferSource.isScreenSourced(enriched))
    }
}
