package com.mosaabai.fleetcommander.economics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import com.mosaabai.fleetcommander.shift.ShiftDecisionEngine
import com.mosaabai.fleetcommander.shift.ShiftDecisionInput
import com.mosaabai.fleetcommander.shift.ShiftFareBasis
import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.SourcedValue
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedRideEconomicsEngineTest {
    private fun input(
        fare: Double? = 200.0,
        basis: RideOfferFareBasis? = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE,
        fee: Double? = 20.0,
        pickup: Double? = 2.0,
        trip: Double? = 10.0,
        emptyReturn: Double? = 5.0,
        minutes: Double? = 40.0,
        consumption: Double? = 8.0,
        fuelPrice: Double? = 20.0,
        maintenance: Double? = 2.0,
        other: Double? = 0.0,
        blendedFuel: Double? = null,
        rental: Double? = 0.0,
    ) = UnifiedRideEconomicsInput(
        fareEgp = fare,
        fareBasis = basis,
        platformFeePercent = fee,
        pickupDistanceKm = pickup,
        tripDistanceKm = trip,
        emptyReturnDistanceKm = emptyReturn,
        durationMinutes = minutes,
        fuelConsumptionLitersPer100Km = consumption,
        fuelPriceEgpPerLiter = fuelPrice,
        maintenanceCostEgpPerKm = maintenance,
        otherCostsEgp = other,
        blendedFuelCostEgpPerKm = blendedFuel,
        allocatedRentalCostEgp = rental,
    )

    @Test
    fun oneKernelCalculatesFeeFuelWearAndAllThreeDistanceLegs() {
        val result = UnifiedRideEconomicsEngine.evaluate(input())

        assertEquals(UnifiedEconomicsStatus.READY, result.status)
        assertEquals(40.0, result.platformFeeEgp!!, 0.0001)
        assertEquals(27.2, result.fuelCostEgp!!, 0.0001)
        assertEquals(34.0, result.maintenanceCostEgp!!, 0.0001)
        assertEquals(61.2, result.operatingCostsEgp!!, 0.0001)
        assertEquals(101.2, result.totalDeductionEgp!!, 0.0001)
        assertEquals(17.0, result.totalDistanceKm!!, 0.0001)
        assertEquals(98.8, result.netEgp!!, 0.0001)
        assertEquals(148.2, result.netPerHourEgp!!, 0.0001)
    }

    @Test
    fun shiftAndOfferAdaptersProduceTheSameNetAndFullDistance() {
        fun sourced(value: Double) = SourcedValue(value, ShiftInputSource.MANUAL_ENTRY)
        val shift = ShiftDecisionEngine().assess(
            ShiftDecisionInput(
                fareEgp = sourced(200.0),
                fareBasis = SourcedValue(ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE, ShiftInputSource.MANUAL_ENTRY),
                commissionPercent = sourced(20.0),
                pickupDistanceKm = sourced(2.0),
                tripDistanceKm = sourced(10.0),
                emptyReturnDistanceKm = sourced(5.0),
                totalDurationMinutes = sourced(40.0),
                fuelConsumptionLitersPer100Km = sourced(8.0),
                fuelPriceEgpPerLiter = sourced(20.0),
                maintenanceCostEgpPerKm = sourced(2.0),
                otherCostEgp = sourced(0.0),
                minimumNetPerHourEgp = sourced(0.0),
                minimumNetPerKmEgp = sourced(0.0),
            )
        )
        val offer = RideOfferEconomicsEngine.evaluate(
            RideOfferEconomicsInput(
                fareEgp = 200.0,
                fareBasis = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                pickupDistanceKm = 2.0,
                tripDistanceKm = 10.0,
                emptyReturnDistanceKm = 5.0,
                estimatedMinutes = 40.0,
                fuelConsumptionLitersPer100Km = 8.0,
                fuelPriceEgpPerLiter = 20.0,
                platformFeePercent = 20.0,
                maintenanceCostEgpPerKm = 2.0,
                otherCostsEgp = 0.0,
                minimumNetPerHourEgp = 0.0,
                minimumNetPerKmEgp = 0.0,
            )
        )

        assertEquals(98.8, shift.netEgp!!, 0.0001)
        assertEquals(shift.netEgp!!, offer.netEarningsEgp!!, 0.0001)
        assertEquals(17.0, shift.totalDistanceKm!!, 0.0001)
        assertEquals(shift.totalDistanceKm!!, offer.totalDistanceKm!!, 0.0001)
    }

    @Test
    fun blendedFuelAndAllocatedRentalAreIncludedWithoutLiquidFuelInputs() {
        val result = UnifiedRideEconomicsEngine.evaluate(
            input(
                consumption = null,
                fuelPrice = null,
                blendedFuel = 1.50,
                rental = 25.0,
            )
        )
        assertEquals(UnifiedEconomicsStatus.READY, result.status)
        assertEquals(25.5, result.fuelCostEgp!!, 0.0001)
        assertEquals(25.0, result.rentalCostEgp!!, 0.0001)
        assertEquals(34.0, result.maintenanceCostEgp!!, 0.0001)
        assertEquals(84.5, result.operatingCostsEgp!!, 0.0001)
        assertEquals(75.5, result.netEgp!!, 0.0001)
    }

    @Test
    fun missingRentalAllocationBlocksEconomicsInsteadOfAssumingZero() {
        val result = UnifiedRideEconomicsEngine.evaluate(input(rental = null))
        assertEquals(UnifiedEconomicsStatus.NEEDS_DATA, result.status)
        assertTrue(result.missingInputs.contains("allocatedRentalCostEgp"))
        assertEquals(null, result.netEgp)
    }

    @Test
    fun unknownEmptyReturnIsMissingNotZero() {
        val result = UnifiedRideEconomicsEngine.evaluate(input(emptyReturn = null))

        assertEquals(UnifiedEconomicsStatus.NEEDS_DATA, result.status)
        assertTrue(result.missingInputs.contains("emptyReturnDistanceKm"))
        assertEquals(null, result.netEgp)
    }

    @Test
    fun postFeeDriverPayoutDoesNotDeductFeeAgain() {
        val result = UnifiedRideEconomicsEngine.evaluate(
            input(basis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE, fee = null)
        )

        assertEquals(UnifiedEconomicsStatus.READY, result.status)
        assertEquals(0.0, result.platformFeeEgp!!, 0.0001)
        assertEquals(200.0, result.driverPayoutEgp!!, 0.0001)
        assertEquals(138.8, result.netEgp!!, 0.0001)
    }

    @Test
    fun invalidReturnDistanceAndCommissionFailClosed() {
        val invalidReturn = UnifiedRideEconomicsEngine.evaluate(input(emptyReturn = -0.1))
        val invalidCommission = UnifiedRideEconomicsEngine.evaluate(input(fee = 100.1))

        assertEquals(UnifiedEconomicsStatus.INVALID_INPUT, invalidReturn.status)
        assertFalse(invalidReturn.validationErrors.isEmpty())
        assertEquals(UnifiedEconomicsStatus.INVALID_INPUT, invalidCommission.status)
        assertFalse(invalidCommission.validationErrors.isEmpty())
    }

    @Test
    fun explicitZeroApproachAndReturnAreAllowedWhenPassengerLegIsPositive() {
        val result = UnifiedRideEconomicsEngine.evaluate(input(pickup = 0.0, emptyReturn = 0.0))

        assertEquals(UnifiedEconomicsStatus.READY, result.status)
        assertEquals(10.0, result.totalDistanceKm!!, 0.0001)
    }

    @Test
    fun allDecisionAdaptersUseIdenticalNetAndDistance() {
        val canonical = UnifiedRideEconomicsEngine.evaluate(input())
        val offer = RideOfferEconomicsEngine.evaluate(
            RideOfferEconomicsInput(
                fareEgp = 200.0,
                fareBasis = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                pickupDistanceKm = 2.0,
                tripDistanceKm = 10.0,
                emptyReturnDistanceKm = 5.0,
                estimatedMinutes = 40.0,
                fuelConsumptionLitersPer100Km = 8.0,
                fuelPriceEgpPerLiter = 20.0,
                platformFeePercent = 20.0,
                maintenanceCostEgpPerKm = 2.0,
                otherCostsEgp = 0.0,
                minimumNetPerHourEgp = 0.0,
                minimumNetPerKmEgp = 0.0,
            )
        )

        assertEquals(canonical.netEgp!!, offer.netEarningsEgp!!, 0.0001)
        assertEquals(canonical.totalDistanceKm!!, offer.totalDistanceKm!!, 0.0001)
    }
}
