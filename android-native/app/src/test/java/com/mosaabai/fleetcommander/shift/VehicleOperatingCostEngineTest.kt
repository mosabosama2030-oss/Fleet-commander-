package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleOperatingCostEngineTest {
    private val vehicle = InMotionVehicleCosts(
        fuelConsumptionLitersPer100Km = 10.0,
        fuelPriceEgpPerLiter = 20.0,
        maintenanceCostEgpPerKm = 1.0,
        timeValueEgpPerHour = 60.0,
    )

    @Test
    fun calculatesFuelWearAndTimeComponentsIndependently() {
        val result = VehicleOperatingCostEngine.calculate(5.0, 10.0, vehicle)!!
        assertEquals(0.5, result.fuelLiters!!, 0.0001)
        assertEquals(10.0, result.fuelCostEgp, 0.0001)
        assertEquals(5.0, result.wearCostEgp, 0.0001)
        assertEquals(10.0, result.timeCostEgp, 0.0001)
        assertEquals(25.0, result.totalCostEgp, 0.0001)
        assertEquals(15.0, result.fuelAndWearCostEgp, 0.0001)
    }

    @Test
    fun zeroDistanceAndDurationHaveZeroOperatingCost() {
        val result = VehicleOperatingCostEngine.calculate(0.0, 0.0, vehicle)!!
        assertEquals(0.0, result.totalCostEgp, 0.0)
        assertEquals(0.0, result.fuelLiters!!, 0.0)
    }

    @Test
    fun rejectsNegativeNonFiniteAndOutOfRangeInputs() {
        assertNull(VehicleOperatingCostEngine.calculate(-1.0, 5.0, vehicle))
        assertNull(VehicleOperatingCostEngine.calculate(1.0, Double.NaN, vehicle))
        assertNull(VehicleOperatingCostEngine.calculate(1.0, 5.0, vehicle.copy(fuelConsumptionLitersPer100Km = 0.0)))
        assertNull(VehicleOperatingCostEngine.calculate(1.0, 5.0, vehicle.copy(fuelPriceEgpPerLiter = Double.POSITIVE_INFINITY)))
    }

    @Test
    fun movementCostIncludesRentalRateByElapsedMinutes() {
        val result = VehicleOperatingCostEngine.calculate(
            distanceKm = 5.0,
            durationMinutes = 10.0,
            vehicle = vehicle.copy(
                blendedFuelCostEgpPerKm = 1.50,
                rentalCostEgpPerMinute = 500.0 / 600.0,
            ),
        )!!
        assertNull(result.fuelLiters)
        assertEquals(7.5, result.fuelCostEgp, 0.0001)
        assertEquals(8.333333, result.rentalCostEgp, 0.0001)
        assertEquals(5.0, result.wearCostEgp, 0.0001)
        assertEquals(10.0, result.timeCostEgp, 0.0001)
        assertEquals(30.833333, result.totalCostEgp, 0.0001)
    }

    @Test
    fun arithmeticOverflowFailsClosedWithoutReturningInfinity() {
        val result = VehicleOperatingCostEngine.calculate(
            distanceKm = Double.MAX_VALUE,
            durationMinutes = Double.MAX_VALUE,
            vehicle = vehicle.copy(
                fuelPriceEgpPerLiter = Double.MAX_VALUE,
                maintenanceCostEgpPerKm = Double.MAX_VALUE,
                timeValueEgpPerHour = Double.MAX_VALUE,
            ),
        )
        assertNull(result)
    }

    @Test
    fun blendedFuelUsesDirectEgpPerKmAndDoesNotInventLitres() {
        val result = VehicleOperatingCostEngine.calculate(
            distanceKm = 5.0,
            durationMinutes = 10.0,
            vehicle = vehicle.copy(blendedFuelCostEgpPerKm = 1.50),
        )!!
        assertNull(result.fuelLiters)
        assertEquals(7.5, result.fuelCostEgp, 0.0001)
        assertEquals(5.0, result.wearCostEgp, 0.0001)
        assertEquals(10.0, result.timeCostEgp, 0.0001)
        assertEquals(22.5, result.totalCostEgp, 0.0001)
    }

    @Test
    fun costComponentsSumExactlyToTotalWithinFloatingPointTolerance() {
        val result = VehicleOperatingCostEngine.calculate(12.3, 47.0, vehicle)!!
        assertTrue(
            kotlin.math.abs(
                result.totalCostEgp -
                    (result.fuelCostEgp + result.wearCostEgp + result.timeCostEgp)
            ) < 0.000001,
        )
    }
}
