package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import com.mosaabai.fleetcommander.shift.InMotionAction
import com.mosaabai.fleetcommander.shift.InMotionDecision
import com.mosaabai.fleetcommander.shift.InMotionPhase

data class InMotionVoiceAnnouncementInput(
    val phase: DrivingPhase,
    val speedKmh: Double?,
    val lastLocationFixEpochMillis: Long?,
    val nowEpochMillis: Long,
    val voiceEnabled: Boolean,
    val decision: InMotionDecision?,
)

/**
 * Stabilizes in-motion guidance before speaking it.
 *
 * Ordinary advice must be observed consistently more than once and across a minimum
 * stability interval. A stale-location warning is immediate, but only while the last
 * reported movement is recent enough to avoid replaying very old telemetry.
 *
 * This gate never changes the underlying decision and never performs a ride action.
 */
class InMotionVoiceAnnouncementGate(
    private val movingThresholdKmh: Double = 5.0,
    private val maximumTelemetryAgeMillis: Long = 30_000L,
    private val maximumStaleWarningAgeMillis: Long = 120_000L,
    private val minimumStableObservations: Int = 2,
    private val minimumStableDurationMillis: Long = 5_000L,
    private val minimumObservationSpacingMillis: Long = 4_000L,
    private val minimumSpeechIntervalMillis: Long = 20_000L,
) {
    private var pendingKey: String? = null
    private var pendingSinceEpochMillis: Long = 0L
    private var pendingLastObservedAtEpochMillis: Long = 0L
    private var pendingObservationCount: Int = 0
    private var lastSpokenKey: String? = null
    private var lastSpokenAtEpochMillis: Long = 0L

    init {
        require(movingThresholdKmh.isFinite() && movingThresholdKmh >= 0.0)
        require(maximumTelemetryAgeMillis > 0L)
        require(maximumStaleWarningAgeMillis >= maximumTelemetryAgeMillis)
        require(minimumStableObservations >= 2)
        require(minimumStableDurationMillis > 0L)
        require(minimumObservationSpacingMillis > 0L)
        require(minimumSpeechIntervalMillis >= 0L)
    }

    @Synchronized
    fun nextMessage(input: InMotionVoiceAnnouncementInput): String? {
        val decision = input.decision
        if (!input.voiceEnabled || decision == null || input.nowEpochMillis < 0L) {
            clearPending()
            return null
        }

        val expectedPhase = input.phase.toInMotionPhaseOrNull() ?: run {
            clearPending()
            return null
        }
        if (decision.phase != expectedPhase ||
            decision.interactionMode != DriverInteractionMode.VOICE_ONLY
        ) {
            clearPending()
            return null
        }

        val speed = input.speedKmh
        if (speed == null || !speed.isFinite() || speed < movingThresholdKmh) {
            clearPending()
            return null
        }

        val fixAt = input.lastLocationFixEpochMillis
        if (fixAt == null || fixAt <= 0L || fixAt > input.nowEpochMillis) {
            clearPending()
            return null
        }
        val telemetryAgeMillis = input.nowEpochMillis - fixAt
        val staleWarning = decision.action == InMotionAction.STALE_TELEMETRY
        if (staleWarning) {
            if (telemetryAgeMillis <= maximumTelemetryAgeMillis ||
                telemetryAgeMillis > maximumStaleWarningAgeMillis
            ) {
                clearPending()
                return null
            }
        } else if (telemetryAgeMillis > maximumTelemetryAgeMillis) {
            clearPending()
            return null
        }

        // Never ask a moving driver to operate the screen to resolve an unknown phase.
        if (input.phase == DrivingPhase.UNKNOWN) {
            clearPending()
            return null
        }

        val lastSpeechAt = lastSpokenAtEpochMillis
        if (lastSpeechAt > 0L && input.nowEpochMillis < lastSpeechAt) {
            clearPending()
            return null
        }

        val key = "${decision.phase.name}:${decision.action.name}"
        if (key == lastSpokenKey) {
            clearPending()
            return null
        }
        if (pendingKey != null &&
            (input.nowEpochMillis < pendingSinceEpochMillis ||
                input.nowEpochMillis < pendingLastObservedAtEpochMillis)
        ) {
            clearPending()
            return null
        }

        // Location staleness is a safety-relevant warning and bypasses normal stability
        // and cooldown delays, but it is still deduplicated by phase/action.
        if (staleWarning) {
            lastSpokenKey = key
            lastSpokenAtEpochMillis = input.nowEpochMillis
            clearPending()
            return decision.spokenMessageArabic
        }

        if (pendingKey != key) {
            pendingKey = key
            pendingSinceEpochMillis = input.nowEpochMillis
            pendingLastObservedAtEpochMillis = input.nowEpochMillis
            pendingObservationCount = 1
            return null
        }

        val elapsedSinceObservation = input.nowEpochMillis - pendingLastObservedAtEpochMillis
        if (elapsedSinceObservation < minimumObservationSpacingMillis) return null

        pendingLastObservedAtEpochMillis = input.nowEpochMillis
        if (pendingObservationCount < Int.MAX_VALUE) pendingObservationCount += 1
        val stableDuration = input.nowEpochMillis - pendingSinceEpochMillis
        if (pendingObservationCount < minimumStableObservations ||
            stableDuration < minimumStableDurationMillis
        ) return null

        if (lastSpeechAt > 0L &&
            input.nowEpochMillis - lastSpeechAt < minimumSpeechIntervalMillis
        ) return null

        lastSpokenKey = key
        lastSpokenAtEpochMillis = input.nowEpochMillis
        clearPending()
        return decision.spokenMessageArabic
    }

    @Synchronized
    fun reset() {
        clearPending()
        lastSpokenKey = null
        lastSpokenAtEpochMillis = 0L
    }

    private fun clearPending() {
        pendingKey = null
        pendingSinceEpochMillis = 0L
        pendingLastObservedAtEpochMillis = 0L
        pendingObservationCount = 0
    }

    private fun DrivingPhase.toInMotionPhaseOrNull(): InMotionPhase? = when (this) {
        DrivingPhase.UNKNOWN -> null
        DrivingPhase.SEARCHING_EMPTY -> InMotionPhase.SEARCHING_EMPTY
        DrivingPhase.APPROACHING_PICKUP_UNPAID -> InMotionPhase.APPROACHING_PICKUP_UNPAID
        DrivingPhase.PASSENGER_ONBOARD -> InMotionPhase.PASSENGER_ONBOARD
        DrivingPhase.EMPTY_RETURNING, DrivingPhase.REPOSITIONING -> InMotionPhase.SEARCHING_EMPTY
    }
}
