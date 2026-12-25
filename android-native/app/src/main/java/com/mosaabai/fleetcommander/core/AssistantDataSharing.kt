package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.operations.RideHistoryRecord

enum class AssistantRoute { LOCAL, LIVE_MODEL }

/**
 * What actually leaves the device for a live-model question. [userText] is the current prompt,
 * optionally preceded by [attachedFacts] (the opt-in ride-history aggregates, blank otherwise).
 */
data class ExternalPayload(val userText: String, val attachedFacts: String)

/**
 * @property attachRideHistory true only when the captain switched sharing on, a live model is
 * configured, and the question is about his own earnings or performance.
 * @property appendSharingHint the question was answered on the device only because sharing is
 * off; the reply should tell him how to get a deeper model answer.
 */
data class AssistantRouting(
    val route: AssistantRoute,
    val attachRideHistory: Boolean,
    val appendSharingHint: Boolean,
)

/**
 * Decides, for each question, whether it goes to the live model and whether the captain's ride
 * history aggregates may go with it. The captain's explicit switch is the only thing that can
 * allow ride-history figures to leave the device; with it off they never do.
 */
object AssistantDataSharing {
    const val SHARING_HINT =
        "لو عايز تحليل أعمق من النموذج الحي، فعّل \"إرسال إجماليات رحلاتي للنموذج الحي\" من إعدادات المساعد."

    fun decide(
        prompt: String,
        liveModelConfigured: Boolean,
        rideHistorySharingEnabled: Boolean,
    ): AssistantRouting {
        if (!liveModelConfigured) return AssistantRouting(AssistantRoute.LOCAL, false, false)
        if (!AssistantIntent.needsRideHistory(prompt)) {
            return AssistantRouting(AssistantRoute.LIVE_MODEL, false, false)
        }
        if (rideHistorySharingEnabled) return AssistantRouting(AssistantRoute.LIVE_MODEL, true, false)
        return if (AssistantPolicy.isEarningsQuestion(prompt)) {
            AssistantRouting(AssistantRoute.LOCAL, false, true)
        } else {
            AssistantRouting(AssistantRoute.LIVE_MODEL, false, false)
        }
    }

    /**
     * The single place that builds the live-model payload (PR #172 boundary): the current prompt
     * only, plus the opt-in ride-history aggregates when [routing] says so. Never shift, offer,
     * vehicle, or chat-history data.
     */
    fun externalPayload(
        prompt: String,
        routing: AssistantRouting,
        rideHistory: List<RideHistoryRecord>,
        nowEpochMillis: Long,
    ): ExternalPayload {
        val facts = if (routing.route == AssistantRoute.LIVE_MODEL && routing.attachRideHistory) {
            FleetOperationalContext.build(
                nowEpochMillis = nowEpochMillis,
                activeShift = null,
                latestOffer = null,
                vehicleProfile = null,
                rideHistory = rideHistory,
                includeRideHistory = true,
            )
        } else {
            ""
        }
        return ExternalPayload(FleetOperationalContext.attach(prompt, facts), facts)
    }
}
