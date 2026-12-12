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
        maintenancePerKm: Double? = 2.0,
        minimumPerHour: Double? = 150.0,
        minimumPerKm: Double? = 8.0,
    ) = RideOfferEconomicsInput(
        fareEgp = fare,
        pickupDistanceKm = pickupKm,
        tripDistanceKm = tripKm,
        estimatedMinutes = minutes,
        fuelConsumptionLitersPer100Km = consumption,
        fuelPriceEgpPerLiter = fuelPrice,
        platformFeePercent = feePercent,
        maintenanceCostEgpPerKm = maintenancePerKm,
        minimumNetPerHourEgp = minimumPerHour,
        minimumNetPerKmEgp = minimumPerKm,
    )

    @Test
    fun completeOfferCalculatesTransparentCostsAndAcceptsWhenBothTargetsPass() {
        val result = RideOfferEconomicsEngine.evaluate(completeInput())

        assertEquals(RideOfferDecision.ACCEPT, result.decision)
        assertEquals(40.0, result.platformFeeEgp!!, 0.0001)
        assertEquals(19.2, result.fuelCostEgp!!, 0.0001)
        assertEquals(24.0, result.maintenanceCostEgp!!, 0.0001)
        assertEquals(83.2, result.totalCostEgp!!, 0.0001)
        assertEquals(116.8, result.netEarningsEgp!!, 0.0001)
        assertEquals(12.0, result.totalDistanceKm!!, 0.0001)
        assertEquals(175.2, result.netPerHourEgp!!, 0.0001)
        assertEquals(9.733333, result.netPerKmEgp!!, 0.0001)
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
    fun zeroPickupDistanceIsValidButZeroTripDistanceIsNot() {
        val valid = RideOfferEconomicsEngine.evaluate(completeInput(pickupKm = 0.0))
        val invalid = RideOfferEconomicsEngine.evaluate(completeInput(tripKm = 0.0))

        assertEquals(RideOfferDecision.ACCEPT, valid.decision)
        assertEquals(RideOfferDecision.INVALID_INPUT, invalid.decision)
    }
}
