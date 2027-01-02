package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferParserTest {
    @Test
    fun parsesUberEnglishFareDistanceAndLabeledRoute() {
        val event = RideOfferParser.parse(
            sourcePackage = "com.ubercab.driver",
            title = "New trip request",
            body = "EGP 165.50\nPickup: Nasr City\nDropoff: New Cairo\nTrip distance 12.4 km",
            receivedAtEpochMillis = 100L,
            stableId = "uber-event-1",
        )

        requireNotNull(event)
        assertEquals(RideProvider.UBER, event.provider)
        assertEquals(165.50, event.fareAmount!!, 0.001)
        assertEquals("EGP", event.currency)
        assertEquals(12.4, event.distanceKm!!, 0.001)
        assertEquals(RideDistanceMeaning.TRIP, event.distanceMeaning)
        assertEquals("Nasr City", event.pickup)
        assertEquals("New Cairo", event.destination)
        assertEquals(RideOfferParseStatus.DETECTED_WITH_DETAILS, event.parseStatus)
    }

    @Test
    fun parsesArabicDigitsAndCurrencyWithoutGuessingDistanceMeaning() {
        val event = RideOfferParser.parse(
            sourcePackage = "com.didiglobal.driver",
            title = "طلب رحلة جديدة",
            body = "١٨٠ جنيه\nمن مدينة نصر إلى التجمع الخامس\nالمسافة ٨٫٥ كم",
            receivedAtEpochMillis = 200L,
            stableId = "didi-event-1",
        )

        requireNotNull(event)
        assertEquals(RideProvider.DIDI, event.provider)
        assertEquals(180.0, event.fareAmount!!, 0.001)
        assertEquals("EGP", event.currency)
        assertEquals(8.5, event.distanceKm!!, 0.001)
        assertEquals(RideDistanceMeaning.UNKNOWN, event.distanceMeaning)
        assertEquals("مدينة نصر", event.pickup)
        assertEquals("التجمع الخامس", event.destination)
    }

    @Test
    fun recognizesPickupDistanceSeparately() {
        val event = RideOfferParser.parse(
            sourcePackage = "com.didiglobal.driver",
            title = "New ride request",
            body = "Pickup distance 2.3 km",
            receivedAtEpochMillis = 300L,
            stableId = "didi-event-2",
        )

        requireNotNull(event)
        assertEquals(2.3, event.distanceKm!!, 0.001)
        assertEquals(RideDistanceMeaning.TO_PICKUP, event.distanceMeaning)
    }

    @Test
    fun screenContextRecognizesOnlyStructuredRideOffers() {
        val event = RideOfferParser.parse(
            sourcePackage = "com.ubercab.driver",
            title = null,
            body = "EGP 92.00\nPickup: Nasr City\nDropoff: Dokki\n3.8 km\nAccept",
            receivedAtEpochMillis = 600L,
            stableId = "screen-offer-1",
            screenContext = true,
        )

        requireNotNull(event)
        assertEquals(92.0, event.fareAmount!!, 0.001)
        assertEquals(3.8, event.distanceKm!!, 0.001)
        assertEquals("Nasr City", event.pickup)
        assertEquals("Dokki", event.destination)

        assertNull(
            RideOfferParser.parse(
                sourcePackage = "com.ubercab.driver",
                title = null,
                body = "EGP 92.00\n3.8 km\nSome unrelated account screen",
                receivedAtEpochMillis = 601L,
                stableId = "screen-not-offer",
                screenContext = true,
            ),
        )
    }

    @Test
    fun ignoresUnapprovedPackagesAndOrdinaryNotifications() {
        assertNull(
            RideOfferParser.parse(
                sourcePackage = "com.whatsapp",
                title = "New trip request",
                body = "EGP 200",
                receivedAtEpochMillis = 400L,
                stableId = "not-allowed",
            ),
        )
        assertNull(
            RideOfferParser.parse(
                sourcePackage = "com.ubercab.driver",
                title = "New message",
                body = "Your passenger sent a message",
                receivedAtEpochMillis = 400L,
                stableId = "not-a-trip",
            ),
        )
    }

    @Test
    fun incompleteRideNotificationIsRetainedAsPartialRatherThanInvented() {
        val event = RideOfferParser.parse(
            sourcePackage = "com.ubercab.driver",
            title = "New trip request",
            body = "A rider is requesting a trip",
            receivedAtEpochMillis = 500L,
            stableId = "partial",
        )

        requireNotNull(event)
        assertEquals(RideOfferParseStatus.DETECTED_PARTIAL, event.parseStatus)
        assertNull(event.fareAmount)
        assertNull(event.distanceKm)
        assertNull(event.pickup)
        assertNull(event.destination)
        assertFalse(event.sourcePackage.isBlank())
        assertTrue(event.id.isNotBlank())
    }

    @Test
    fun aScreenOfferThatHasNotPaintedItsPriceStillParses() {
        val text = """
            4 د (1.2 كم)
            11 د (5.4 كم)
            قبول
        """.trimIndent()
        val offers = RideOfferParser.parseAll(
            provider = RideProvider.UBER,
            title = null,
            body = text,
            receivedAtEpochMillis = 900L,
            stableId = "price-less-screen",
            screenContext = true,
        )
        val offer = offers.single()
        assertNull(offer.fareAmount)
        assertEquals(1.2, offer.pickupDistanceKm!!, 0.001)
        assertEquals(5.4, offer.tripDistanceKm!!, 0.001)
        assertEquals(RideOfferParseStatus.DETECTED_WITH_DETAILS, offer.parseStatus)
    }
}
