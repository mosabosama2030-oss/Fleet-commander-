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

class ShiftDecisionFactsMapperTest {

    private fun offer(
        fare: Double? = 175.0,
        currency: String? = "EGP",
        distance: Double? = 7.5,
        meaning: RideDistanceMeaning = RideDistanceMeaning.TRIP
    ) = RideOfferEvent(
        id = "offer-abc",
        provider = RideProvider.UBER,
        sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = 1_700_000_000_000L,
        fareAmount = fare,
        currency = currency,
        distanceKm = distance,
        distanceMeaning = meaning,
        pickup = "Nasr City",
        destination = "Downtown",
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS
    )

    private fun profile() = VehicleOperatingProfile(
        fuelConsumptionLitersPer100Km = 9.0,
        fuelPriceEgpPerLiter = 17.0,
        maintenanceCostEgpPerKm = 1.5,
        minimumNetPerHourEgp = 160.0,
        minimumNetPerKmEgp = 12.0,
        updatedAtEpochMillis = 1_700_000_000_000L
    )

    @Test
    fun mapsExplicitEgpFareAndTripDistanceWithNotificationProvenance() {
        val facts = ShiftDecisionFactsMapper.map(
            offer(),
            profile(),
            ShiftManualDecisionInputs(fareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE)
        )

        assertEquals(175.0, facts.notification.fareEgp.value!!, 0.0001)
        assertEquals(ShiftInputSource.NOTIFICATION, facts.notification.fareEgp.source)
        assertEquals(OfferDistanceMeaning.PAID_TRIP, facts.notification.distanceMeaning.value)
        assertEquals(ShiftInputSource.NOTIFICATION, facts.notification.singleDistanceKm.source)
    }

    @Test
    fun nonEgpCurrencyDoesNotBecomeAnEgpFare() {
        val facts = ShiftDecisionFactsMapper.map(
            offer(currency = "USD"),
            profile(),
            ShiftManualDecisionInputs(fareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE)
        )

        assertNull(facts.notification.fareEgp.value)
        assertNull(facts.notification.fareEgp.source)
    }

    @Test
    fun unknownDistanceMeaningIsPreservedAsUnknown() {
        val facts = ShiftDecisionFactsMapper.map(
            offer(meaning = RideDistanceMeaning.UNKNOWN),
            profile(),
            ShiftManualDecisionInputs()
        )

        assertEquals(OfferDistanceMeaning.UNKNOWN, facts.notification.distanceMeaning.value)
    }

    @Test
    fun pickupDistanceMeaningIsMappedWithoutTreatingItAsTripDistance() {
        val facts = ShiftDecisionFactsMapper.map(
            offer(meaning = RideDistanceMeaning.TO_PICKUP),
            profile(),
            ShiftManualDecisionInputs()
        )

        assertEquals(OfferDistanceMeaning.PICKUP_APPROACH, facts.notification.distanceMeaning.value)
    }

    @Test
    fun profileValuesCarryVehicleProfileProvenanceAndMissingFieldsStayNull() {
        val facts = ShiftDecisionFactsMapper.map(offer(), profile(), ShiftManualDecisionInputs())
        val noProfile = ShiftDecisionFactsMapper.map(offer(), null, ShiftManualDecisionInputs())

        assertEquals(9.0, facts.operations.fuelConsumptionLitersPer100Km.value!!, 0.0001)
        assertEquals(
            ShiftInputSource.VEHICLE_PROFILE,
            facts.operations.fuelConsumptionLitersPer100Km.source
        )
        assertNull(noProfile.operations.fuelConsumptionLitersPer100Km.value)
        assertNull(noProfile.operations.fuelConsumptionLitersPer100Km.source)
    }

    @Test
    fun manualInputsCarryManualProvenanceAndNoDefaultCostsAreInvented() {
        val facts = ShiftDecisionFactsMapper.map(
            offer(),
            profile(),
            ShiftManualDecisionInputs(
                fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                commissionPercent = 18.0,
                emptyReturnDistanceKm = 4.0,
                durationMinutes = 32.0,
                otherCostsEgp = 0.0
            )
        )

        assertEquals(18.0, facts.operations.commissionPercent.value!!, 0.0001)
        assertEquals(ShiftInputSource.MANUAL_ENTRY, facts.operations.commissionPercent.source)
        assertEquals(0.0, facts.operations.otherCostEgp.value!!, 0.0001)
        assertEquals(ShiftInputSource.MANUAL_ENTRY, facts.operations.otherCostEgp.source)
        assertTrue(facts.operations.emptyReturnDistanceKm.value == 4.0)
    }

    @Test
    fun offerWithoutDistanceDoesNotInventOne() {
        val facts = ShiftDecisionFactsMapper.map(
            offer(distance = null),
            profile(),
            ShiftManualDecisionInputs()
        )

        assertNull(facts.notification.singleDistanceKm.value)
    }
}
