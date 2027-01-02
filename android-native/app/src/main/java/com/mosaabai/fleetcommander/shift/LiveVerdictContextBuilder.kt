package com.mosaabai.fleetcommander.shift

/**
 * The live state the verdict needs, assembled from what the app already stores.
 *
 * It exists so the decision card reads the same numbers the driving screen and
 * the shift forecast read, instead of recalculating a private copy of them.
 */
data class LiveVerdictInputs(
    val targetNetEgp: Double?,
    val actualNetEgp: Double?,
    val remainingMinutes: Double?,
    val remainingKilometers: Double?,
    val shiftTotalMinutes: Double,
    val shiftTotalKilometers: Double,
    val rentPerShiftEgp: Double?,
    val blendedFuelCostEgpPerKm: Double?,
    val maintenanceCostEgpPerKm: Double?,
    val otherCostEgp: Double? = 0.0,
    val targetNetPerKmEgp: Double?,
    val platformCommissionPercent: Double = LiveVerdictContext.DEFAULT_DIDI_COMMISSION_PERCENT,
    val bonuses: List<PlatformBonus> = emptyList(),
    val surge: SurgeContext? = null,
    val serviceClass: String? = null,
    val minuteOfDay: Int? = null,
    val tripsDoneInShift: Int? = null,
    /** The driver's own configured net-per-hour floor, used when the shift goal is unknown. */
    val explicitNetPerHourTargetEgp: Double? = null,
)

object LiveVerdictContextBuilder {

    /**
     * The hourly target is the driver's own pace, raised when the shift is behind
     * its goal: the gap still has to be earned in the hours that are left.
     *
     * Both terms are net figures that already carry the rental share, because the
     * rent is paid by time and not by trip.
     */
    fun build(inputs: LiveVerdictInputs): LiveVerdictContext {
        val shiftHours = inputs.shiftTotalMinutes.takeIf { it.isFinite() && it > 0.0 }?.div(60.0)
        val rentPerHour = inputs.rentPerShiftEgp
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { rent -> shiftHours?.let { rent / it } }

        val configuredFloor = inputs.explicitNetPerHourTargetEgp
            ?.takeIf { it.isFinite() && it > 0.0 }
        val basePace = inputs.targetNetEgp
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { target -> shiftHours?.let { (target + (inputs.rentPerShiftEgp ?: 0.0)) / it } }

        val remainingHours = inputs.remainingMinutes
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.div(60.0)
        val behindPace = if (
            remainingHours != null &&
            inputs.targetNetEgp != null &&
            inputs.actualNetEgp != null &&
            inputs.targetNetEgp.isFinite() &&
            inputs.actualNetEgp.isFinite()
        ) {
            val gap = (inputs.targetNetEgp - inputs.actualNetEgp).coerceAtLeast(0.0)
            gap / remainingHours + (rentPerHour ?: 0.0)
        } else {
            null
        }

        val targetPerHour = listOfNotNull(basePace, behindPace, configuredFloor).maxOrNull()

        return LiveVerdictContext(
            blendedFuelCostEgpPerKm = inputs.blendedFuelCostEgpPerKm,
            maintenanceCostEgpPerKm = inputs.maintenanceCostEgpPerKm,
            otherCostEgp = inputs.otherCostEgp ?: 0.0,
            targetNetPerHourEgp = targetPerHour,
            targetNetPerKmEgp = inputs.targetNetPerKmEgp,
            platformCommissionPercent = inputs.platformCommissionPercent,
            remainingShiftMinutes = inputs.remainingMinutes,
            remainingShiftKilometers = inputs.remainingKilometers,
            shiftTotalMinutes = inputs.shiftTotalMinutes,
            shiftTotalKilometers = inputs.shiftTotalKilometers,
            bonuses = inputs.bonuses,
            surge = inputs.surge,
            serviceClass = inputs.serviceClass,
            minuteOfDay = inputs.minuteOfDay,
            tripsDoneInShift = inputs.tripsDoneInShift,
        )
    }
}
