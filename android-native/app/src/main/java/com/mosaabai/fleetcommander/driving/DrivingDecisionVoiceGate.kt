package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import com.mosaabai.fleetcommander.shift.ShiftRecommendation

/**
 * A single policy gate for speaking a live offer recommendation while the vehicle is moving.
 *
 * It is deliberately conservative: only a fresh GPS fix, a fresh offer, an explicitly
 * selected empty-search phase, and a complete decision card can produce speech. It never
 * performs an action in Uber/DiDi and never turns stale or incomplete inputs into advice.
 */
data class DrivingOfferVoiceInput(
    val phase: DrivingPhase,
    val speedKmh: Double?,
    val lastLocationFixEpochMillis: Long?,
    val offerId: String?,
    val offerReceivedAtEpochMillis: Long?,
    val nowEpochMillis: Long,
    val voiceEnabled: Boolean,
    val decision: ShiftDecisionCard?,
)

class DrivingDecisionVoiceGate(
    private val movingThresholdKmh: Double = 5.0,
    private val maximumTelemetryAgeMillis: Long = 30_000L,
    private val maximumOfferAgeMillis: Long = 120_000L,
    private val minimumSpeechIntervalMillis: Long = 20_000L,
) {
    private var lastSpokenKey: String? = null
    private var lastSpokenAtEpochMillis: Long = 0L

    init {
        require(movingThresholdKmh.isFinite() && movingThresholdKmh >= 0.0)
        require(maximumTelemetryAgeMillis > 0L)
        require(maximumOfferAgeMillis > 0L)
        require(minimumSpeechIntervalMillis >= 0L)
    }

    @Synchronized
    fun nextMessage(input: DrivingOfferVoiceInput): String? {
        if (!input.voiceEnabled || input.phase !in setOf(
                DrivingPhase.SEARCHING_EMPTY,
                DrivingPhase.EMPTY_RETURNING,
                DrivingPhase.REPOSITIONING,
            )
        ) return null

        val speed = input.speedKmh ?: return null
        if (!speed.isFinite() || speed < movingThresholdKmh) return null

        val now = input.nowEpochMillis
        val fixAt = input.lastLocationFixEpochMillis ?: return null
        val telemetryAge = now - fixAt
        if (telemetryAge !in 0L..maximumTelemetryAgeMillis) return null

        val offerAt = input.offerReceivedAtEpochMillis ?: return null
        val offerAge = now - offerAt
        if (offerAge !in 0L..maximumOfferAgeMillis) return null

        val offerId = input.offerId?.takeIf { it.isNotBlank() } ?: return null
        val decision = input.decision ?: return null
        if (decision.offerId != offerId) return null
        if (!decision.requiresDriverConfirmation || decision.automaticRideActionPerformed) return null

        val recommendation = when (decision.recommendation) {
            ShiftRecommendation.ACCEPT -> "التوصية: اقبل مبدئيًا بعد مراجعة العرض."
            ShiftRecommendation.WAIT -> "التوصية: انتظر عرضًا أفضل."
            ShiftRecommendation.SKIP -> "التوصية: سيب العرض؛ عائده لا يحقق حدود الربحية."
            ShiftRecommendation.NEEDS_DATA,
            ShiftRecommendation.INVALID_INPUT -> return null
        }

        val key = "$offerId:${decision.recommendation.name}"
        if (key == lastSpokenKey) return null
        if (lastSpokenAtEpochMillis > 0L) {
            if (now < lastSpokenAtEpochMillis) return null
            if (now - lastSpokenAtEpochMillis < minimumSpeechIntervalMillis) return null
        }

        val metrics = buildList {
            decision.netEgp?.let { add("الصافي التقديري ${money(it)} جنيه") }
            decision.netPerHourEgp?.let { add("صافي الساعة ${money(it)} جنيه") }
            decision.netPerKmEgp?.let { add("صافي الكيلومتر ${money(it)} جنيه") }
        }.joinToString("، ")

        lastSpokenKey = key
        lastSpokenAtEpochMillis = now
        return buildString {
            append("وصل عرض جديد. ")
            append(recommendation)
            if (metrics.isNotBlank()) append(" $metrics.")
            append(" ${decision.explanationArabic} ")
            append("القرار لك؛ لن أقبل الرحلة أو أرفضها تلقائيًا.")
        }
    }

    @Synchronized
    fun reset() {
        lastSpokenKey = null
        lastSpokenAtEpochMillis = 0L
    }

    private fun money(value: Double): String =
        if (value.isFinite()) String.format(java.util.Locale.US, "%.0f", value) else "غير متاح"
}
