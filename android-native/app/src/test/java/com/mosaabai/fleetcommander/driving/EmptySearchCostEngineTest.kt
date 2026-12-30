package com.mosaabai.fleetcommander.driving

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmptySearchCostEngineTest {
    @Test
    fun calculatesFuelAndWearForObservedEmptySearchDistance() {
        val result = EmptySearchCostEngine.evaluate(
            observedEmptySearchDistanceKm = 10.0,
            fuelConsumptionLitersPer100Km = 8.0,
            fuelPriceEgpPerLiter = 20.0,
            maintenanceCostEgpPerKm = 1.5,
            unobservedGapCount = 0,
        )

        assertEquals(EmptySearchCostStatus.READY, result.status)
        assertEquals(0.8, result.fuelLiters!!, 0.0001)
        assertEquals(16.0, result.fuelCostEgp!!, 0.0001)
        assertEquals(15.0, result.wearCostEgp!!, 0.0001)
        assertEquals(31.0, result.knownCostSubtotalEgp!!, 0.0001)
    }

    @Test
    fun blendedFuelCalculatesDirectCostWithoutInventingLitres() {
        val result = EmptySearchCostEngine.evaluate(
            observedEmptySearchDistanceKm = 10.0,
            fuelConsumptionLitersPer100Km = null,
            fuelPriceEgpPerLiter = null,
            maintenanceCostEgpPerKm = 1.5,
            unobservedGapCount = 0,
            blendedFuelCostEgpPerKm = 1.50,
        )
        assertEquals(EmptySearchCostStatus.READY, result.status)
        assertNull(result.fuelLiters)
        assertEquals(15.0, result.fuelCostEgp!!, 0.0001)
        assertEquals(15.0, result.wearCostEgp!!, 0.0001)
        assertEquals(30.0, result.knownCostSubtotalEgp!!, 0.0001)
    }

    @Test
    fun gpsGapMakesObservedSearchCostAnExplicitLowerBound() {
        val result = EmptySearchCostEngine.evaluate(
            observedEmptySearchDistanceKm = 10.0,
            fuelConsumptionLitersPer100Km = 8.0,
            fuelPriceEgpPerLiter = 20.0,
            maintenanceCostEgpPerKm = 1.5,
            unobservedGapCount = 1,
        )

        assertEquals(EmptySearchCostStatus.PARTIAL_DUE_TO_GPS_GAPS, result.status)
        assertEquals(31.0, result.knownCostSubtotalEgp!!, 0.0001)
        assertEquals(true, result.reasonArabic.contains("حد أدنى"))
    }

    @Test
    fun missingVehicleProfileNeverBecomesZeroCost() {
        val result = EmptySearchCostEngine.evaluate(
            observedEmptySearchDistanceKm = 10.0,
            fuelConsumptionLitersPer100Km = null,
            fuelPriceEgpPerLiter = 20.0,
            maintenanceCostEgpPerKm = 1.5,
            unobservedGapCount = 0,
        )

        assertEquals(EmptySearchCostStatus.NEEDS_VEHICLE_PROFILE, result.status)
        assertNull(result.knownCostSubtotalEgp)
    }

    @Test
    fun invalidValuesAndArithmeticOverflowFailClosed() {
        val invalid = EmptySearchCostEngine.evaluate(
            observedEmptySearchDistanceKm = -1.0,
            fuelConsumptionLitersPer100Km = 8.0,
            fuelPriceEgpPerLiter = 20.0,
            maintenanceCostEgpPerKm = 1.5,
            unobservedGapCount = 0,
        )
        assertEquals(EmptySearchCostStatus.INVALID, invalid.status)

        val overflow = EmptySearchCostEngine.evaluate(
            observedEmptySearchDistanceKm = Double.MAX_VALUE,
            fuelConsumptionLitersPer100Km = 50.0,
            fuelPriceEgpPerLiter = Double.MAX_VALUE,
            maintenanceCostEgpPerKm = Double.MAX_VALUE,
            unobservedGapCount = 0,
        )
        assertEquals(EmptySearchCostStatus.INVALID, overflow.status)
        assertNull(overflow.knownCostSubtotalEgp)
    }
}
