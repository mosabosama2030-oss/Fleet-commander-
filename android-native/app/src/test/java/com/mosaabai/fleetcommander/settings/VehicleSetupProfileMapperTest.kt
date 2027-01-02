package com.mosaabai.fleetcommander.settings

import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.operations.VehicleRentalMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VehicleSetupProfileMapperTest {
    @Test
    fun gasSetupHandsOverABlendedCostAndPutsTheRentOnTheShift() {
        val profile = requireNotNull(VehicleSetup.DEFAULTS.toOperatingProfile(1_000L))
        DriverOperationsRules.validateProfile(profile)
        assertNull(profile.fuelConsumptionLitersPer100Km)
        assertNull(profile.fuelPriceEgpPerLiter)
        assertEquals(15.50 / 11.0, profile.blendedFuelCostEgpPerKm!!, 1e-9)
        assertEquals(VehicleRentalMode.PER_SHIFT, profile.rentalMode)
        assertEquals(500.0, profile.rentalPerShiftEgp!!, 1e-9)
        assertEquals(480.0, profile.shiftCoverageMinutes!!, 1e-9)
        assertEquals(125.0, profile.minimumNetPerHourEgp!!, 1e-9)
        assertEquals(1_000L, profile.updatedAtEpochMillis)
    }

    @Test
    fun petrolOnlyUsesTheLitrePairTheEnginesAlreadyRead() {
        val setup = VehicleSetup(
            fuelMode = FuelMode.PETROL,
            gasPriceEgpPerCubicMeter = null,
            gasKmPerCubicMeter = null,
            petrolKmPerLitre = 14.0,
        )
        val profile = requireNotNull(setup.toOperatingProfile(2L))
        DriverOperationsRules.validateProfile(profile)
        assertEquals(100.0 / 14.0, profile.fuelConsumptionLitersPer100Km!!, 1e-9)
        assertEquals(24.5, profile.fuelPriceEgpPerLiter!!, 1e-9)
        assertNull(profile.blendedFuelCostEgpPerKm)
    }

    @Test
    fun settingsTheScreenDoesNotOwnAreCarriedOverUntouched() {
        val existing = VehicleOperatingProfile(
            updatedAtEpochMillis = 5L,
            maintenanceCostEgpPerKm = 2.26,
            minimumNetPerKmEgp = 10.0,
            rentalFullDayEgp = 800.0,
            fullDayCoverageMinutes = 960.0,
        )
        val profile = requireNotNull(VehicleSetup.DEFAULTS.toOperatingProfile(9L, existing))
        DriverOperationsRules.validateProfile(profile)
        assertEquals(2.26, profile.maintenanceCostEgpPerKm!!, 1e-9)
        assertEquals(10.0, profile.minimumNetPerKmEgp!!, 1e-9)
        assertEquals(800.0, profile.rentalFullDayEgp!!, 1e-9)
        assertEquals(960.0, profile.fullDayCoverageMinutes!!, 1e-9)
    }

    @Test
    fun zeroRentBecomesAConfirmedNoRentProfileEvenWithAnOldFullDayRent() {
        val existing = VehicleOperatingProfile(
            updatedAtEpochMillis = 5L,
            rentalFullDayEgp = 800.0,
            fullDayCoverageMinutes = 960.0,
        )
        val profile = requireNotNull(
            VehicleSetup(rentEgpPerShift = 0.0).toOperatingProfile(3L, existing),
        )
        DriverOperationsRules.validateProfile(profile)
        assertEquals(VehicleRentalMode.NO_RENT, profile.rentalMode)
        assertNull(profile.rentalPerShiftEgp)
        assertNull(profile.rentalFullDayEgp)
        assertNull(profile.shiftCoverageMinutes)
        assertNull(profile.fullDayCoverageMinutes)
    }

    @Test
    fun anIncompleteSetupNeverOverwritesAStoredProfile() {
        assertNull(VehicleSetup(allowedKmPerShift = null).toOperatingProfile(4L))
        assertNull(
            VehicleSetup(
                fuelMode = FuelMode.BOTH,
                petrolKmPerLitre = null,
                gasSharePercent = 50.0,
            ).toOperatingProfile(4L),
        )
    }

    @Test
    fun warmUpPetrolTravelsIntoTheBlendedFigureTheEnginesUse() {
        val profile = requireNotNull(
            VehicleSetup(idlePetrolEgpPerShift = 20.0).toOperatingProfile(7L),
        )
        DriverOperationsRules.validateProfile(profile)
        assertEquals(15.50 / 11.0 + 0.1, profile.blendedFuelCostEgpPerKm!!, 1e-9)
    }
}
