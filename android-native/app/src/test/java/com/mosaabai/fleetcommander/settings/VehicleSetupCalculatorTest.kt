package com.mosaabai.fleetcommander.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleSetupCalculatorTest {
    @Test
    fun gasSetupDerivesFuelCostPerKmFromPriceAndDistance() {
        val assessment = VehicleSetupCalculator.assess(VehicleSetup.DEFAULTS)
        assertEquals(VehicleSetupStatus.READY, assessment.status)
        val numbers = requireNotNull(assessment.numbers)
        assertEquals(15.50 / 11.0, numbers.fuelCostPerKmEgp, 1e-9)
        assertEquals(1.409, numbers.fuelCostPerKmEgp, 0.001)
        assertNull(numbers.petrolCostPerKmEgp)
    }

    @Test
    fun defaultShiftReproducesTheDocumentedRequirement() {
        val numbers = requireNotNull(VehicleSetupCalculator.assess(VehicleSetup.DEFAULTS).numbers)
        assertEquals(281.8181, numbers.fuelCostPerShiftEgp, 0.001)
        assertEquals(1781.8181, numbers.grossNeededPerShiftEgp, 0.001)
        assertEquals(8.909, numbers.requiredGrossPerKmEgp, 0.001)
        assertEquals(222.7272, numbers.requiredGrossPerHourEgp, 0.001)
        assertEquals(5.0, numbers.netPerKmEgp, 1e-9)
        assertEquals(125.0, numbers.netPerHourEgp, 1e-9)
    }

    @Test
    fun changingTheFuelPriceMovesEveryDerivedFigure() {
        val cheaper = VehicleSetup(gasPriceEgpPerCubicMeter = 10.0)
        val numbers = requireNotNull(VehicleSetupCalculator.assess(cheaper).numbers)
        assertEquals(10.0 / 11.0, numbers.fuelCostPerKmEgp, 1e-9)
        assertEquals(200.0 * 10.0 / 11.0, numbers.fuelCostPerShiftEgp, 1e-9)
        assertEquals(1000.0 + 500.0 + 200.0 * 10.0 / 11.0, numbers.grossNeededPerShiftEgp, 1e-9)
    }

    @Test
    fun petrolOnlyUsesTheLitrePairAndIgnoresGasInputs() {
        val setup = VehicleSetup(
            fuelMode = FuelMode.PETROL,
            gasPriceEgpPerCubicMeter = null,
            gasKmPerCubicMeter = null,
            petrolKmPerLitre = 14.0,
        )
        val assessment = VehicleSetupCalculator.assess(setup)
        assertEquals(VehicleSetupStatus.READY, assessment.status)
        val numbers = requireNotNull(assessment.numbers)
        assertEquals(24.50 / 14.0, numbers.fuelCostPerKmEgp, 1e-9)
        assertNull(numbers.gasCostPerKmEgp)
    }

    @Test
    fun bothFuelsBlendByTheEnteredKilometreShare() {
        val setup = VehicleSetup(
            fuelMode = FuelMode.BOTH,
            petrolKmPerLitre = 14.0,
            gasSharePercent = 80.0,
        )
        val numbers = requireNotNull(VehicleSetupCalculator.assess(setup).numbers)
        val expected = (15.50 / 11.0) * 0.8 + (24.50 / 14.0) * 0.2
        assertEquals(expected, numbers.fuelCostPerKmEgp, 1e-9)
        assertEquals(15.50 / 11.0, numbers.gasCostPerKmEgp!!, 1e-9)
        assertEquals(24.50 / 14.0, numbers.petrolCostPerKmEgp!!, 1e-9)
    }

    @Test
    fun aMissingBurnRateIsNeedsDataNeverZero() {
        val setup = VehicleSetup(
            fuelMode = FuelMode.BOTH,
            gasSharePercent = 80.0,
            petrolKmPerLitre = null,
        )
        val assessment = VehicleSetupCalculator.assess(setup)
        assertEquals(VehicleSetupStatus.NEEDS_DATA, assessment.status)
        assertNull(assessment.numbers)
        assertTrue(
            assessment.issues.any {
                it.field == VehicleSetupField.PETROL_KM_PER_LITRE &&
                    it.kind == VehicleSetupIssueKind.MISSING
            },
        )
    }

    @Test
    fun petrolInputsAreNotRequiredWhenTheCarRunsOnGasOnly() {
        val setup = VehicleSetup(fuelMode = FuelMode.GAS, petrolKmPerLitre = null)
        assertEquals(VehicleSetupStatus.READY, VehicleSetupCalculator.assess(setup).status)
    }

    @Test
    fun outOfRangeValuesAreReportedNotClamped() {
        val zeroKilometres = VehicleSetup(allowedKmPerShift = 0.0)
        val zeroKmAssessment = VehicleSetupCalculator.assess(zeroKilometres)
        assertEquals(VehicleSetupStatus.INVALID_INPUT, zeroKmAssessment.status)
        assertTrue(
            zeroKmAssessment.issues.any {
                it.field == VehicleSetupField.ALLOWED_KM_PER_SHIFT &&
                    it.kind == VehicleSetupIssueKind.OUT_OF_RANGE
            },
        )

        val impossibleShare = VehicleSetup(
            fuelMode = FuelMode.BOTH,
            petrolKmPerLitre = 14.0,
            gasSharePercent = 120.0,
        )
        assertEquals(
            VehicleSetupStatus.INVALID_INPUT,
            VehicleSetupCalculator.assess(impossibleShare).status,
        )

        val zeroBurnRate = VehicleSetup(gasKmPerCubicMeter = 0.0)
        assertEquals(
            VehicleSetupStatus.INVALID_INPUT,
            VehicleSetupCalculator.assess(zeroBurnRate).status,
        )
    }

    @Test
    fun zeroRentStillDerivesTheShiftRequirement() {
        val setup = VehicleSetup(rentEgpPerShift = 0.0)
        val numbers = requireNotNull(VehicleSetupCalculator.assess(setup).numbers)
        assertEquals(1000.0 + 281.8181, numbers.grossNeededPerShiftEgp, 0.001)
    }

    @Test
    fun missingShiftInputsAreReportedPerField() {
        val setup = VehicleSetup(netTargetEgpPerShift = null, shiftHours = null, allowedKmPerShift = null)
        val assessment = VehicleSetupCalculator.assess(setup)
        assertEquals(VehicleSetupStatus.NEEDS_DATA, assessment.status)
        assertEquals(
            setOf(
                VehicleSetupField.NET_TARGET_PER_SHIFT,
                VehicleSetupField.SHIFT_HOURS,
                VehicleSetupField.ALLOWED_KM_PER_SHIFT,
            ),
            assessment.issues.map { it.field }.toSet(),
        )
    }

    @Test
    fun warmUpPetrolAddsAnExplicitSecondLineToTheKilometreCost() {
        val setup = VehicleSetup(idlePetrolEgpPerShift = 20.0)
        val numbers = requireNotNull(VehicleSetupCalculator.assess(setup).numbers)
        assertEquals(15.50 / 11.0, numbers.operatingFuelCostPerKmEgp, 1e-9)
        assertEquals(0.1, numbers.idlePetrolCostPerKmEgp, 1e-9)
        assertEquals(15.50 / 11.0 + 0.1, numbers.fuelCostPerKmEgp, 1e-9)
        assertEquals(1.509, numbers.fuelCostPerKmEgp, 0.001)
        assertEquals(
            1500.0 + 200.0 * (15.50 / 11.0) + 20.0,
            numbers.grossNeededPerShiftEgp,
            1e-9,
        )
        assertTrue(numbers.idlePetrolEntered)
    }

    @Test
    fun missingWarmUpPetrolIsAnExplicitZeroNeverASilentOne() {
        val numbers = requireNotNull(VehicleSetupCalculator.assess(VehicleSetup.DEFAULTS).numbers)
        assertEquals(0.0, numbers.idlePetrolCostPerKmEgp, 1e-9)
        assertFalse(numbers.idlePetrolEntered)
        assertEquals(numbers.operatingFuelCostPerKmEgp, numbers.fuelCostPerKmEgp, 1e-9)
    }

    @Test
    fun warmUpPetrolOutOfRangeIsRejected() {
        val assessment = VehicleSetupCalculator.assess(VehicleSetup(idlePetrolEgpPerShift = -5.0))
        assertEquals(VehicleSetupStatus.INVALID_INPUT, assessment.status)
        assertTrue(
            assessment.issues.any {
                it.field == VehicleSetupField.IDLE_PETROL_PER_SHIFT &&
                    it.kind == VehicleSetupIssueKind.OUT_OF_RANGE
            },
        )
    }
}
