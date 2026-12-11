package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        uberPlatformFeePercent = 20.0,
        didiPlatformFeePercent = 17.5,
        vehicleReserveEgpPerKm = 1.5,
        averageSpeedKmh = 30.0,
        additionalWaitBufferMinutes = 4.0,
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
            fareAmountBasis = FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE,
            emptyRepositionDistanceKm = 0.0,
        )

        assertTrue(result.isCalculated)
        assertEquals(RideOfferDecision.MEETS_TARGET_FOR_REVIEW, result.decision)
        assertEquals(240.0, result.fareAmountEgp!!, 0.001)
        assertEquals(48.0, result.platformFeeEgp!!, 0.001)
        assertEquals(21.6, result.fuelCostEgp!!, 0.001)
        assertEquals(27.0, result.vehicleReserveEgp!!, 0.001)
        assertEquals(101.6, result.totalOperatingCostEgp!!, 0.001)
        assertEquals(6.0, result.pickupDistanceKm!!, 0.001)
        assertEquals(12.0, result.tripDistanceKm!!, 0.001)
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
            uberPlatformFeePercent = 80.0,
            vehicleReserveEgpPerKm = 10.0,
        )
        val result = RideOfferProfitabilityPolicy.evaluate(
            event, costlyProfile, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )

        assertEquals(RideOfferDecision.NEGATIVE_NET, result.decision)
        assertTrue(result.estimatedNetEgp!! < 0.0)
    }

    @Test
    fun flagsPositiveRideBelowHourlyTarget() {
        val highTarget = profile.copy(targetNetEgpPerHour = 10_000.0)
        val result = RideOfferProfitabilityPolicy.evaluate(
            event, highTarget, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )

        assertEquals(RideOfferDecision.BELOW_TARGET, result.decision)
        assertTrue(result.estimatedNetEgp!! > 0.0)
    }

    @Test
    fun refusesToCalculateWhenFareCurrencyOrDistancesAreUnknown() {
        val noCurrency = event.copy(currency = null)
        val noFare = event.copy(fareAmount = null)
        val missingDistance = RideOfferProfitabilityPolicy.evaluate(
            event, profile, null, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )
        val missingFare = RideOfferProfitabilityPolicy.evaluate(
            noFare, profile, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )
        val missingCurrency = RideOfferProfitabilityPolicy.evaluate(
            noCurrency, profile, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )

        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, missingDistance.decision)
        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, missingFare.decision)
        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, missingCurrency.decision)
        assertFalse(missingDistance.missingInputs.isEmpty())
    }

    @Test
    fun refusesInvalidAndMissingDriverAssumptions() {
        val incomplete = profile.copy(
            fuelPriceEgpPerLiter = null,
            uberPlatformFeePercent = Double.NaN,
            averageSpeedKmh = 0.0,
        )
        val result = RideOfferProfitabilityPolicy.evaluate(
            event, incomplete, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )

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
            tripDistanceKm = null,
            fareAmountBasis = FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE,
            emptyRepositionDistanceKm = 0.0,
        )

        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, result.decision)
        assertTrue(result.missingInputs.any { it.contains("الوصول للراكب") })
        assertTrue(result.missingInputs.any { it.contains("مع الراكب") })
    }

    @Test
    fun requiresTheFareBasisToAvoidDoubleDeductingPlatformFees() {
        val unconfirmed = RideOfferProfitabilityPolicy.evaluate(
            event, profile, 6.0, 12.0,
            FareAmountBasis.UNCONFIRMED, 0.0,
        )
        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, unconfirmed.decision)
        assertTrue(unconfirmed.missingInputs.any { it.contains("طبيعة") })
    }

    @Test
    fun doesNotDeductPlatformFeeTwiceWhenFareIsDriverPayout() {
        val noPlatformSetting = profile.copy(uberPlatformFeePercent = null)
        val result = RideOfferProfitabilityPolicy.evaluate(
            event, noPlatformSetting, 6.0, 12.0,
            FareAmountBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE, 0.0,
        )

        assertEquals(RideOfferDecision.MEETS_TARGET_FOR_REVIEW, result.decision)
        assertEquals(240.0, result.fareAmountEgp!!, 0.001)
        assertEquals(0.0, result.platformFeeEgp!!, 0.001)
        assertEquals(186.4, result.estimatedNetEgp!!, 0.001)
        assertEquals(279.6, result.estimatedNetPerHourEgp!!, 0.001)
    }

    @Test
    fun requiresExplicitEmptyRepositionDistanceAndIncludesItInCostAndTime() {
        val missingReposition = RideOfferProfitabilityPolicy.evaluate(
            event, profile, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, null,
        )
        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, missingReposition.decision)
        assertTrue(missingReposition.missingInputs.any { it.contains("التحرك الفارغ") })

        val withReposition = RideOfferProfitabilityPolicy.evaluate(
            event, profile, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 4.0,
        )
        assertEquals(22.0, withReposition.totalDistanceKm!!, 0.001)
        assertEquals(4.0, withReposition.repositionDistanceKm!!, 0.001)
        assertEquals(26.4, withReposition.fuelCostEgp!!, 0.001)
        assertEquals(33.0, withReposition.vehicleReserveEgp!!, 0.001)
        assertEquals(48.0, withReposition.estimatedDurationMinutes!!, 0.001)
        assertEquals(112.4, withReposition.totalOperatingCostEgp!!, 0.001)
        assertEquals(127.6, withReposition.estimatedNetEgp!!, 0.001)
        assertEquals(159.5, withReposition.estimatedNetPerHourEgp!!, 0.001)
        assertEquals(RideOfferDecision.BELOW_TARGET, withReposition.decision)
    }
}


    @Test
    fun usesTheCorrectProviderSpecificCommission() {
        val didiEvent = event.copy(
            provider = RideProvider.DIDI,
            sourcePackage = RideProvider.DIDI.packageName,
        )
        val result = RideOfferProfitabilityPolicy.evaluate(
            didiEvent, profile, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )

        assertEquals(42.0, result.platformFeeEgp!!, 0.001)
        assertEquals(144.4, result.estimatedNetEgp!!, 0.001)
    }

    @Test
    fun rejectsCommissionOutsideProviderRateBounds() {
        val invalid = profile.copy(uberPlatformFeePercent = 100.01)
        val result = RideOfferProfitabilityPolicy.evaluate(
            event, invalid, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )

        assertEquals(RideOfferDecision.INSUFFICIENT_DATA, result.decision)
        assertTrue(result.missingInputs.any { it.contains("Uber") })
    }

    @Test
    fun calculatesAtTheExactHourlyTargetBoundary() {
        val exactTarget = profile.copy(targetNetEgpPerHour = 207.6)
        val result = RideOfferProfitabilityPolicy.evaluate(
            event, exactTarget, 6.0, 12.0,
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE, 0.0,
        )

        assertEquals(RideOfferDecision.MEETS_TARGET_FOR_REVIEW, result.decision)
    }
