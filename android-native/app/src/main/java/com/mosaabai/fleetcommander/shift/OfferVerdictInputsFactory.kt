package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideProviderSystem

/**
 * Assembles the verdict inputs from the numbers the app already holds.
 *
 * Kept free of Android types so the arithmetic that turns a shift goal into an
 * hourly target, and a fuel price into a per-kilometer cost, is tested directly.
 */
object OfferVerdictInputsFactory {

    const val DEFAULT_SHIFT_MINUTES = 480.0
    const val DEFAULT_SHIFT_KILOMETERS = 200.0

    fun build(
        targetNetEgp: Double?,
        actualNetEgp: Double?,
        plannedMinutes: Double?,
        elapsedMinutes: Double?,
        maximumShiftKilometers: Double?,
        accountedKilometers: Double?,
        rentPerShiftEgp: Double?,
        blendedFuelCostEgpPerKm: Double?,
        fuelConsumptionLitersPer100Km: Double?,
        fuelPriceEgpPerLiter: Double?,
        maintenanceCostEgpPerKm: Double?,
        targetNetPerKmEgp: Double?,
        targetNetPerHourEgp: Double?,
        minuteOfDay: Int?,
        serviceClass: String?,
        tripsDoneInShift: Int?,
        bonuses: List<PlatformBonus> = emptyList(),
        surge: SurgeContext? = null,
        assumedCommissionPercent: Double = LiveVerdictContext.DEFAULT_DIDI_COMMISSION_PERCENT,
    ): LiveVerdictInputs {
        val shiftMinutes = plannedMinutes?.takeIf { it.isFinite() && it > 0.0 } ?: DEFAULT_SHIFT_MINUTES
        val shiftKilometers = maximumShiftKilometers
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: DEFAULT_SHIFT_KILOMETERS

        val remainingMinutes = if (elapsedMinutes != null && elapsedMinutes.isFinite() && elapsedMinutes >= 0.0) {
            (shiftMinutes - elapsedMinutes).coerceAtLeast(0.0)
        } else {
            null
        }
        val remainingKilometers = if (accountedKilometers != null && accountedKilometers.isFinite() && accountedKilometers >= 0.0) {
            (shiftKilometers - accountedKilometers).coerceAtLeast(0.0)
        } else {
            null
        }

        return LiveVerdictInputs(
            targetNetEgp = targetNetEgp,
            actualNetEgp = actualNetEgp,
            remainingMinutes = remainingMinutes,
            remainingKilometers = remainingKilometers,
            shiftTotalMinutes = shiftMinutes,
            shiftTotalKilometers = shiftKilometers,
            rentPerShiftEgp = rentPerShiftEgp,
            blendedFuelCostEgpPerKm = blendedFuelCost(blendedFuelCostEgpPerKm, fuelConsumptionLitersPer100Km, fuelPriceEgpPerLiter),
            maintenanceCostEgpPerKm = maintenanceCostEgpPerKm,
            targetNetPerKmEgp = targetNetPerKmEgp,
            explicitNetPerHourTargetEgp = targetNetPerHourEgp,
            platformCommissionPercent = assumedCommissionPercent,
            bonuses = bonuses,
            surge = surge,
            serviceClass = serviceClass,
            minuteOfDay = minuteOfDay,
            tripsDoneInShift = tripsDoneInShift,
        )
    }

    /**
     * The fuel cost per kilometre is derived from the tank figures, never typed in
     * as a stand-alone number. A saved blended value wins because the driver set it.
     */
    fun blendedFuelCost(
        blendedFuelCostEgpPerKm: Double?,
        fuelConsumptionLitersPer100Km: Double?,
        fuelPriceEgpPerLiter: Double?,
    ): Double? {
        blendedFuelCostEgpPerKm
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { return it }
        val consumption = fuelConsumptionLitersPer100Km?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val price = fuelPriceEgpPerLiter?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val perKm = consumption / 100.0 * price
        return perKm.takeIf { it.isFinite() && it >= 0.0 }
    }

    /** The service class a bonus can be scoped to, read from the card's own system badge. */
    fun serviceClassOf(system: RideProviderSystem): String? = when (system) {
        RideProviderSystem.FLEX -> "Flex"
        RideProviderSystem.WASALNY -> "Wasalny"
        RideProviderSystem.DIDI -> "DiDi"
        RideProviderSystem.UBER -> "Uber"
        RideProviderSystem.UNKNOWN -> null
    }
}
