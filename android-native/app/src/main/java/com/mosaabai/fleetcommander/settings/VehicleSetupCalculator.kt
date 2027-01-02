package com.mosaabai.fleetcommander.settings

enum class VehicleSetupIssueKind {
    MISSING,
    OUT_OF_RANGE,
}

data class VehicleSetupIssue(
    val field: VehicleSetupField,
    val kind: VehicleSetupIssueKind,
)

enum class VehicleSetupStatus {
    READY,
    NEEDS_DATA,
    INVALID_INPUT,
}

/**
 * Every figure the app derives from a [VehicleSetup]. All money is EGP, all
 * distances are kilometres and all time is hours unless a field says otherwise.
 *
 * [requiredGrossPerKmEgp] and [requiredGrossPerHourEgp] are gross takings before the
 * platform fee: they already carry the net target, the rent and the fuel for the
 * allowed kilometres. [netPerKmEgp] and [netPerHourEgp] are the captain's own share.
 */
data class VehicleSetupNumbers(
    val gasCostPerKmEgp: Double? = null,
    val petrolCostPerKmEgp: Double? = null,
    val fuelCostPerKmEgp: Double,
    val fuelCostPerShiftEgp: Double,
    val grossNeededPerShiftEgp: Double,
    val requiredGrossPerKmEgp: Double,
    val requiredGrossPerHourEgp: Double,
    val netPerKmEgp: Double,
    val netPerHourEgp: Double,
)

data class VehicleSetupAssessment(
    val status: VehicleSetupStatus,
    val numbers: VehicleSetupNumbers? = null,
    val issues: List<VehicleSetupIssue> = emptyList(),
) {
    val ready: Boolean
        get() = status == VehicleSetupStatus.READY && numbers != null

    fun hasIssue(field: VehicleSetupField): Boolean = issues.any { it.field == field }
}

/**
 * Deterministic derivation of the captain's operating numbers.
 *
 * Fuel cost per kilometre is a division of the price the captain pays by the
 * distance his car actually covers on that unit, never a remembered rate. When the
 * car runs on both fuels the two costs are blended by the entered kilometre share.
 */
object VehicleSetupCalculator {
    const val MIN_PRICE_EGP_PER_UNIT = 0.01
    const val MAX_PRICE_EGP_PER_UNIT = 1_000.0
    const val MIN_KM_PER_CUBIC_METER = 3.0
    const val MAX_KM_PER_CUBIC_METER = 40.0
    const val MIN_KM_PER_LITRE = 2.0
    const val MAX_KM_PER_LITRE = 50.0
    const val MAX_TARGET_OR_RENT_EGP = 100_000.0
    const val MIN_SHIFT_HOURS = 0.25
    const val MAX_SHIFT_HOURS = 24.0
    const val MIN_ALLOWED_KM_PER_SHIFT = 1.0
    const val MAX_ALLOWED_KM_PER_SHIFT = 2_000.0

