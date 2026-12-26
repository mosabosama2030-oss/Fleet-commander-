package com.mosaabai.fleetcommander.operations

import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import kotlin.math.abs
import kotlin.math.roundToLong

/** Driver text input for the shift protocols. Blank or unreadable is null, never zero. */
object ShiftProtocolInput {
    private const val MAX_VALUE = 1_000_000_000.0

    /** EGP text to piasters. More than two decimals or a negative value is rejected. */
    fun piasters(raw: String): Long? {
        val scaled = (number(raw) ?: return null) * 100
        val rounded = scaled.roundToLong()
        return rounded.takeIf { abs(scaled - rounded) < 0.001 }
    }

    fun odometerKm(raw: String): Long? {
        val value = number(raw) ?: return null
        return value.toLong().takeIf { it.toDouble() == value }
    }

    private fun number(raw: String): Double? =
        LocalizedDecimalInput.parse(raw)?.takeIf { it in 0.0..MAX_VALUE }
}
