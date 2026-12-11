package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferProfitabilityPolicyTest {
    private val event = RideOfferEvent(
        id = "offer-1",
        provider = RideProvider.UBER,
        sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = 1_000L,
        fareAmount = 240.0,
        currency = "EGP",
        distanceKm = 12.0,
        distanceMeaning = RideDistanceMeaning.TRIP,
        pickup = "Nasr City",
        destination = "New Cairo",
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
    )

    private val profile = DriverCostProfile(
        fuelPriceEgpPerLiter = 18.0,
        fuelEfficiencyKmPerLiter = 15.0,
        platformFeePercent = 20.0,
        vehicleReserveEgpPerKm = 1.5,
        averageSpeedKmh = 30.0,
        pickupAndWaitBufferMinutes = 4.0,
        otherTripCostEgp = 5.0,
        targetNetEgpPerHour = 180.0,
    )

    @Test
    fun calculatesTransparentNetAndHourlyReturn() {
        val result = RideOfferProfitabilityPolicy.evaluate(
            event = event,
            profile = profile,
            pickupDistanceKm = 6.0,
            tripDistanceKm = 12.0,
        )

        assertTrue(result.isCalculated)
        assertEquals(RideOfferDecision.MEETS_TARGET_FOR_REVIEW, result.decision)
        assertEquals(240.0, result.grossFareEgp!!, 0.001)
        assertEquals(48.0, result.platformFeeEgp!!, 0.001)
        assertEquals(21.6, result.fuelCostEgp!!, 0.001)
        assertEquals(27.0, result.vehicleReserveEgp!!, 0.001)
        assertEquals(5.0, result.otherTripCostEgp!!, 0.001)
        assertEquals(18.0, result.totalDistanceKm!!, 0.001)
        assertEquals(40.0, result.estimatedDurationMinutes!!, 0.001)
        assertEquals(138.4, result.estimatedNetEgp!!, 0.001)
        assertEquals(207.6, result.estimatedNetPerHourEgp!!, 0.001)
    }

    @Test
    fun flagsNonPositiveNetAsNegative() {
        val costlyProfile = profile.copy(
            fuelPriceEgpPerLiter = 40.0,
            platformFeePercent = 80.0,
            vehicleReserveEgpPerKm = 10.0,
        )
        val result = RideOfferProfitabilityPolicy.evaluate(event, costlyProfile, 6.0, 12.0)

        assertEquals(RideOfferDecision.NEGATIVE_NET, result.decision)
        assertTrue(result.estimatedNetEgp!! < 0.0)
    }

    @Test
    fun flagsPositiveRideBelowHourlyTarget() {
        val highTarget = profile.copy(targetNetEgpPerHour = 10_000.0)
        val result = RideOfferProfitabilityPolicy.evaluate(event, highTarget, 6.0, 12.0)

        assertEquals(RideOfferDecision.BELOW_TARGET, result.decision)
        assertTrue(result.estimatedNetEgp!! > 0.0)
    }

    @Test
    fun refusesToCalculateWhenFareCurrencyOrDistancesAreUnknown() {
        val noCurrency = event.copy(currency = null)
        val noFare = event.copy(fareAmount = null)
        val missingDistance = RideOfferProfitabilityPolicy.evaluate(event, profile, null, 12.0)
        val missingFare = RideOfferProfitabilityPolicy.evaluate(noFare, profile, 6.0, 12.0)
        val missingCurrency = RideOfferProfitabilityPolicy.evaluate(noCurrency, profile, 6.0, 12.0)

        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, missingDistance.decision)
        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, missingFare.decision)
        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, missingCurrency.decision)
        assertFalse(missingDistance.missingInputs.isEmpty())
    }

    @Test
    fun refusesInvalidAndMissingDriverAssumptions() {
        val incomplete = profile.copy(
            fuelPriceEgpPerLiter = null,
            platformFeePercent = Double.NaN,
            averageSpeedKmh = 0.0,
        )
        val result = RideOfferProfitabilityPolicy.evaluate(event, incomplete, 6.0, 12.0)

        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, result.decision)
        assertTrue(result.missingInputs.size >= 3)
    }

    @Test
    fun doesNotTreatUnknownDistanceAsEitherLeg() {
        val unknown = event.copy(distanceMeaning = RideDistanceMeaning.UNKNOWN)
        val result = RideOfferProfitabilityPolicy.evaluate(
            unknown,
            profile,
            pickupDistanceKm = null,
            tripDistanceKm = unknown.distanceKm,
        )

        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, result.decision)
        assertTrue(result.missingInputs.any { it.contains("الوصول للراكب") })
    }
}
