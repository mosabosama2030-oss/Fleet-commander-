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
    fun refusesToChooseBetweenMultipleMoneyValues() {
        val event = RideOfferParser.parse(
            sourcePackage = "com.ubercab.driver",
            title = "New trip request",
            body = "EGP 180\\nBonus EGP 25",
            receivedAtEpochMillis = 450L,
            stableId = "ambiguous-fare",
        )

        requireNotNull(event)
        assertNull(event.fareAmount)
        assertNull(event.currency)
    }

    @Test
    fun refusesToAssignTheFirstOfMultipleDistanceValuesToTheWrongLeg() {
        val event = RideOfferParser.parse(
            sourcePackage = "com.didiglobal.driver",
            title = "New ride request",
            body = "Pickup distance 2 km\\nTrip distance 11 km",
            receivedAtEpochMillis = 475L,
            stableId = "ambiguous-distance",
        )

        requireNotNull(event)
        assertNull(event.distanceKm)
        assertEquals(RideDistanceMeaning.UNKNOWN, event.distanceMeaning)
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
}
