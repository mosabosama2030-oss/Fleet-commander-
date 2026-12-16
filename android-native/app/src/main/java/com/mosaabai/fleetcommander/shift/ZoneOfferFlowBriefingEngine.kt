package com.mosaabai.fleetcommander.shift

import kotlin.math.abs
import kotlin.math.roundToInt

enum class ZoneOfferFlowBriefingStatus {
    NO_CURRENT_ZONE,
    NO_RECENT_OBSERVATIONS,
    INSUFFICIENT_EVIDENCE,
    LOW_QUALITY,
    MIXED,
    PROMISING,
    INVALID_EVIDENCE,
}

data class ZoneOfferFlowBriefing(
    val status: ZoneOfferFlowBriefingStatus,
    val headlineArabic: String,
    val detailArabic: String,
    val observedDecisionCount: Int? = null,
    val acceptCount: Int? = null,
    val waitCount: Int? = null,
    val skipCount: Int? = null,
    val belowConfiguredFloorsPercent: Int? = null,
    val medianEstimatedNetEgp: Double? = null,
    val medianInterDecisionGapMinutes: Double? = null,
)

/**
 * Turns the driver's own recent offer-decision records into a readable current-area briefing.
 *
 * This is descriptive context only. It is not a total-market demand estimate and never
 * overrides the deterministic in-motion economics or route-cost decision.
 */
object ZoneOfferFlowBriefingEngine {
    fun build(
        currentZoneId: String?,
        metrics: ZoneOfferFlowMetrics?,
    ): ZoneOfferFlowBriefing {
        if (currentZoneId.isNullOrBlank()) {
            return ZoneOfferFlowBriefing(
                status = ZoneOfferFlowBriefingStatus.NO_CURRENT_ZONE,
                headlineArabic = "المنطقة الحالية غير محددة",
                detailArabic = "لا توجد خلية H3 حالية لربط تقييمات العروض بها. لن أنسب عروضًا إلى موقع غير معروف.",
            )
        }

        if (metrics == null) {
            return ZoneOfferFlowBriefing(
                status = ZoneOfferFlowBriefingStatus.NO_RECENT_OBSERVATIONS,
                headlineArabic = "لا توجد قرارات مرصودة حديثة",
                detailArabic = "لم يسجل التطبيق تقييمات مكتملة في هذه الخلية خلال آخر 30 دقيقة. هذا لا يعني عدم وجود عروض أو طلب في السوق.",
            )
        }

        if (!isValid(currentZoneId, metrics)) {
            return ZoneOfferFlowBriefing(
                status = ZoneOfferFlowBriefingStatus.INVALID_EVIDENCE,
                headlineArabic = "تعذر الوثوق بملخص العروض",
                detailArabic = "تعارضت أعداد القرارات أو نافذة الرصد أو القيم المحسوبة؛ تم إخفاء هذا الملخص بدل إصدار استنتاج غير موثوق.",
            )
        }

        val belowFloorsCount = metrics.waitCount + metrics.skipCount
        val belowFloorsPercent = ((belowFloorsCount.toDouble() / metrics.observedDecisionCount) * 100.0)
            .roundToInt()
        val (status, headline, detail) = when (metrics.evidenceStatus) {
            OfferFlowEvidenceStatus.INSUFFICIENT -> Triple(
                ZoneOfferFlowBriefingStatus.INSUFFICIENT_EVIDENCE,
                "العينة الحالية غير كافية للحكم",
                "تم تسجيل ${metrics.observedDecisionCount} تقييمات مكتملة فقط. نعرضها للمراجعة ولا نصنف جودة المنطقة قبل اكتمال الحد الأدنى للعينة.",
            )
            OfferFlowEvidenceStatus.LOW_QUALITY -> Triple(
                ZoneOfferFlowBriefingStatus.LOW_QUALITY,
                "جودة العروض المرصودة ضعيفة",
                "$belowFloorsCount من أصل ${metrics.observedDecisionCount} تقييمًا ($belowFloorsPercent٪) انتهى إلى انتظار أو ترك العرض وفق حدود ربحيتك الحالية. هذه عينة من عروض قيّمها التطبيق، وليست إجمالي عروض السوق.",
            )
            OfferFlowEvidenceStatus.MIXED -> Triple(
                ZoneOfferFlowBriefingStatus.MIXED,
                "نتائج العروض المرصودة مختلطة",
                "تم تسجيل ${metrics.observedDecisionCount} تقييمًا: ${metrics.acceptCount} قبول، ${metrics.waitCount} انتظار، و${metrics.skipCount} ترك. لا تكفي هذه الإشارة وحدها لتبرير الانتقال.",
            )
            OfferFlowEvidenceStatus.PROMISING -> Triple(
                ZoneOfferFlowBriefingStatus.PROMISING,
                "إشارات العروض المرصودة مشجعة",
                "تم تسجيل ${metrics.acceptCount} قبول من أصل ${metrics.observedDecisionCount} تقييمًا مكتملًا. هذا يصف ما رصده التطبيق فقط ولا يضمن استمرار جودة العروض.",
            )
        }

        return ZoneOfferFlowBriefing(
            status = status,
            headlineArabic = headline,
            detailArabic = detail,
            observedDecisionCount = metrics.observedDecisionCount,
            acceptCount = metrics.acceptCount,
            waitCount = metrics.waitCount,
            skipCount = metrics.skipCount,
            belowConfiguredFloorsPercent = belowFloorsPercent,
            medianEstimatedNetEgp = metrics.medianEstimatedNetEgp,
            medianInterDecisionGapMinutes = metrics.medianInterDecisionGapMinutes,
        )
    }

