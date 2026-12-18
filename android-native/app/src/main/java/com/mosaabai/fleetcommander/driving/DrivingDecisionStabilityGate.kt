package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.DriverInteractionMode

/** Final hysteresis for a MOVE command; it never delays a safe STOP_AND_WAIT decision. */
class DrivingDecisionStabilityGate(
    private val minimumObservations: Int = 2,
    private val minimumObservationSpacingMillis: Long = 4_000L,
    private val minimumStableDurationMillis: Long = 5_000L,
    private val maximumObservationGapMillis: Long = 20_000L,
) {
    private var pendingZoneId: String? = null
    private var pendingSinceEpochMillis = 0L
    private var lastObservedAtEpochMillis = 0L
    private var observations = 0
    private var confirmedZoneId: String? = null
    private var confirmedAtEpochMillis = 0L

    init {
        require(minimumObservations >= 2)
        require(minimumObservationSpacingMillis > 0L)
        require(minimumStableDurationMillis >= minimumObservationSpacingMillis)
        require(maximumObservationGapMillis >= minimumStableDurationMillis)
    }

    @Synchronized
    fun apply(decision: UnifiedDrivingDecision, nowEpochMillis: Long): UnifiedDrivingDecision {
        if (decision.action != UnifiedDrivingAction.MOVE_TO_ZONE) {
            reset()
            return decision
        }
        val zone = decision.destinationZoneId?.trim()?.takeIf { it.isNotEmpty() }
        if (zone == null || nowEpochMillis <= 0L) {
            reset()
            return decision.copy(
                action = UnifiedDrivingAction.HOLD_POSITION,
                status = UnifiedDrivingDecisionStatus.NEEDS_DATA,
                interactionMode = DriverInteractionMode.VOICE_ONLY,
                headlineArabic = "وجهة التحرك غير مثبتة",
                spokenMessageArabic = "لا تتحرك إلى منطقة بديلة؛ لم يتم تثبيت الوجهة أو توقيت التوصية.",
                reasonArabic = "تعذر التحقق من الوجهة أو توقيت التقييم.",
                destinationZoneId = null,
            )
        }
        if (confirmedZoneId == zone) {
            if (nowEpochMillis < confirmedAtEpochMillis) {
                reset()
                return pending(decision, zone)
            }
            return decision
        }
        if (pendingZoneId != null &&
            (nowEpochMillis < pendingSinceEpochMillis || nowEpochMillis < lastObservedAtEpochMillis)
        ) {
            reset()
            return pending(decision, zone)
        }
        if (pendingZoneId != zone) {
            confirmedZoneId = null
            pendingZoneId = zone
            pendingSinceEpochMillis = nowEpochMillis
            lastObservedAtEpochMillis = nowEpochMillis
            observations = 1
            return pending(decision, zone)
        }

        val elapsed = nowEpochMillis - lastObservedAtEpochMillis
        if (elapsed < minimumObservationSpacingMillis) return pending(decision, zone)
        if (elapsed > maximumObservationGapMillis) {
            pendingSinceEpochMillis = nowEpochMillis
            lastObservedAtEpochMillis = nowEpochMillis
            observations = 1
            return pending(decision, zone)
        }
        lastObservedAtEpochMillis = nowEpochMillis
        if (observations < Int.MAX_VALUE) observations += 1
        if (observations >= minimumObservations &&
            nowEpochMillis - pendingSinceEpochMillis >= minimumStableDurationMillis
        ) {
            confirmedZoneId = zone
            confirmedAtEpochMillis = nowEpochMillis
            clearPending()
            return decision
        }
        return pending(decision, zone)
    }

    @Synchronized
    fun reset() {
        confirmedZoneId = null
        confirmedAtEpochMillis = 0L
        clearPending()
    }

    private fun pending(decision: UnifiedDrivingDecision, zone: String) = decision.copy(
        action = UnifiedDrivingAction.HOLD_POSITION,
        status = UnifiedDrivingDecisionStatus.PENDING_STABILITY,
        interactionMode = DriverInteractionMode.VOICE_ONLY,
        headlineArabic = "لا تتحرك بعد — نتحقق من ثبات الوجهة",
        spokenMessageArabic = "توصية التحرك لم تثبت بعد. ابقَ في وضعك الآمن حتى يكتمل التحقق.",
        reasonArabic = "الوجهة المرشحة " + zone + " تحتاج ملاحظتين منفصلتين خلال نافذة الثبات.",
        destinationZoneId = zone,
    )

    private fun clearPending() {
        pendingZoneId = null
        pendingSinceEpochMillis = 0L
        lastObservedAtEpochMillis = 0L
        observations = 0
    }
}

/** Stable, deduplicated speech for unified driving recommendations. */
class DrivingDecisionAnnouncementGate(
    private val minimumStableObservations: Int = 2,
    private val minimumStableDurationMillis: Long = 5_000L,
    private val minimumObservationSpacingMillis: Long = 4_000L,
    private val minimumSpeechIntervalMillis: Long = 20_000L,
) {
    private var pendingKey: String? = null
    private var pendingSinceEpochMillis = 0L
    private var pendingLastObservedAtEpochMillis = 0L
    private var pendingObservationCount = 0
    private var lastSpokenKey: String? = null
    private var lastSpokenAtEpochMillis = 0L

    init {
        require(minimumStableObservations >= 2)
        require(minimumStableDurationMillis > 0L)
        require(minimumObservationSpacingMillis > 0L)
        require(minimumSpeechIntervalMillis >= 0L)
    }

    @Synchronized
    fun nextMessage(
        decision: UnifiedDrivingDecision?,
        voiceEnabled: Boolean,
        nowEpochMillis: Long,
    ): String? {
        if (!voiceEnabled || decision == null ||
            decision.interactionMode != DriverInteractionMode.VOICE_ONLY ||
            nowEpochMillis <= 0L ||
            decision.status == UnifiedDrivingDecisionStatus.PENDING_STABILITY
        ) {
            clearPending()
            return null
        }
        val key = listOf(
            decision.action.name, decision.sourceOfferId.orEmpty(),
            decision.destinationZoneId.orEmpty(), decision.headlineArabic,
        ).joinToString("|")
        if (key == lastSpokenKey) {
            clearPending()
            return null
        }
        if (pendingKey != null &&
            (nowEpochMillis < pendingSinceEpochMillis || nowEpochMillis < pendingLastObservedAtEpochMillis)
        ) {
            clearPending()
            return null
        }
        if (decision.status == UnifiedDrivingDecisionStatus.STALE) {
            lastSpokenKey = key
            lastSpokenAtEpochMillis = nowEpochMillis
            clearPending()
            return decision.spokenMessageArabic
        }
        if (pendingKey != key) {
            pendingKey = key
            pendingSinceEpochMillis = nowEpochMillis
            pendingLastObservedAtEpochMillis = nowEpochMillis
            pendingObservationCount = 1
            return null
        }
        val spacing = nowEpochMillis - pendingLastObservedAtEpochMillis
        if (spacing < minimumObservationSpacingMillis) return null
        pendingLastObservedAtEpochMillis = nowEpochMillis
        if (pendingObservationCount < Int.MAX_VALUE) pendingObservationCount += 1
        if (pendingObservationCount < minimumStableObservations ||
            nowEpochMillis - pendingSinceEpochMillis < minimumStableDurationMillis
        ) return null
        if (lastSpokenAtEpochMillis > 0L &&
            nowEpochMillis - lastSpokenAtEpochMillis < minimumSpeechIntervalMillis
        ) return null
        lastSpokenKey = key
        lastSpokenAtEpochMillis = nowEpochMillis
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
}
