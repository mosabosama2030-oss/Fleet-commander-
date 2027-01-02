package com.mosaabai.fleetcommander.settings

/**
 * Versioned text form of [VehicleSetupDocument].
 *
 * Decoding starts from [VehicleSetup.EMPTY] and fills only the keys the file
 * actually contains, so a truncated or older file surfaces as missing inputs
 * instead of silently falling back to remembered defaults.
 */
object VehicleSetupCodec {
    private const val HEADER = "FCVS1"
    private const val KEY_FUEL_MODE = "fuelMode"
    private const val KEY_GAS_PRICE = "gasPriceEgpPerCubicMeter"
    private const val KEY_GAS_KM = "gasKmPerCubicMeter"
    private const val KEY_PETROL_PRICE = "petrolPriceEgpPerLitre"
    private const val KEY_PETROL_KM = "petrolKmPerLitre"
    private const val KEY_GAS_SHARE = "gasSharePercent"
    private const val KEY_IDLE_PETROL = "idlePetrolEgpPerShift"
    private const val KEY_NET_TARGET = "netTargetEgpPerShift"
    private const val KEY_RENT = "rentEgpPerShift"
    private const val KEY_SHIFT_HOURS = "shiftHours"
    private const val KEY_ALLOWED_KM = "allowedKmPerShift"
    private const val KEY_SAVED_AT = "savedAtEpochMillis"

    fun encode(document: VehicleSetupDocument): String {
        val setup = document.setup
        return buildString {
            append(HEADER).append('\n')
            append(KEY_FUEL_MODE).append('=').append(setup.fuelMode.name).append('\n')
            appendNumber(KEY_GAS_PRICE, setup.gasPriceEgpPerCubicMeter)
            appendNumber(KEY_GAS_KM, setup.gasKmPerCubicMeter)
            appendNumber(KEY_PETROL_PRICE, setup.petrolPriceEgpPerLitre)
            appendNumber(KEY_PETROL_KM, setup.petrolKmPerLitre)
            appendNumber(KEY_GAS_SHARE, setup.gasSharePercent)
            appendNumber(KEY_IDLE_PETROL, setup.idlePetrolEgpPerShift)
            appendNumber(KEY_NET_TARGET, setup.netTargetEgpPerShift)
            appendNumber(KEY_RENT, setup.rentEgpPerShift)
            appendNumber(KEY_SHIFT_HOURS, setup.shiftHours)
            appendNumber(KEY_ALLOWED_KM, setup.allowedKmPerShift)
            document.savedAtEpochMillis?.let {
                append(KEY_SAVED_AT).append('=').append(it).append('\n')
            }
        }
    }

    fun decode(raw: String): VehicleSetupDocument? {
        val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty() || lines.first() != HEADER) return null

        var fuelMode = VehicleSetup.EMPTY.fuelMode
        var gasPrice: Double? = null
        var gasKm: Double? = null
        var petrolPrice: Double? = null
        var petrolKm: Double? = null
        var gasShare: Double? = null
        var idlePetrol: Double? = null
        var netTarget: Double? = null
        var rent: Double? = null
        var shiftHours: Double? = null
        var allowedKm: Double? = null
        var savedAt: Long? = null

        for (line in lines.drop(1)) {
            val separator = line.indexOf('=')
            if (separator <= 0) return null
            val key = line.substring(0, separator).trim()
            val value = line.substring(separator + 1).trim()
            when (key) {
                KEY_FUEL_MODE -> {
                    fuelMode = FuelMode.entries.firstOrNull { it.name == value } ?: return null
                }
                KEY_GAS_PRICE -> gasPrice = value.toDoubleOrNull() ?: return null
                KEY_GAS_KM -> gasKm = value.toDoubleOrNull() ?: return null
                KEY_PETROL_PRICE -> petrolPrice = value.toDoubleOrNull() ?: return null
                KEY_PETROL_KM -> petrolKm = value.toDoubleOrNull() ?: return null
                KEY_GAS_SHARE -> gasShare = value.toDoubleOrNull() ?: return null
                KEY_IDLE_PETROL -> idlePetrol = value.toDoubleOrNull() ?: return null
                KEY_NET_TARGET -> netTarget = value.toDoubleOrNull() ?: return null
                KEY_RENT -> rent = value.toDoubleOrNull() ?: return null
                KEY_SHIFT_HOURS -> shiftHours = value.toDoubleOrNull() ?: return null
                KEY_ALLOWED_KM -> allowedKm = value.toDoubleOrNull() ?: return null
                KEY_SAVED_AT -> savedAt = value.toLongOrNull() ?: return null
                else -> Unit
            }
        }

        return VehicleSetupDocument(
            setup = VehicleSetup(
                fuelMode = fuelMode,
                gasPriceEgpPerCubicMeter = gasPrice,
                gasKmPerCubicMeter = gasKm,
                petrolPriceEgpPerLitre = petrolPrice,
                petrolKmPerLitre = petrolKm,
                gasSharePercent = gasShare,
                idlePetrolEgpPerShift = idlePetrol,
                netTargetEgpPerShift = netTarget,
                rentEgpPerShift = rent,
                shiftHours = shiftHours,
                allowedKmPerShift = allowedKm,
            ),
            savedAtEpochMillis = savedAt,
        )
    }

    private fun StringBuilder.appendNumber(key: String, value: Double?) {
        if (value == null) return
        append(key).append('=').append(value.toString()).append('\n')
    }
}
