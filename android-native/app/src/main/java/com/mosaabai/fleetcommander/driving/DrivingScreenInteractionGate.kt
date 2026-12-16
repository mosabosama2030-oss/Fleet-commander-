package com.mosaabai.fleetcommander.driving

/**
 * Allows screen editing only while the vehicle is verifiably stationary on a fresh GPS fix.
 * Initial setup is allowed before tracking starts, but once a driving phase is selected,
 * missing/stale/unknown telemetry locks all editing until a fresh stationary fix is available.
 */
object DrivingScreenInteractionGate {
    const val MAX_LOCATION_AGE_MILLIS = 30_000L
    const val MOVING_SPEED_THRESHOLD_KMH = 5.0

    fun canInteract(
        telemetry: DrivingTelemetrySnapshot,
        nowEpochMillis: Long,
    ): Boolean {
        if (nowEpochMillis < 0L) return false

        val initialSetup = telemetry.phase == DrivingPhase.UNKNOWN &&
            telemetry.lastFixEpochMillis == null &&
            telemetry.speedKmh == null
        if (initialSetup) return true

        val fixAt = telemetry.lastFixEpochMillis ?: return false
        val ageMillis = nowEpochMillis - fixAt
        if (ageMillis !in 0L..MAX_LOCATION_AGE_MILLIS) return false

        val speed = telemetry.speedKmh ?: return false
        return speed.isFinite() &&
            speed >= 0.0 &&
            speed < MOVING_SPEED_THRESHOLD_KMH
    }
}
