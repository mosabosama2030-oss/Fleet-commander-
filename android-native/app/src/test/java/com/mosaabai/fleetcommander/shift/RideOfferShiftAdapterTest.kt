package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferShiftAdapterTest {

    private val profile = VehicleOperatingProfile(
        fuelConsumptionLitersPer100Km = 10.0,
        fuelPriceEgpPerLiter = 20.0,
        maintenanceCostEgpPerKm = 1.0,
        minimumNetPerHourEgp = 100.0,
        minimumNetPerKmEgp = 10.0,
        updatedAtEpochMillis = 1L
    )

    private fun offer(
        fare: Double? = 200.0,
        currency: String? = "EGP",
        distance: Double? = 8.0,
        meaning: RideDistanceMeaning = RideDistanceMeaning.TRIP
    ) = RideOfferEvent(
        id = "test-offer-id",
        provider = RideProvider.UBER,
        sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = 1L,
        fareAmount = fare,
        currency = currency,
        distanceKm = distance,
        distanceMeaning = meaning,
        pickup = null,
        destination = null,
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS
    )

    private val completeManual = ShiftManualEntry(
        fareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
        pickupDistanceKm = 2.0,
        emptyReturnDistanceKm = 2.0,
        durationMinutes = 60.0,
        otherCostEgp = 0.0
    )

    @Test
    fun mapsEgpFareAndTripDistanceFromRealNotificationModel() {
        val result = RideOfferShiftAdapter.evaluate(offer(), profile, completeManual)

        assertEquals(ShiftRecommendation.ACCEPT, result.recommendation)
        assertEquals(12.0, result.totalDistanceKm!!, 0.0001)
        assertEquals(ShiftInputSource.NOTIFICATION, result.provenance["fareEgp"])
        assertEquals(ShiftInputSource.NOTIFICATION, result.provenance["tripDistanceKm"])
        assertEquals(ShiftInputSource.VEHICLE_PROFILE, result.provenance["fuelPriceEgpPerLiter"])
    }

    @Test
    fun unknownDistanceMeaningDoesNotPopulateEitherDistanceLeg() {
        val result = RideOfferShiftAdapter.evaluate(
            offer(meaning = RideDistanceMeaning.UNKNOWN),
            profile,
            completeManual
        )

        assertEquals(ShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("tripDistanceKm"))
        assertNull(result.netEgp)
    }

    @Test
    fun pickupDistanceMeaningMapsOnlyToPickupLeg() {
        val result = RideOfferShiftAdapter.evaluate(
            offer(meaning = RideDistanceMeaning.TO_PICKUP),
            profile,
            completeManual.copy(pickupDistanceKm = null)
        )

        assertEquals(ShiftInputSource.NOTIFICATION, result.provenance["pickupDistanceKm"])
        assertTrue(result.missingFields.contains("tripDistanceKm"))
    }

    @Test
    fun nonEgpNotificationFareIsNotUsedAsEgp() {
        val result = RideOfferShiftAdapter.evaluate(
            offer(currency = "USD"),
            profile,
            completeManual
        )

        assertTrue(result.missingFields.contains("fareEgp"))
    }

    @Test
    fun absentVehicleProfileValuesRemainMissing() {
        val result = RideOfferShiftAdapter.evaluate(
            offer(),
            null,
            completeManual
        )

        assertTrue(result.missingFields.contains("fuelConsumptionLitersPer100Km"))
        assertTrue(result.missingFields.contains("minimumNetPerHourEgp"))
    }

    @Test
    fun grossFareRequiresAnExplicitCommissionValue() {
        val result = RideOfferShiftAdapter.evaluate(
            offer(),
            profile,
            completeManual.copy(
                fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                commissionPercent = null
            )
        )

        assertEquals(ShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("commissionPercent"))
    }

    @Test
    fun manualTripOverrideTakesPrecedenceOverNotificationDistance() {
        val result = RideOfferShiftAdapter.evaluate(
            offer(distance = 8.0),
            profile,
            completeManual.copy(tripDistanceKm = 11.0)
        )

        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["tripDistanceKm"])
        assertEquals(15.0, result.totalDistanceKm!!, 0.0001)
    }
}
