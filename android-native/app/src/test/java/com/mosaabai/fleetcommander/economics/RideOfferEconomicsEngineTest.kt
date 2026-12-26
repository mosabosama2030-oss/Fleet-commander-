package com.mosaabai.fleetcommander.economics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferEconomicsEngineTest {
    private fun completeInput(
        fare: Double? = 200.0,
        pickupKm: Double? = 2.0,
        tripKm: Double? = 10.0,
        minutes: Double? = 40.0,
        consumption: Double? = 8.0,
        fuelPrice: Double? = 20.0,
        feePercent: Double? = 20.0,
        fareBasis: RideOfferFareBasis? = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE,
        maintenancePerKm: Double? = 2.0,
        otherCosts: Double? = 0.0,
        minimumPerHour: Double? = 150.0,
        minimumPerKm: Double? = 8.0,
        emptyReturnKm: Double? = 0.0,
        blendedFuel: Double? = null,
        rental: Double? = 0.0,
    ) = RideOfferEconomicsInput(
        fareEgp = fare,
        fareBasis = fareBasis,
        pickupDistanceKm = pickupKm,
        tripDistanceKm = tripKm,
        emptyReturnDistanceKm = emptyReturnKm,
        estimatedMinutes = minutes,
        fuelConsumptionLitersPer100Km = consumption,
        fuelPriceEgpPerLiter = fuelPrice,
        platformFeePercent = feePercent,
        maintenanceCostEgpPerKm = maintenancePerKm,
        otherCostsEgp = otherCosts,
        minimumNetPerHourEgp = minimumPerHour,
        minimumNetPerKmEgp = minimumPerKm,
        blendedFuelCostEgpPerKm = blendedFuel,
        allocatedRentalCostEgp = rental,
    )

    @Test
    fun completeOfferCalculatesTransparentCostsAndAcceptsWhenBothTargetsPass() {
        val result = RideOfferEconomicsEngine.evaluate(completeInput())

        assertEquals(RideOfferDecision.ACCEPT, result.decision)
        assertEquals(40.0, result.platformFeeEgp!!, 0.0001)
        assertEquals(19.2, result.fuelCostEgp!!, 0.0001)
        assertEquals(24.0, result.maintenanceCostEgp!!, 0.0001)
        assertEquals(83.2, result.totalCostEgp!!, 0.0001)
        assertEquals(160.0, result.driverPayoutBeforeCostsEgp!!, 0.0001)
        assertEquals(116.8, result.netEarningsEgp!!, 0.0001)
        assertEquals(12.0, result.totalDistanceKm!!, 0.0001)
        assertEquals(175.2, result.netPerHourEgp!!, 0.0001)
        assertEquals(9.733333, result.netPerKmEgp!!, 0.0001)
    }

    @Test
    fun blendedFuelAndRentalAreIncludedInOfferDecisionWithoutLiquidFuelPair() {
        val result = RideOfferEconomicsEngine.evaluate(
            completeInput(
                fare = 250.0,
                pickupKm = 2.0,
                tripKm = 10.0,
                minutes = 40.0,
                consumption = null,
                fuelPrice = null,
                feePercent = null,
                fareBasis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
                maintenancePerKm = 2.0,
                otherCosts = 0.0,
                minimumPerHour = 0.0,
                minimumPerKm = 0.0,
                emptyReturnKm = 5.0,
                blendedFuel = 1.50,
                rental = 25.0,
            )
        )
        assertEquals(RideOfferDecision.ACCEPT, result.decision)
        assertEquals(25.5, result.fuelCostEgp!!, 0.0001)
        assertEquals(25.0, result.rentalCostEgp!!, 0.0001)
        assertEquals(34.0, result.maintenanceCostEgp!!, 0.0001)
        assertEquals(165.5, result.netEarningsEgp!!, 0.0001)
    }

    @Test
    fun missingEmptyReturnDistanceNeverProducesAnAcceptDecision() {
        val result = RideOfferEconomicsEngine.evaluate(completeInput(emptyReturnKm = null))

        assertEquals(RideOfferDecision.NEEDS_DATA, result.decision)
        assertTrue(result.missingInputs.contains("emptyReturnDistanceKm"))
        assertEquals(null, result.netEarningsEgp)
    }

    @Test
    fun confirmedEmptyReturnDistanceIsIncludedInFuelWearAndNetPerKm() {
        val result = RideOfferEconomicsEngine.evaluate(
            completeInput(
                emptyReturnKm = 5.0,
                minimumPerHour = 0.0,
                minimumPerKm = 0.0,
            )
        )

        assertEquals(RideOfferDecision.ACCEPT, result.decision)
        assertEquals(17.0, result.totalDistanceKm!!, 0.0001)
        assertEquals(27.2, result.fuelCostEgp!!, 0.0001)
        assertEquals(34.0, result.maintenanceCostEgp!!, 0.0001)
        assertEquals(98.8, result.netEarningsEgp!!, 0.0001)
        assertEquals(98.8 / 17.0, result.netPerKmEgp!!, 0.0001)
    }

    @Test
    fun missingTripDistanceNeverProducesAnAcceptDecision() {
        val result = RideOfferEconomicsEngine.evaluate(completeInput(tripKm = null))

        assertEquals(RideOfferDecision.NEEDS_DATA, result.decision)
        assertTrue(result.missingInputs.contains("tripDistanceKm"))
        assertEquals(null, result.netEarningsEgp)
    }

    @Test
    fun aDistanceWithoutMeaningMustNotBeSilentlyCombined() {
        // The caller must supply separate pickup and trip distances; the engine
        // intentionally has no ambiguous "one distance" input.
        val result = RideOfferEconomicsEngine.evaluate(completeInput(pickupKm = null))

        assertEquals(RideOfferDecision.NEEDS_DATA, result.decision)
        assertTrue(result.missingInputs.contains("pickupDistanceKm"))
    }

    @Test
    fun negativeNetRevenueMeansSkip() {
        val result = RideOfferEconomicsEngine.evaluate(
            completeInput(consumption = 20.0, fuelPrice = 100.0),
        )

        assertEquals(RideOfferDecision.SKIP, result.decision)
        assertTrue(result.netEarningsEgp!! < 0.0)
    }

    @Test
    fun positiveButBelowTargetMeansWaitNotAccept() {
        val result = RideOfferEconomicsEngine.evaluate(
            completeInput(minimumPerHour = 250.0, minimumPerKm = 12.0),
        )

        assertEquals(RideOfferDecision.WAIT, result.decision)
        assertTrue(result.netEarningsEgp!! > 0.0)
    }

    @Test
    fun feeOutsideZeroToOneHundredIsRejected() {
        val result = RideOfferEconomicsEngine.evaluate(completeInput(feePercent = 120.0))

        assertEquals(RideOfferDecision.INVALID_INPUT, result.decision)
        assertFalse(result.validationErrors.isEmpty())
    }

    @Test
    fun driverPayoutFareDoesNotHavePlatformFeeDeductedTwice() {
        val result = RideOfferEconomicsEngine.evaluate(
            completeInput(fareBasis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE),
        )

        assertEquals(0.0, result.platformFeeEgp!!, 0.0001)
        assertEquals(200.0, result.driverPayoutBeforeCostsEgp!!, 0.0001)
        assertEquals(156.8, result.netEarningsEgp!!, 0.0001)
    }

    @Test
    fun grossFareRequiresExplicitPlatformFeePercentButDriverPayoutDoesNot() {
        val gross = RideOfferEconomicsEngine.evaluate(completeInput(feePercent = null))
        val payout = RideOfferEconomicsEngine.evaluate(
            completeInput(
                fareBasis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
                feePercent = null,
            ),
        )

        assertEquals(RideOfferDecision.NEEDS_DATA, gross.decision)
        assertTrue(gross.missingInputs.contains("platformFeePercent"))
        assertEquals(RideOfferDecision.ACCEPT, payout.decision)
    }

    @Test
    fun otherCostsAreIncludedInNetRevenue() {
        val result = RideOfferEconomicsEngine.evaluate(completeInput(otherCosts = 15.0))

        assertEquals(15.0, result.otherCostsEgp!!, 0.0001)
        assertEquals(101.8, result.netEarningsEgp!!, 0.0001)
    }

    @Test
    fun zeroPickupDistanceIsValidButZeroTripDistanceIsNot() {
        val valid = RideOfferEconomicsEngine.evaluate(completeInput(pickupKm = 0.0))
        val invalid = RideOfferEconomicsEngine.evaluate(completeInput(tripKm = 0.0))

        assertEquals(RideOfferDecision.ACCEPT, valid.decision)
        assertEquals(RideOfferDecision.INVALID_INPUT, invalid.decision)
    }
}
