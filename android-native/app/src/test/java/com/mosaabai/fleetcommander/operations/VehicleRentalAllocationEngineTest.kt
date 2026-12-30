package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleRentalAllocationEngineTest {
    private fun profile(
        mode: VehicleRentalMode? = VehicleRentalMode.PER_SHIFT,
        shiftCoverage: Double? = 600.0,
        fullDayCoverage: Double? = 1_440.0,
    ) = VehicleOperatingProfile(
        updatedAtEpochMillis = 1L,
        blendedFuelCostEgpPerKm = 1.50,
        rentalPerShiftEgp = 500.0,
        rentalFullDayEgp = 800.0,
        rentalMode = mode,
        shiftCoverageMinutes = shiftCoverage,
        fullDayCoverageMinutes = fullDayCoverage,
    )

    @Test
    fun shiftModeAllocatesOnlyTheRideShareOfTheShiftRent() {
        val rate = VehicleRentalAllocationEngine.rate(profile())
        val allocation = VehicleRentalAllocationEngine.allocate(profile(), 45.0)

        assertEquals(VehicleRentalAllocationStatus.READY, rate.status)
        assertEquals(500.0 / 600.0, rate.rateEgpPerMinute!!, 0.000001)
        assertEquals(VehicleRentalAllocationStatus.READY, allocation.status)
        assertEquals(37.5, allocation.allocatedCostEgp!!, 0.0001)
        assertEquals(500.0, allocation.periodAmountEgp!!, 0.0001)
    }

    @Test
    fun fullDayModeReplacesShiftRentAndUsesItsOwnCoverage() {
        val candidate = profile(
            mode = VehicleRentalMode.FULL_DAY,
            shiftCoverage = 600.0,
            fullDayCoverage = 1_440.0,
        )
        val allocation = VehicleRentalAllocationEngine.allocate(candidate, 180.0)

        assertEquals(VehicleRentalAllocationStatus.READY, allocation.status)
        assertEquals(100.0, allocation.allocatedCostEgp!!, 0.0001)
        assertEquals(800.0, allocation.periodAmountEgp!!, 0.0001)
        assertEquals(800.0 / 1_440.0, allocation.rateEgpPerMinute!!, 0.000001)
    }

    @Test
    fun missingCoverageOrCycleDurationNeverDefaultsToAFullPeriodOrZero() {
        val missingCoverage = VehicleRentalAllocationEngine.allocate(
            profile(shiftCoverage = null),
            30.0,
        )
        val missingDuration = VehicleRentalAllocationEngine.allocate(profile(), null)

        assertEquals(VehicleRentalAllocationStatus.NEEDS_DATA, missingCoverage.status)
        assertNull(missingCoverage.allocatedCostEgp)
        assertEquals(VehicleRentalAllocationStatus.NEEDS_DATA, missingDuration.status)
        assertNull(missingDuration.allocatedCostEgp)
    }

    @Test
    fun durationBeyondTheSelectedPeriodIsInvalid() {
        val result = VehicleRentalAllocationEngine.allocate(profile(), 601.0)
        assertEquals(VehicleRentalAllocationStatus.INVALID_INPUT, result.status)
        assertNull(result.allocatedCostEgp)
    }

    @Test
    fun rideMovementAndSearchTimeSharesReconcileToExactlyOnePeriodRent() {
        val shift = profile(
            mode = VehicleRentalMode.PER_SHIFT,
            shiftCoverage = 600.0,
            fullDayCoverage = 1_440.0,
        )
        val activityMinutes = listOf(120.0, 240.0, 240.0) // rides, movement, search/idle
        val allocations = activityMinutes.map {
            VehicleRentalAllocationEngine.allocate(shift, it)
        }
        assertTrue(allocations.all { it.status == VehicleRentalAllocationStatus.READY })
        assertEquals(
            500.0,
            allocations.sumOf { it.allocatedCostEgp!! },
            0.0001,
        )

        val fullDay = profile(
            mode = VehicleRentalMode.FULL_DAY,
            shiftCoverage = 600.0,
            fullDayCoverage = 1_440.0,
        )
        val fullDayMinutes = listOf(480.0, 360.0, 600.0)
        val fullDayAllocations = fullDayMinutes.map {
            VehicleRentalAllocationEngine.allocate(fullDay, it)
        }
        assertTrue(fullDayAllocations.all { it.status == VehicleRentalAllocationStatus.READY })
        assertEquals(
            800.0,
            fullDayAllocations.sumOf { it.allocatedCostEgp!! },
            0.0001,
        )
    }

    @Test
    fun missingVehicleOrRentalModeNeverDefaultsRentToZero() {
        val missingVehicle = VehicleRentalAllocationEngine.allocate(null, 30.0)
        val missingMode = VehicleRentalAllocationEngine.allocate(profile(mode = null), 30.0)

        assertEquals(VehicleRentalAllocationStatus.NEEDS_DATA, missingVehicle.status)
        assertNull(missingVehicle.allocatedCostEgp)
        assertEquals(VehicleRentalAllocationStatus.NEEDS_DATA, missingMode.status)
        assertNull(missingMode.allocatedCostEgp)
    }

    @Test
    fun explicitNoRentDeclarationReturnsZeroWithoutOpeningARentalLedger() {
        val noRent = VehicleOperatingProfile(
            updatedAtEpochMillis = 1L,
            blendedFuelCostEgpPerKm = 1.50,
            maintenanceCostEgpPerKm = 0.8,
            rentalMode = VehicleRentalMode.NO_RENT,
        )
        val rate = VehicleRentalAllocationEngine.rate(noRent)
        val allocation = VehicleRentalAllocationEngine.allocate(noRent, 45.0)

        assertEquals(VehicleRentalAllocationStatus.NO_RENT_CONFIRMED, rate.status)
        assertEquals(VehicleRentalAllocationStatus.NO_RENT_CONFIRMED, allocation.status)
        assertEquals(0.0, allocation.allocatedCostEgp!!, 0.0)
        assertEquals(0.0, allocation.rateEgpPerMinute!!, 0.0)
    }

    @Test
    fun noRentCannotCarryStaleRentalAmountsOrCoverage() {
        val invalid = VehicleOperatingProfile(
            updatedAtEpochMillis = 1L,
            blendedFuelCostEgpPerKm = 1.50,
            maintenanceCostEgpPerKm = 0.8,
            rentalMode = VehicleRentalMode.NO_RENT,
            rentalPerShiftEgp = 500.0,
        )
        val result = VehicleRentalAllocationEngine.rate(invalid)

        assertEquals(VehicleRentalAllocationStatus.INVALID_INPUT, result.status)
    }
}
