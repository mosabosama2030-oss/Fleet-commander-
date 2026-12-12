package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RideOfferShiftFactMapperTest {

    private fun event(
        currency: String? = "EGP",
        fare: Double? = 180.0,
        distance: Double? = 7.5,
        meaning: RideDistanceMeaning = RideDistanceMeaning.TRIP
    ) = RideOfferEvent(
        id = "offer-1",
        provider = RideProvider.UBER,
        sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = 10_000L,
        fareAmount = fare,
        currency = currency,
        distanceKm = distance,
        distanceMeaning = meaning,
        pickup = "Nasr City",
        destination = "Downtown",
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS
    )

    @Test
    fun onlyExplicitEgpFareIsUsed() {
        val mapped = RideOfferShiftFactMapper.map(event(currency = "EGP"))

        assertEquals(180.0, mapped.fareEgp.value!!, 0.0001)
        assertEquals(ShiftInputSource.NOTIFICATION, mapped.fareEgp.source)
    }

    @Test
    fun unknownCurrencyDoesNotBecomeEgp() {
        val mapped = RideOfferShiftFactMapper.map(event(currency = null))

        assertNull(mapped.fareEgp.value)
        assertNull(mapped.fareEgp.source)
    }

    @Test
    fun unknownDistanceMeaningRemainsUnknown() {
        val mapped = RideOfferShiftFactMapper.map(
            event(meaning = RideDistanceMeaning.UNKNOWN)
        )

        assertEquals(OfferDistanceMeaning.UNKNOWN, mapped.distanceMeaning.value)
        assertEquals(7.5, mapped.singleDistanceKm.value!!, 0.0001)
    }

    @Test
    fun pickupDistanceIsNotMistakenForPaidTripDistance() {
        val mapped = RideOfferShiftFactMapper.map(
            event(meaning = RideDistanceMeaning.TO_PICKUP)
        )

        assertEquals(OfferDistanceMeaning.PICKUP_APPROACH, mapped.distanceMeaning.value)
    }

    @Test
    fun durationRemainsMissingBecauseCurrentParserDoesNotExtractIt() {
        val mapped = RideOfferShiftFactMapper.map(event())

        assertNull(mapped.estimatedDurationMinutes.value)
        assertNull(mapped.estimatedDurationMinutes.source)
    }
}
