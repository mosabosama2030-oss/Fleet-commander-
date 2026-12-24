package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.operations.RentalActivityType
import com.mosaabai.fleetcommander.operations.RentalPeriodActivity
import com.mosaabai.fleetcommander.operations.RentalPeriodLedger
import com.mosaabai.fleetcommander.operations.RentalPeriodStatus
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Converts completed explicit driving phases into paid-period intervals.
 * The last accepted GPS fix plus a 60-second continuity allowance bounds the
 * phase, so process/service downtime is never silently billed as active driving.
 */
object RentalPeriodPhaseRecorder {
    private const val GPS_CONTINUITY_ALLOWANCE_MILLIS = 60_000L

    fun createActivity(
        previous: DrivingTelemetrySnapshot,
        phaseEndedAtEpochMillis: Long,
        period: RentalPeriodLedger?,
    ): RentalPeriodActivity? {
        if (period == null || period.status != RentalPeriodStatus.OPEN) return null
        val type = when (previous.phase) {
            DrivingPhase.UNKNOWN -> return null
            DrivingPhase.SEARCHING_EMPTY -> RentalActivityType.SEARCH_WAIT
            DrivingPhase.APPROACHING_PICKUP_UNPAID -> RentalActivityType.PICKUP_APPROACH
            DrivingPhase.PASSENGER_ONBOARD -> RentalActivityType.PASSENGER_RIDE
            DrivingPhase.EMPTY_RETURNING -> RentalActivityType.EMPTY_RETURN
            DrivingPhase.REPOSITIONING -> RentalActivityType.REPOSITION
        }
        val phaseStart = previous.phaseStartedAtEpochMillis ?: return null
        val phaseGapBaseline = previous.phaseStartGapCountAtStart ?: return null
        if (phaseGapBaseline != previous.unobservedGapCount) return null
        val lastFix = previous.lastFixEpochMillis ?: return null
        if (phaseEndedAtEpochMillis < 0L || lastFix < phaseStart) return null

        val coverageMillis = (period.coverageMinutes * 60_000.0)
            .takeIf { it.isFinite() && it in 1.0..604_800_000.0 }
            ?.toLong() ?: return null
        val periodEnd = runCatching {
            Math.addExact(period.startedAtEpochMillis, coverageMillis)
        }.getOrNull() ?: return null
        val freshnessEnd = runCatching {
            Math.addExact(lastFix, GPS_CONTINUITY_ALLOWANCE_MILLIS)
        }.getOrNull() ?: Long.MAX_VALUE
        val start = maxOf(phaseStart, period.startedAtEpochMillis)
        val end = minOf(phaseEndedAtEpochMillis, periodEnd, freshnessEnd)
        if (end <= start) return null

        val durationMinutes = (end - start) / 60_000.0
        if (!durationMinutes.isFinite() || durationMinutes < 0.01) return null
        val identity = listOf(period.id, previous.shiftId.orEmpty(), previous.phase.name, start.toString())
            .joinToString("|")
        val id = UUID.nameUUIDFromBytes(identity.toByteArray(StandardCharsets.UTF_8)).toString()
        return RentalPeriodActivity(
            id = id,
            type = type,
            durationMinutes = durationMinutes,
            recordedAtEpochMillis = end,
            startedAtEpochMillis = start,
            endedAtEpochMillis = end,
        )
    }
}