    private fun isValid(zoneId: String, metrics: ZoneOfferFlowMetrics): Boolean {
        if (metrics.zoneId != zoneId) return false
        if (metrics.observedDecisionCount <= 0) return false
        if (metrics.acceptCount < 0 || metrics.waitCount < 0 || metrics.skipCount < 0) return false
        val total = metrics.acceptCount.toLong() + metrics.waitCount.toLong() + metrics.skipCount.toLong()
        if (total != metrics.observedDecisionCount.toLong()) return false
        if (!metrics.belowConfiguredFloorsShare.isFinite() || metrics.belowConfiguredFloorsShare !in 0.0..1.0) return false

        val belowFloorsCount = metrics.waitCount.toLong() + metrics.skipCount.toLong()
        val calculatedShare = belowFloorsCount.toDouble() / metrics.observedDecisionCount.toDouble()
        if (abs(calculatedShare - metrics.belowConfiguredFloorsShare) > SHARE_TOLERANCE) return false

        val expectedStatus = when {
            metrics.observedDecisionCount < OfferFlowIntelligenceEngine.MINIMUM_SAMPLES_FOR_QUALITY_SIGNAL ->
                OfferFlowEvidenceStatus.INSUFFICIENT
            calculatedShare >= OfferFlowIntelligenceEngine.DEFAULT_LOW_QUALITY_SHARE ->
                OfferFlowEvidenceStatus.LOW_QUALITY
            metrics.acceptCount.toDouble() / metrics.observedDecisionCount.toDouble() >= 0.5 ->
                OfferFlowEvidenceStatus.PROMISING
            else -> OfferFlowEvidenceStatus.MIXED
        }
        if (metrics.evidenceStatus != expectedStatus) return false

        if (metrics.windowStartEpochMillis < 0L ||
            metrics.windowEndEpochMillis < metrics.windowStartEpochMillis ||
            metrics.mostRecentObservedAtEpochMillis !in metrics.windowStartEpochMillis..metrics.windowEndEpochMillis
        ) return false

        if (metrics.medianEstimatedNetEgp?.isFinite() == false) return false
        if (metrics.medianInterDecisionGapMinutes?.let { !it.isFinite() || it < 0.0 } == true) return false
        return true
    }

    private const val SHARE_TOLERANCE = 0.000001
}
