package com.mosaabai.fleetcommander.core

enum class AssistantRoute { LOCAL, LIVE_MODEL }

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
}
