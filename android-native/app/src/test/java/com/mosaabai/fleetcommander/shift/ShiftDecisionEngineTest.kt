package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftDecisionEngineTest {

    private val engine = ShiftDecisionEngine()

    private fun known(
        value: Double,
        source: ShiftInputSource = ShiftInputSource.MANUAL_ENTRY
    ) = SourcedValue(value, source)

    private fun validInput(
        fare: Double = 200.0,
        fareBasis: ShiftFareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
        commission: SourcedValue<Double> = SourcedValue(null, null),
        emptyReturnKm: SourcedValue<Double> = known(0.0),
        otherCost: Double = 0.0,
        targetPerHour: Double = 150.0,
        targetPerKm: Double = 15.0
    ) = ShiftDecisionInput(
        fareEgp = known(fare, ShiftInputSource.NOTIFICATION),
        fareBasis = SourcedValue(fareBasis, ShiftInputSource.MANUAL_ENTRY),
        commissionPercent = commission,
        pickupDistanceKm = known(2.0),
        tripDistanceKm = known(8.0),
        emptyReturnDistanceKm = emptyReturnKm,
        totalDurationMinutes = known(60.0),
        fuelConsumptionLitersPer100Km = known(10.0, ShiftInputSource.VEHICLE_PROFILE),
        fuelPriceEgpPerLiter = known(20.0, ShiftInputSource.MANUAL_ENTRY),
        maintenanceCostEgpPerKm = known(1.0, ShiftInputSource.VEHICLE_PROFILE),
        otherCostEgp = known(otherCost),
        minimumNetPerHourEgp = known(targetPerHour, ShiftInputSource.VEHICLE_PROFILE),
        minimumNetPerKmEgp = known(targetPerKm, ShiftInputSource.VEHICLE_PROFILE)
    )

    @Test
    fun acceptsOnlyWhenBothProfitabilityTargetsPass() {
        val result = engine.assess(validInput())

        assertEquals(ShiftDecisionStatus.READY, result.status)
        assertEquals(ShiftRecommendation.ACCEPT, result.recommendation)
        assertEquals(170.0, result.netEgp!!, 0.0001)
        assertEquals(10.0, result.totalDistanceKm!!, 0.0001)
    }

    @Test
    fun waitsWhenPositiveNetMissesEitherTarget() {
        val result = engine.assess(validInput(targetPerHour = 171.0))

        assertEquals(ShiftRecommendation.WAIT, result.recommendation)
        assertTrue(result.netEgp!! > 0.0)
    }

    @Test
    fun skipsWhenOperatingCostsConsumeThePayout() {
        val result = engine.assess(validInput(otherCost = 500.0))

        assertEquals(ShiftRecommendation.SKIP, result.recommendation)
        assertTrue(result.netEgp!! <= 0.0)
    }

    @Test
    fun unknownEmptyReturnDistanceIsNotSilentlyTreatedAsZero() {
        val result = engine.assess(
            validInput(emptyReturnKm = SourcedValue(null, null))
        )

        assertEquals(ShiftDecisionStatus.NEEDS_DATA, result.status)
        assertEquals(ShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("emptyReturnDistanceKm"))
        assertEquals(null, result.netEgp)
    }

    @Test
    fun grossFareDeductsCommissionExactlyOnce() {
        val result = engine.assess(
            validInput(
                fare = 200.0,
                fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                commission = known(20.0)
            )
        )

        assertEquals(160.0, result.driverPayoutEgp!!, 0.0001)
        assertEquals(130.0, result.netEgp!!, 0.0001)
    }

    @Test
    fun blendedFuelAndAllocatedRentUseSourcedVehicleInputs() {
        val input = validInput().copy(
            fuelConsumptionLitersPer100Km = SourcedValue(null, null),
            fuelPriceEgpPerLiter = SourcedValue(null, null),
            blendedFuelCostEgpPerKm = known(1.50, ShiftInputSource.VEHICLE_PROFILE),
            allocatedRentalCostEgp = known(25.0, ShiftInputSource.VEHICLE_PROFILE),
        )
        val result = engine.assess(input)
        assertEquals(ShiftDecisionStatus.READY, result.status)
        assertEquals(ShiftRecommendation.ACCEPT, result.recommendation)
        assertEquals(15.0, result.fuelCostEgp!!, 0.0001)
        assertEquals(25.0, result.rentalCostEgp!!, 0.0001)
        assertEquals(150.0, result.netEgp!!, 0.0001)
        assertEquals(ShiftInputSource.VEHICLE_PROFILE, result.provenance["blendedFuelCostEgpPerKm"])
        assertEquals(ShiftInputSource.VEHICLE_PROFILE, result.provenance["allocatedRentalCostEgp"])
    }

    @Test
    fun unknownRentalAllocationBlocksShiftRecommendation() {
        val input = validInput().copy(
            allocatedRentalCostEgp = SourcedValue(null, null),
        )
        val result = engine.assess(input)
        assertEquals(ShiftDecisionStatus.NEEDS_DATA, result.status)
        assertEquals(ShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("allocatedRentalCostEgp"))
        assertEquals(null, result.netEgp)
    }

    @Test
    fun invalidProfileValueFailsClosed() {
        val invalid = validInput().copy(
            fuelConsumptionLitersPer100Km = known(0.0, ShiftInputSource.VEHICLE_PROFILE)
        )

        val result = engine.assess(invalid)

        assertEquals(ShiftDecisionStatus.INVALID_INPUT, result.status)
        assertEquals(ShiftRecommendation.INVALID_INPUT, result.recommendation)
        assertTrue(result.invalidFields.contains("fuelConsumptionLitersPer100Km"))
    }

    @Test
    fun resultCarriesTheSourcesUsedByTheCalculation() {
        val result = engine.assess(validInput())

        assertEquals(ShiftInputSource.NOTIFICATION, result.provenance["fareEgp"])
        assertEquals(ShiftInputSource.VEHICLE_PROFILE, result.provenance["fuelConsumptionLitersPer100Km"])
        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["emptyReturnDistanceKm"])
    }
}
