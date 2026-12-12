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

    private fun event(
        currency: String? = "EGP",
        fare: Double? = 180.0,
        distance: Double? = 7.5,
        meaning: RideDistanceMeaning = RideDistanceMeaning.TRIP
    ) = RideOfferEvent(
        id = "offer-1",
        provider = RideProvider.UBER,
        sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = 1000L,
        fareAmount = fare,
        currency = currency,
        distanceKm = distance,
        distanceMeaning = meaning,
        pickup = "Nasr City",
        destination = "Downtown",
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS
    )

    @Test
    fun usesOnlyExplicitEgpFareFromNotification() {
        val facts = RideOfferShiftAdapter.notificationFacts(event(currency = "EGP"))
        assertEquals(180.0, facts.fareEgp.value!!, 0.0001)
        assertEquals(ShiftInputSource.NOTIFICATION, facts.fareEgp.source)

        val unknownCurrency = RideOfferShiftAdapter.notificationFacts(event(currency = null))
        assertNull(unknownCurrency.fareEgp.value)
        assertNull(unknownCurrency.fareEgp.source)
    }

    @Test
    fun mapsPickupAndTripDistanceMeaningsWithoutGuessing() {
        val pickup = RideOfferShiftAdapter.notificationFacts(
            event(meaning = RideDistanceMeaning.TO_PICKUP)
        )
        assertEquals(OfferDistanceMeaning.PICKUP_APPROACH, pickup.distanceMeaning.value)

        val trip = RideOfferShiftAdapter.notificationFacts(
            event(meaning = RideDistanceMeaning.TRIP)
        )
        assertEquals(OfferDistanceMeaning.PAID_TRIP, trip.distanceMeaning.value)

        val unknown = RideOfferShiftAdapter.notificationFacts(
            event(meaning = RideDistanceMeaning.UNKNOWN)
        )
        assertEquals(OfferDistanceMeaning.UNKNOWN, unknown.distanceMeaning.value)
    }

    @Test
    fun nullNotificationDistanceStaysUnknown() {
        val facts = RideOfferShiftAdapter.notificationFacts(event(distance = null))
        assertNull(facts.singleDistanceKm.value)
        assertNull(facts.singleDistanceKm.source)
    }

    @Test
    fun mapsVehicleProfileFieldsWithVehicleProfileProvenance() {
        val profile = VehicleOperatingProfile(
            fuelConsumptionLitersPer100Km = 8.5,
            fuelPriceEgpPerLiter = 17.0,
            maintenanceCostEgpPerKm = 0.8,
            minimumNetPerHourEgp = 120.0,
            minimumNetPerKmEgp = 10.0,
            updatedAtEpochMillis = 1L
        )

        val operations = RideOfferShiftAdapter.operationalFacts(
            profile,
            LiveShiftManualInputs()
        )

        assertEquals(8.5, operations.fuelConsumptionLitersPer100Km.value!!, 0.0001)
        assertEquals(
            ShiftInputSource.VEHICLE_PROFILE,
            operations.fuelConsumptionLitersPer100Km.source
        )
        assertEquals(
            ShiftInputSource.VEHICLE_PROFILE,
            operations.minimumNetPerHourEgp.source
        )
    }

    @Test
    fun missingProfileValuesAreNotConvertedToZero() {
        val operations = RideOfferShiftAdapter.operationalFacts(
            profile = null,
            manual = LiveShiftManualInputs()
        )

        assertNull(operations.fuelConsumptionLitersPer100Km.value)
        assertNull(operations.fuelPriceEgpPerLiter.value)
        assertNull(operations.minimumNetPerKmEgp.value)
    }

    @Test
    fun manualOverridesRetainManualProvenanceAndUnknownsRemainMissing() {
        val manual = LiveShiftManualInputs(
            fareOverrideEgp = SourcedValue(210.0, ShiftInputSource.MANUAL_ENTRY),
            emptyReturnDistanceKm = SourcedValue(4.0, ShiftInputSource.MANUAL_ENTRY)
        )
        val operations = RideOfferShiftAdapter.operationalFacts(null, manual)

        assertEquals(210.0, operations.fareManualOverrideEgp.value!!, 0.0001)
        assertEquals(ShiftInputSource.MANUAL_ENTRY, operations.fareManualOverrideEgp.source)
        assertEquals(4.0, operations.emptyReturnDistanceKm.value!!, 0.0001)
        assertNull(operations.durationManualMinutes.value)
        assertNull(operations.otherCostEgp.value)
    }

    @Test
    fun parserDurationIsNotInvented() {
        val facts = RideOfferShiftAdapter.notificationFacts(event())
        assertNull(facts.estimatedDurationMinutes.value)
        assertTrue(facts.estimatedDurationMinutes.source == null)
    }
}
