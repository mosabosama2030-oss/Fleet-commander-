package com.mosaabai.fleetcommander.settings

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/** Number rendering for the setup screen and for the derived figures it shows. */
object VehicleSetupFormat {
    /** Two decimals, or an em-free dash when the figure is not known yet. */
    fun money(value: Double?): String =
        if (value == null || !value.isFinite()) "—" else String.format(Locale.US, "%.2f", value)

    /** Text for an editable field: whole numbers stay whole, fractions keep two decimals. */
    fun input(value: Double?): String {
        if (value == null || !value.isFinite()) return ""
        val rounded = floor(value)
        return if (abs(value - rounded) < 1e-9 && abs(value) < 1_000_000_000.0) {
            String.format(Locale.US, "%.0f", rounded)
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    /** One to three decimals, for a rate the captain should see before rounding hides it. */
    fun rate(value: Double?): String =
        if (value == null || !value.isFinite()) "—" else String.format(Locale.US, "%.3f", value)
}
