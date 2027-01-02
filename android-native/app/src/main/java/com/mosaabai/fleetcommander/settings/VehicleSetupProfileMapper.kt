package com.mosaabai.fleetcommander.settings

import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.operations.VehicleRentalMode

/**
 * Turns the captain's setup into the operating profile the shift and economics
 * engines already read, so the app decides with the same numbers the setup screen
 * shows.
 *
 * The blended figure already includes the shift's warm-up petrol, so the engines
 * decide with the same total the setup screen shows.
 *
 * Fuel is handed over in whichever form the profile can carry exactly:
 * - petrol only: the litre pair (litres per 100 km and EGP per litre);
 * - gas, or gas and petrol together: the blended EGP-per-km figure, because a
 *   cubic metre of CNG is not a litre and a mix is not one price.
 *
 * Settings this screen does not own (maintenance per km, the per-km floor, the
 * full-day rent) are carried over from [existing] untouched: this screen does not
 * invent a per-km decision floor, it only derives the shift-level requirement.
 *
 * Returns null while the setup is not ready, so an incomplete setup can never be
 * written over a good profile.
 */
/** The captain's assumption: maintenance is not part of his maths, and it is shown as zero. */
const val DEFAULT_MAINTENANCE_EGP_PER_KM = 0.0

fun VehicleSetup.toOperatingProfile(
    updatedAtEpochMillis: Long,
    existing: VehicleOperatingProfile? = null,
): VehicleOperatingProfile? {
    val assessment = VehicleSetupCalculator.assess(this)
    val numbers = assessment.numbers ?: return null
    if (!assessment.ready) return null

    val petrolOnly = fuelMode == FuelMode.PETROL
    val fuelConsumption = if (petrolOnly) {
        100.0 / requireNotNull(petrolKmPerLitre)
    } else {
        null
    }
    val fuelPrice = if (petrolOnly) requireNotNull(petrolPriceEgpPerLitre) else null
    val blended = if (petrolOnly) null else numbers.fuelCostPerKmEgp

    val rent = rentEgpPerShift
    val coverageMinutes = shiftHours?.let { it * 60.0 }
    val noRent = rent != null && rent <= 0.0

    return VehicleOperatingProfile(
        fuelConsumptionLitersPer100Km = fuelConsumption,
        fuelPriceEgpPerLiter = fuelPrice,
        maintenanceCostEgpPerKm = existing?.maintenanceCostEgpPerKm ?: DEFAULT_MAINTENANCE_EGP_PER_KM,
        minimumNetPerHourEgp = numbers.netPerHourEgp,
        minimumNetPerKmEgp = existing?.minimumNetPerKmEgp,
        updatedAtEpochMillis = updatedAtEpochMillis,
        blendedFuelCostEgpPerKm = blended,
        rentalPerShiftEgp = if (noRent) null else rent,
        // A confirmed no-rent profile must carry no rental amount or coverage at all,
        // otherwise the operations rules reject it.
        rentalFullDayEgp = if (noRent) null else existing?.rentalFullDayEgp,
        rentalMode = if (noRent) {
            VehicleRentalMode.NO_RENT
        } else {
            VehicleRentalMode.PER_SHIFT
        },
        shiftCoverageMinutes = if (noRent) null else coverageMinutes,
        fullDayCoverageMinutes = if (noRent) null else existing?.fullDayCoverageMinutes,
    )
}
