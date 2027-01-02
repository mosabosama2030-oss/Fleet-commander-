package com.mosaabai.fleetcommander.settings

/**
 * Everything the captain enters once about his car and his shift.
 *
 * Every cost the app uses afterwards (EGP per km, EGP per shift, EGP per hour) is
 * derived from these inputs by [VehicleSetupCalculator]. None of those figures is
 * typed by hand, so changing a fuel price or the allowed kilometres moves every
 * number that depends on it.
 *
 * A null input means "not entered yet". A missing input is never read as zero.
 */
enum class FuelMode {
    GAS,
    PETROL,
    BOTH,
}

/** The inputs that can block a derivation, in the order the screen shows them. */
enum class VehicleSetupField {
    GAS_PRICE_PER_CUBIC_METER,
    GAS_KM_PER_CUBIC_METER,
    PETROL_PRICE_PER_LITRE,
    PETROL_KM_PER_LITRE,
    GAS_SHARE_PERCENT,
    IDLE_PETROL_PER_SHIFT,
    NET_TARGET_PER_SHIFT,
    RENT_PER_SHIFT,
    SHIFT_HOURS,
    ALLOWED_KM_PER_SHIFT,
}

/** CNG price in EGP per cubic metre. */
const val DEFAULT_GAS_PRICE_EGP_PER_CUBIC_METER = 15.50

/** Kilometres the car covers on one cubic metre of CNG. */
const val DEFAULT_GAS_KM_PER_CUBIC_METER = 11.0

/** Petrol 92 price in EGP per litre. */
const val DEFAULT_PETROL_PRICE_EGP_PER_LITRE = 24.50

const val DEFAULT_NET_TARGET_EGP_PER_SHIFT = 1000.0

const val DEFAULT_RENT_EGP_PER_SHIFT = 500.0

const val DEFAULT_SHIFT_HOURS = 8.0

const val DEFAULT_ALLOWED_KM_PER_SHIFT = 200.0

data class VehicleSetup(
    val fuelMode: FuelMode = FuelMode.GAS,
    val gasPriceEgpPerCubicMeter: Double? = DEFAULT_GAS_PRICE_EGP_PER_CUBIC_METER,
    val gasKmPerCubicMeter: Double? = DEFAULT_GAS_KM_PER_CUBIC_METER,
    val petrolPriceEgpPerLitre: Double? = DEFAULT_PETROL_PRICE_EGP_PER_LITRE,
    /**
     * Kilometres per litre of petrol. No verified figure exists for this car yet,
     * so it stays empty until the captain enters it instead of being guessed.
     */
    val petrolKmPerLitre: Double? = null,
    /** Share of the shift's kilometres driven on gas when [fuelMode] is [FuelMode.BOTH]. */
    val gasSharePercent: Double? = null,
    /**
     * Petrol the engine burns while warming up and idling across one shift, in EGP.
     * The car drives on gas but still draws petrol, so this is a separate line and
     * not folded into the gas burn rate. Empty means the captain has not entered it
     * yet; the derivation then shows it as an explicit, visible zero.
     */
    val idlePetrolEgpPerShift: Double? = null,
    val netTargetEgpPerShift: Double? = DEFAULT_NET_TARGET_EGP_PER_SHIFT,
    val rentEgpPerShift: Double? = DEFAULT_RENT_EGP_PER_SHIFT,
    val shiftHours: Double? = DEFAULT_SHIFT_HOURS,
    val allowedKmPerShift: Double? = DEFAULT_ALLOWED_KM_PER_SHIFT,
) {
    companion object {
        /** The captain's verified figures. The petrol burn rate stays empty on purpose. */
        val DEFAULTS = VehicleSetup()

        /** Nothing entered yet; used when a stored file omits a key. */
        val EMPTY = VehicleSetup(
            fuelMode = FuelMode.GAS,
            gasPriceEgpPerCubicMeter = null,
            gasKmPerCubicMeter = null,
            petrolPriceEgpPerLitre = null,
            petrolKmPerLitre = null,
            gasSharePercent = null,
            idlePetrolEgpPerShift = null,
            netTargetEgpPerShift = null,
            rentEgpPerShift = null,
            shiftHours = null,
            allowedKmPerShift = null,
        )
    }
}

/** A saved setup plus when it was written, so the screen can show the last save. */
data class VehicleSetupDocument(
    val setup: VehicleSetup,
    val savedAtEpochMillis: Long? = null,
)