    fun assess(setup: VehicleSetup): VehicleSetupAssessment {
        val issues = ArrayList<VehicleSetupIssue>(9)
        val needsGas = setup.fuelMode == FuelMode.GAS || setup.fuelMode == FuelMode.BOTH
        val needsPetrol = setup.fuelMode == FuelMode.PETROL || setup.fuelMode == FuelMode.BOTH

        if (needsGas) {
            checkRange(
                setup.gasPriceEgpPerCubicMeter,
                MIN_PRICE_EGP_PER_UNIT,
                MAX_PRICE_EGP_PER_UNIT,
                VehicleSetupField.GAS_PRICE_PER_CUBIC_METER,
                issues,
            )
            checkRange(
                setup.gasKmPerCubicMeter,
                MIN_KM_PER_CUBIC_METER,
                MAX_KM_PER_CUBIC_METER,
                VehicleSetupField.GAS_KM_PER_CUBIC_METER,
                issues,
            )
        }
        if (needsPetrol) {
            checkRange(
                setup.petrolPriceEgpPerLitre,
                MIN_PRICE_EGP_PER_UNIT,
                MAX_PRICE_EGP_PER_UNIT,
                VehicleSetupField.PETROL_PRICE_PER_LITRE,
                issues,
            )
            checkRange(
                setup.petrolKmPerLitre,
                MIN_KM_PER_LITRE,
                MAX_KM_PER_LITRE,
                VehicleSetupField.PETROL_KM_PER_LITRE,
                issues,
            )
        }
        if (setup.fuelMode == FuelMode.BOTH) {
            checkRange(
                setup.gasSharePercent,
                0.0,
                100.0,
                VehicleSetupField.GAS_SHARE_PERCENT,
                issues,
            )
        }
        checkRange(
            setup.netTargetEgpPerShift,
            0.0,
            MAX_TARGET_OR_RENT_EGP,
            VehicleSetupField.NET_TARGET_PER_SHIFT,
            issues,
        )
        checkRange(
            setup.rentEgpPerShift,
            0.0,
            MAX_TARGET_OR_RENT_EGP,
            VehicleSetupField.RENT_PER_SHIFT,
            issues,
        )
        checkRange(
            setup.shiftHours,
            MIN_SHIFT_HOURS,
            MAX_SHIFT_HOURS,
            VehicleSetupField.SHIFT_HOURS,
            issues,
        )
        checkRange(
            setup.allowedKmPerShift,
            MIN_ALLOWED_KM_PER_SHIFT,
            MAX_ALLOWED_KM_PER_SHIFT,
            VehicleSetupField.ALLOWED_KM_PER_SHIFT,
            issues,
        )

        val status = when {
            issues.any { it.kind == VehicleSetupIssueKind.MISSING } -> VehicleSetupStatus.NEEDS_DATA
            issues.isNotEmpty() -> VehicleSetupStatus.INVALID_INPUT
            else -> VehicleSetupStatus.READY
        }
        if (status != VehicleSetupStatus.READY) {
            return VehicleSetupAssessment(status = status, numbers = null, issues = issues)
        }

        val allowedKm = requireNotNull(setup.allowedKmPerShift)
        val shiftHours = requireNotNull(setup.shiftHours)
        val netTarget = requireNotNull(setup.netTargetEgpPerShift)
        val rent = requireNotNull(setup.rentEgpPerShift)

        val gasCostPerKm = if (needsGas) {
            requireNotNull(setup.gasPriceEgpPerCubicMeter) / requireNotNull(setup.gasKmPerCubicMeter)
        } else {
            null
        }
        val petrolCostPerKm = if (needsPetrol) {
            requireNotNull(setup.petrolPriceEgpPerLitre) / requireNotNull(setup.petrolKmPerLitre)
        } else {
            null
        }
        val fuelCostPerKm = when (setup.fuelMode) {
            FuelMode.GAS -> requireNotNull(gasCostPerKm)
            FuelMode.PETROL -> requireNotNull(petrolCostPerKm)
            FuelMode.BOTH -> {
                val gasShare = requireNotNull(setup.gasSharePercent) / 100.0
                requireNotNull(gasCostPerKm) * gasShare +
                    requireNotNull(petrolCostPerKm) * (1.0 - gasShare)
            }
        }
        if (!listOfNotNull(gasCostPerKm, petrolCostPerKm, fuelCostPerKm).all(Double::isFinite)) {
            return VehicleSetupAssessment(status = VehicleSetupStatus.INVALID_INPUT)
        }

        val fuelCostPerShift = fuelCostPerKm * allowedKm
        val grossNeededPerShift = netTarget + rent + fuelCostPerShift
        val numbers = VehicleSetupNumbers(
            gasCostPerKmEgp = gasCostPerKm,
            petrolCostPerKmEgp = petrolCostPerKm,
            fuelCostPerKmEgp = fuelCostPerKm,
            fuelCostPerShiftEgp = fuelCostPerShift,
            grossNeededPerShiftEgp = grossNeededPerShift,
            requiredGrossPerKmEgp = grossNeededPerShift / allowedKm,
            requiredGrossPerHourEgp = grossNeededPerShift / shiftHours,
            netPerKmEgp = netTarget / allowedKm,
            netPerHourEgp = netTarget / shiftHours,
        )
        return VehicleSetupAssessment(status = VehicleSetupStatus.READY, numbers = numbers)
    }

    private fun checkRange(
        value: Double?,
        minimum: Double,
        maximum: Double,
        field: VehicleSetupField,
        issues: MutableList<VehicleSetupIssue>,
    ) {
        if (value == null) {
            issues += VehicleSetupIssue(field, VehicleSetupIssueKind.MISSING)
            return
        }
        if (!value.isFinite() || value < minimum || value > maximum) {
            issues += VehicleSetupIssue(field, VehicleSetupIssueKind.OUT_OF_RANGE)
        }
    }
}
