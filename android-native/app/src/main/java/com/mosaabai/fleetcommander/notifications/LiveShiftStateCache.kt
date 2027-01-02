package com.mosaabai.fleetcommander.notifications

import android.content.Context
import com.mosaabai.fleetcommander.core.ShiftSessionPolicy
import com.mosaabai.fleetcommander.data.LocalConversationRepository
import com.mosaabai.fleetcommander.driving.DrivingTelemetryStore
import com.mosaabai.fleetcommander.driving.ShiftDistanceBudgetPolicy
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import java.util.Calendar
import com.mosaabai.fleetcommander.settings.DEFAULT_MAINTENANCE_EGP_PER_KM

/**
 * Serves the shift snapshot the verdict needs, from memory.
 *
 * Three encrypted stores were being read and decrypted for every offer, on the
 * path that has to answer inside 300 ms. Here they are read when the verdict
 * service starts and again only when the snapshot is older than
 * [ttlMillis] or the driver changed something ([invalidate]).
 */
internal class LiveShiftStateCache(
    context: Context,
    private val ttlMillis: Long = LIVE_SHIFT_STATE_TTL_MILLIS,
) {
    private val appContext = context.applicationContext
    private var cached: LiveShiftState? = null
    private var cachedAtMillis: Long = 0L

    @Synchronized
    fun state(nowEpochMillis: Long): LiveShiftState {
        val current = cached
        if (current != null && nowEpochMillis - cachedAtMillis < ttlMillis) return current
        val loaded = load(nowEpochMillis)
        cached = loaded
        cachedAtMillis = nowEpochMillis
        return loaded
    }

    /** Called when the driver saves the vehicle profile or a shift starts or ends. */
    @Synchronized
    fun invalidate() {
        cached = null
        cachedAtMillis = 0L
    }

    /** Reads the stores once before any offer arrives. */
    fun warmUp(nowEpochMillis: Long = System.currentTimeMillis()) {
        state(nowEpochMillis)
    }

    private fun load(nowEpochMillis: Long): LiveShiftState = runCatching {
        val profile = DriverOperationsStore(appContext).load().vehicleProfile
        val telemetry = DrivingTelemetryStore(appContext).load()
        val budget = telemetry.shiftBudget
        val distanceBudget = ShiftDistanceBudgetPolicy.evaluate(
            maximumShiftKilometers = budget.maximumShiftKilometers,
            distanceBeforeTrackingKm = budget.distanceBeforeTrackingKm,
            observedDistanceKm = telemetry.accumulatedDistanceKm,
            unobservedGapCount = telemetry.unobservedGapCount,
            gpsGapDistanceCorrectionKm = budget.gpsGapDistanceCorrectionKm,
        )
        LiveShiftState(
            targetNetEgp = budget.targetNetEgp,
            actualNetEgp = budget.actualNetOverrideEgp,
            plannedMinutes = budget.plannedMinutes,
            elapsedMinutes = activeShiftElapsedMinutes(nowEpochMillis),
            maximumShiftKilometers = budget.maximumShiftKilometers,
            accountedKilometers = distanceBudget.accountedDistanceKm,
            rentPerShiftEgp = profile?.selectedRentalAmountEgp(),
            blendedFuelCostEgpPerKm = profile?.blendedFuelCostEgpPerKm,
            fuelConsumptionLitersPer100Km = profile?.fuelConsumptionLitersPer100Km,
            fuelPriceEgpPerLiter = profile?.fuelPriceEgpPerLiter,
            maintenanceCostEgpPerKm = profile?.maintenanceCostEgpPerKm ?: DEFAULT_MAINTENANCE_EGP_PER_KM,
            targetNetPerKmEgp = profile?.minimumNetPerKmEgp,
            targetNetPerHourEgp = profile?.minimumNetPerHourEgp,
            minuteOfDay = minuteOfDay(nowEpochMillis),
        )
    }.getOrElse {
        // A store that cannot be read is a missing input, not a default.
        LiveShiftState(minuteOfDay = minuteOfDay(nowEpochMillis))
    }

    private fun activeShiftElapsedMinutes(nowEpochMillis: Long): Double? {
        val state = runCatching { LocalConversationRepository(appContext).loadState() }.getOrNull()
        val active = state?.shiftSessions?.lastOrNull { it.endedAtEpochMillis == null } ?: return null
        return ShiftSessionPolicy.activeElapsedMillis(active, nowEpochMillis) / 60_000.0
    }

    private fun minuteOfDay(nowEpochMillis: Long): Int {
        val calendar = Calendar.getInstance().apply { timeInMillis = nowEpochMillis }
        return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    }
}
