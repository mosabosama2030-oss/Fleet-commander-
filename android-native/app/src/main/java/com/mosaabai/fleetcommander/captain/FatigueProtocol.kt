package com.mosaabai.fleetcommander.captain

import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.ShiftSessionPolicy

/** Limits are the captain's own choice; they are not medical thresholds. */
data class FatigueLimits(val continuousMinutes: Long, val totalActiveMinutes: Long)

enum class FatigueAdvice { OK, TAKE_BREAK, END_SHIFT }

/** PROPOSED. */
object FatigueProtocol {
    fun advise(session: ShiftSession, limits: FatigueLimits, nowEpochMillis: Long): FatigueAdvice {
        require(limits.continuousMinutes > 0 && limits.totalActiveMinutes > 0) { "Limits must be positive" }
        if (session.endedAtEpochMillis != null) return FatigueAdvice.OK
        val total = ShiftSessionPolicy.activeElapsedMillis(session, nowEpochMillis) / 60_000
        // While running, the last transition is the start or the latest resume.
        val continuous = if (session.pauseStartedAtEpochMillis != null) 0L
        else (nowEpochMillis - session.lastTransitionAtEpochMillis).coerceAtLeast(0) / 60_000
        return when {
            total >= limits.totalActiveMinutes -> FatigueAdvice.END_SHIFT
            continuous >= limits.continuousMinutes -> FatigueAdvice.TAKE_BREAK
            else -> FatigueAdvice.OK
        }
    }
}
