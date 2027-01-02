package com.mosaabai.fleetcommander.notifications

import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import com.mosaabai.fleetcommander.shift.LiveVerdictContextBuilder
import com.mosaabai.fleetcommander.shift.OfferVerdictInputsFactory

/**
 * Everything the verdict needs from the shift, read once and reused.
 *
 * Reading it per offer costs three encrypted store reads on the critical path,
 * while the values change only when the driver edits the vehicle profile or a
 * shift transition happens. This snapshot is the "prepare the vehicle profile
 * before the event" half of the latency work: the stores are read when the
 * service starts and when the snapshot goes stale, never while an offer is
 * counting down.
 */
data class LiveShiftState(
    val targetNetEgp: Double? = null,
    val actualNetEgp: Double? = null,
    val plannedMinutes: Double? = null,
    val elapsedMinutes: Double? = null,
    val maximumShiftKilometers: Double? = null,
    val accountedKilometers: Double? = null,
    val rentPerShiftEgp: Double? = null,
    val blendedFuelCostEgpPerKm: Double? = null,
    val fuelConsumptionLitersPer100Km: Double? = null,
    val fuelPriceEgpPerLiter: Double? = null,
    val maintenanceCostEgpPerKm: Double? = null,
    val targetNetPerKmEgp: Double? = null,
    val targetNetPerHourEgp: Double? = null,
    val minuteOfDay: Int? = null,
) {
    /** The per-offer work left: fold the card's service class into the cached state. */
    fun toVerdictContext(serviceClass: String?): LiveVerdictContext =
        LiveVerdictContextBuilder.build(
            OfferVerdictInputsFactory.build(
                targetNetEgp = targetNetEgp,
                actualNetEgp = actualNetEgp,
                plannedMinutes = plannedMinutes,
                elapsedMinutes = elapsedMinutes,
                maximumShiftKilometers = maximumShiftKilometers,
                accountedKilometers = accountedKilometers,
                rentPerShiftEgp = rentPerShiftEgp,
                blendedFuelCostEgpPerKm = blendedFuelCostEgpPerKm,
                fuelConsumptionLitersPer100Km = fuelConsumptionLitersPer100Km,
                fuelPriceEgpPerLiter = fuelPriceEgpPerLiter,
                maintenanceCostEgpPerKm = maintenanceCostEgpPerKm,
                targetNetPerKmEgp = targetNetPerKmEgp,
                targetNetPerHourEgp = targetNetPerHourEgp,
                minuteOfDay = minuteOfDay,
                serviceClass = serviceClass,
                tripsDoneInShift = null,
            ),
        )
}

/**
 * How long a snapshot stays good. The elapsed shift minutes move with the clock,
 * so the snapshot is refreshed well inside the smallest change the verdict cares
 * about, and every profile/shift write can invalidate it immediately.
 */
const val LIVE_SHIFT_STATE_TTL_MILLIS: Long = 15_000L
