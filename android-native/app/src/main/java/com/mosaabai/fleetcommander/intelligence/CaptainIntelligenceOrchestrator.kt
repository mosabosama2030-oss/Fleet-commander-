package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.driving.DrivingPhase
import com.mosaabai.fleetcommander.driving.UnifiedDrivingAction
import com.mosaabai.fleetcommander.driving.UnifiedDrivingDecision
import com.mosaabai.fleetcommander.driving.UnifiedDrivingDecisionStatus
import com.mosaabai.fleetcommander.shift.ShiftForecastStatus
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import com.mosaabai.fleetcommander.shift.ZoneOfferFlowBriefing
import com.mosaabai.fleetcommander.shift.ZoneOfferFlowBriefingStatus
import com.mosaabai.fleetcommander.shift.ZoneRepositionReport
import com.mosaabai.fleetcommander.shift.ZoneRepositionStatus

enum class CaptainIntelligenceStatus {
    WAITING_FOR_SIGNALS,
    PRIORITY_PROTECTED,
    COHERENT,
    GUARDED,
    BLOCKED,
}

/**
 * The single, explainable synthesis produced from existing deterministic engines.
 *
 * This is a reconciliation layer, not a new profitability or demand model. It preserves
 * the existing offer, shift, zone and motion calculations and only blocks a reposition
 * command when their required outputs do not agree.
 */
data class CaptainIntelligenceReport(
    val status: CaptainIntelligenceStatus,
    val headlineArabic: String,
    val summaryArabic: String,
    val finalDecision: UnifiedDrivingDecision?,
    val supportingSignals: List<String>,
    val cautions: List<String>,
    val guardApplied: Boolean,
)

data class CaptainIntelligenceInput(
    val nowEpochMillis: Long,
    val phase: DrivingPhase,
    val decision: UnifiedDrivingDecision?,
    val evidence: DecisionEvidenceFusionReport?,
    val shiftForecast: com.mosaabai.fleetcommander.shift.ShiftGoalForecast?,
    val zoneOfferFlow: ZoneOfferFlowBriefing?,
    val zoneReposition: ZoneRepositionReport?,
    val stableMovementZoneId: String?,
    val confirmedRouteZoneIds: Set<String>,
    /** Explicit fallback for the single route manually confirmed in the UI. */
    val manualConfirmedRouteZoneId: String? = null,
    val latestOfferId: String? = null,
)

object CaptainIntelligenceOrchestrator {
    fun reconcile(input: CaptainIntelligenceInput): CaptainIntelligenceReport {
        val base = input.decision ?: return CaptainIntelligenceReport(
            status = CaptainIntelligenceStatus.WAITING_FOR_SIGNALS,
            headlineArabic = "القائد يجمع إشارات التشغيل",
            summaryArabic = "لم يصدر محرك القرار الموحد نتيجة بعد؛ لا توجد توصية حركة أو عرض نهائية.",
            finalDecision = null,
            supportingSignals = collectSignals(input),
            cautions = listOf("انتظر اكتمال لقطة القرار الحالية."),
            guardApplied = false,
        )

        if (input.phase == DrivingPhase.PASSENGER_ONBOARD) {
            val protected = base.copy(
                action = UnifiedDrivingAction.CONTINUE_PASSENGER_TRIP,
                status = UnifiedDrivingDecisionStatus.READY,
                headlineArabic = "أولوية الراكب الحالي محفوظة",
                spokenMessageArabic = "معك راكب الآن. أكمل الرحلة بأمان؛ لن أسمح لتوقع الوردية أو المنطقة أو العروض بتغيير مسار الرحلة الحالية.",
                reasonArabic = "حالة وجود راكب تتقدم على كل الإشارات التحليلية والاقتصادية.",
                destinationZoneId = null,
            )
            return report(
                input, protected, CaptainIntelligenceStatus.PRIORITY_PROTECTED,
                "أولوية الراكب الحالي محفوظة",
                listOf("تم عزل توصيات العرض وإعادة التموضع أثناء الرحلة الفعلية."),
                emptyList(),
                false,
            )
        }

        if (input.phase == DrivingPhase.APPROACHING_PICKUP_UNPAID) {
            val protected = base.copy(
                action = UnifiedDrivingAction.CONTINUE_TO_PICKUP,
                status = UnifiedDrivingDecisionStatus.READY,
                headlineArabic = "أولوية الوصول إلى الراكب محفوظة",
                spokenMessageArabic = "أكمل التوجه الآمن إلى الراكب. لا يغيّر توقع الوردية أو تدفق العروض أو ترتيب المناطق رحلة مقبولة بالفعل.",
                reasonArabic = "مرحلة الوصول غير المدفوع تتقدم على العروض الجديدة وعلى أي اقتراح لإعادة التموضع.",
                destinationZoneId = null,
            )
            return report(
                input, protected, CaptainIntelligenceStatus.PRIORITY_PROTECTED,
                "أولوية الوصول إلى الراكب محفوظة",
                listOf("لم يُسمح لإشارة أخرى بإلغاء مسار الالتقاط الحالي."),
                emptyList(),
                false,
            )
        }

        if (input.phase == DrivingPhase.UNKNOWN &&
            base.action !in setOf(UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingAction.HOLD_POSITION)
        ) {
            val guarded = base.copy(
                action = UnifiedDrivingAction.NEEDS_DATA,
                status = UnifiedDrivingDecisionStatus.NEEDS_DATA,
                headlineArabic = "حالة القيادة غير محددة",
                spokenMessageArabic = "حدد هل تبحث عن رحلة أم تتجه إلى الراكب أم يوجد راكب معك قبل أي توصية.",
                reasonArabic = "لا يمكن ربط محركات العرض والحركة وهدف الوردية بمرحلة تشغيل غير معروفة.",
                destinationZoneId = null,
            )
            return report(
                input, guarded, CaptainIntelligenceStatus.BLOCKED,
                "تم إيقاف الاستنتاج لحين تحديد حالة القيادة",
                emptyList(),
                listOf("مرحلة القيادة UNKNOWN."),
                true,
            )
        }

        when (base.action) {
            UnifiedDrivingAction.MOVE_TO_ZONE -> {
                val blockers = movementBlockers(input, base)
                if (blockers.isNotEmpty()) {
                    val guarded = base.copy(
                        action = UnifiedDrivingAction.HOLD_POSITION,
                        status = if (base.status == UnifiedDrivingDecisionStatus.PENDING_STABILITY) {
                            UnifiedDrivingDecisionStatus.PENDING_STABILITY
                        } else {
                            UnifiedDrivingDecisionStatus.NEEDS_DATA
                        },
                        headlineArabic = "تم تعليق إعادة التموضع حتى تتوافق الأدلة",
                        spokenMessageArabic = "لا تنتقل الآن. ابقَ في مكان آمن حتى تتطابق المنطقة المثبتة والمسار وميزانية الوردية وأدلة الحركة.",
                        reasonArabic = blockers.joinToString(" · "),
                        destinationZoneId = null,
                    )
                    return report(
                        input, guarded, CaptainIntelligenceStatus.BLOCKED,
                        "حاجز توافق منع حركة غير مكتملة الإثبات",
                        emptyList(), blockers, true,
                    )
                }

                return report(
                    input, base, CaptainIntelligenceStatus.COHERENT,
                    "توصية إعادة التموضع اجتازت فحص الترابط",
                    listOf(
                        "وجهة الحركة تطابق المنطقة التي ثبتها محرك الاستقرار.",
                        "يوجد مسار حديث مؤكد لنفس الوجهة.",
                        "توقع الوردية وأدلة GPS والسيارة والمنطقة تسمح بمراجعة الحركة.",
                    ),
                    emptyList(),
                    false,
                )
            }

            UnifiedDrivingAction.ACCEPT_OFFER,
            UnifiedDrivingAction.SKIP_OFFER,
            UnifiedDrivingAction.WAIT_FOR_OFFER -> {
                // WAIT_FOR_OFFER may also be a general in-motion wait instruction.
                // Only a wait decision carrying an offer ID is tied to a live offer card.
                val isOfferBoundWait = base.action == UnifiedDrivingAction.WAIT_FOR_OFFER &&
                    !base.sourceOfferId.isNullOrBlank()
                if (base.action != UnifiedDrivingAction.WAIT_FOR_OFFER || isOfferBoundWait) {
                    val blockers = offerBlockers(input, base)
                    if (blockers.isNotEmpty()) {
                        val guarded = base.copy(
                            action = UnifiedDrivingAction.OFFER_NEEDS_EVALUATION,
                            status = UnifiedDrivingDecisionStatus.NEEDS_DATA,
                            headlineArabic = "نتيجة العرض لا تطابق الإشارة الحية",
                            spokenMessageArabic = "لا تستخدم توصية العرض السابقة. أعد ربط التقييم بمعرّف العرض الحالي وراجع القرار في التطبيق الأصلي.",
                            reasonArabic = blockers.joinToString(" · "),
                            destinationZoneId = null,
                            estimatedNetEgp = null,
                            estimatedNetPerHourEgp = null,
                            estimatedNetPerKmEgp = null,
                            offerRecommendation = null,
                        )
                        return report(
                            input, guarded, CaptainIntelligenceStatus.BLOCKED,
                            "تم إبطال نتيجة العرض غير المطابقة",
                            emptyList(), blockers, true,
                        )
                    }

                    val areaContext = offerFlowContext(input.zoneOfferFlow)
                    return report(
                        input, base,
                        if (areaContext.isEmpty()) CaptainIntelligenceStatus.COHERENT else CaptainIntelligenceStatus.GUARDED,
                        "اقتصاد العرض الحالي هو المرجع؛ تاريخ المنطقة سياق مساعد",
                        listOf("هوية العرض الحي تطابق بطاقة الاقتصاد.", "القرار الفردي لا يُستبدل بمتوسط عروض المنطقة."),
                        areaContext,
                        false,
                    )
                }
                // Unbound WAIT_FOR_OFFER comes from the in-motion wait policy, not an offer card.
                val context = offerFlowContext(input.zoneOfferFlow)
                return report(
                    input, base,
                    if (context.isEmpty()) CaptainIntelligenceStatus.COHERENT else CaptainIntelligenceStatus.GUARDED,
                    "توصية الانتظار مرتبطة بأداء التشغيل المرصود",
                    listOf("توصية الانتظار لا تنشئ عرضًا ولا تعتمد على بطاقة قديمة."),
                    context,
                    false,
                )
            }

            else -> {
                val signals = collectSignals(input)
                val cautions = buildList {
                    input.shiftForecast?.let { forecast ->
                        if (forecast.status == ShiftForecastStatus.AT_RISK) {
                            add("هدف الوردية معرض للخطر وفق أداء المنطقة الحالي؛ راجع قيد ${forecast.limitingConstraint.arabicLabel()}.")
                        }
                    }
                    addAll(offerFlowContext(input.zoneOfferFlow))
                    input.zoneReposition?.let { ranking ->
                        if (ranking.recommendedZoneId == null && ranking.blockingReason != null) {
                            add("لا يوجد انتقال مثبت: ${ranking.blockingReason}")
                        }
                    }
                    input.evidence?.let { evidence ->
                        if (evidence.readiness != DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW) {
                            add("تغطية الأدلة الحالية لا تكفي لمراجعة كل التوصيات.")
                        }
                    }
                }.distinct()
                val status = if (cautions.isEmpty()) CaptainIntelligenceStatus.COHERENT
                    else CaptainIntelligenceStatus.GUARDED
                return report(
                    input, base, status,
                    "تم تركيب حالة الوردية والمنطقة والعروض حول القرار الحاكم",
                    signals, cautions, false,
                )
            }
        }
    }

    private fun movementBlockers(
        input: CaptainIntelligenceInput,
        decision: UnifiedDrivingDecision,
    ): List<String> = buildList {
        val destination = decision.destinationZoneId?.trim()?.takeIf { it.isNotEmpty() }
        if (input.nowEpochMillis <= 0L) add("توقيت التقييم غير صالح.")
        if (decision.status != UnifiedDrivingDecisionStatus.READY) {
            add("قرار الحركة لم يصل إلى حالة READY بعد.")
        }
        if (input.phase != DrivingPhase.SEARCHING_EMPTY) {
            add("إعادة التموضع مسموحة فقط أثناء البحث عن رحلة دون راكب.")
        }
        if (!decision.requiresDriverConfirmation || decision.automaticRideActionPerformed) {
            add("تأكيد السائق إلزامي، ولا يجوز أن يكون أي إجراء آلي قد نُفذ.")
        }
        if (destination == null) {
            add("لا توجد وجهة حركة محددة.")
        } else {
            if (input.stableMovementZoneId != destination) {
                add("وجهة القرار لا تطابق المنطقة التي ثبتها محرك الاستقرار.")
            }
            val manuallyConfirmed = input.manualConfirmedRouteZoneId == destination
            if (destination !in input.confirmedRouteZoneIds && !manuallyConfirmed) {
                add("لا يوجد مسار حديث مؤكد لنفس الوجهة.")
            }
            val ranking = input.zoneReposition
            if (ranking == null) {
                if (!manuallyConfirmed) add("لا يوجد ترتيب وجهات موثوق أو مسار يدوي مؤكد لهذه الوجهة.")
            } else {
                if (ranking.recommendedZoneId != destination) {
                    add("محرك ترتيب الوجهات لم يوصِ بالوجهة نفسها.")
                }
                val assessment = ranking.assessments.singleOrNull { it.zoneId == destination }
                if (assessment?.status != ZoneRepositionStatus.RECOMMEND_MOVE) {
                    add("تقييم صافي ميزة الانتقال لا يؤكد التحرك إلى هذه الوجهة.")
                }
            }
        }

        val evidence = input.evidence
        if (evidence == null || evidence.readiness != DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW) {
            add("دمج الأدلة الإلزامية لا يسمح بمراجعة حركة جديدة.")
        }
        when (input.shiftForecast?.status) {
            ShiftForecastStatus.ON_TRACK, ShiftForecastStatus.AT_RISK -> Unit
            ShiftForecastStatus.GOAL_REACHED -> add("تم تحقيق هدف الوردية؛ لا توجد حاجة لتوصية انتقال.")
            ShiftForecastStatus.NO_CAPACITY -> add("لا توجد سعة زمنية ومسافية متبقية.")
            ShiftForecastStatus.NEEDS_EVIDENCE -> add("توقع هدف الوردية يفتقد عينة منطقة كافية.")
            ShiftForecastStatus.INVALID_INPUT -> add("مدخلات توقع هدف الوردية غير صالحة.")
            null -> add("توقع هدف الوردية غير متاح.")
        }
    }.distinct()

    private fun offerBlockers(
        input: CaptainIntelligenceInput,
        decision: UnifiedDrivingDecision,
    ): List<String> = buildList {
        val expectedRecommendation = when (decision.action) {
            UnifiedDrivingAction.ACCEPT_OFFER -> ShiftRecommendation.ACCEPT
            UnifiedDrivingAction.WAIT_FOR_OFFER -> ShiftRecommendation.WAIT
            UnifiedDrivingAction.SKIP_OFFER -> ShiftRecommendation.SKIP
            else -> null
        }
        if (decision.status != UnifiedDrivingDecisionStatus.READY) {
            add("بطاقة العرض ليست في حالة READY.")
        }
        if (decision.sourceOfferId.isNullOrBlank() ||
            decision.sourceOfferId != input.latestOfferId
        ) {
            add("معرّف بطاقة الاقتصاد لا يطابق العرض الحي الحالي.")
        }
        if (expectedRecommendation != decision.offerRecommendation) {
            add("توصية محرك الاقتصاد لا تطابق أمر القرار الموحد.")
        }
        if (!decision.requiresDriverConfirmation || decision.automaticRideActionPerformed) {
            add("بوابة تأكيد السائق غير سليمة؛ لا يجوز تنفيذ إجراء آلي.")
        }
    }

    private fun offerFlowContext(briefing: ZoneOfferFlowBriefing?): List<String> {
        briefing ?: return emptyList()
        return when (briefing.status) {
            ZoneOfferFlowBriefingStatus.LOW_QUALITY ->
                listOf("جودة العروض التي قيّمها التطبيق في المنطقة منخفضة؛ هذه عينة محلية وليست قياسًا للسوق كله.")
            ZoneOfferFlowBriefingStatus.PROMISING ->
                listOf("العروض المسجلة سابقًا في المنطقة مشجعة، لكنها لا تضمن جودة العرض التالي.")
            ZoneOfferFlowBriefingStatus.MIXED ->
                listOf("نتائج العروض المرصودة في المنطقة مختلطة؛ لا تكفي وحدها لتبرير انتقال.")
            ZoneOfferFlowBriefingStatus.INSUFFICIENT_EVIDENCE ->
                listOf("عدد تقييمات المنطقة أقل من الحد الأدنى؛ لم نصنف جودة العروض.")
            ZoneOfferFlowBriefingStatus.NO_CURRENT_ZONE,
            ZoneOfferFlowBriefingStatus.NO_RECENT_OBSERVATIONS ->
                listOf("لا توجد عينة عروض حديثة كافية للمنطقة؛ غياب الرصد لا يعني غياب الطلب.")
            ZoneOfferFlowBriefingStatus.INVALID_EVIDENCE ->
                listOf("ملخص تدفق العروض غير صالح وتم استبعاده من الاستنتاج.")
        }
    }

    private fun collectSignals(input: CaptainIntelligenceInput): List<String> = buildList {
        input.evidence?.let {
            add("تغطية الأدلة: ${it.readiness}؛ مؤشر التغطية ${(it.evidenceScore * 100.0).toInt()}٪، وليس احتمال ربح.")
        }
        input.shiftForecast?.let {
            add("توقع الوردية: ${it.status}؛ القيد ${it.limitingConstraint.arabicLabel()}؛ ${it.reasonArabic}")
        }
        input.zoneOfferFlow?.let {
            add("تدفق العروض المحلي: ${it.status}؛ ${it.headlineArabic}")
        }
        input.zoneReposition?.let {
            add(
                if (it.recommendedZoneId != null) {
                    "ترتيب المناطق يرشح ${it.recommendedZoneId} بميزة صافية محسوبة."
                } else {
                    "ترتيب المناطق لم ينتج وجهة انتقال مؤهلة."
                }
            )
        }
    }

    private fun report(
        input: CaptainIntelligenceInput,
        decision: UnifiedDrivingDecision,
        status: CaptainIntelligenceStatus,
        headline: String,
        supportingSignals: List<String>,
        cautions: List<String>,
        guardApplied: Boolean,
    ) = CaptainIntelligenceReport(
        status = status,
        headlineArabic = headline,
        summaryArabic = "القرار الحاكم: ${decision.headlineArabic}. ${decision.reasonArabic}",
        finalDecision = decision,
        supportingSignals = (supportingSignals + collectSignals(input)).distinct(),
        cautions = cautions.distinct(),
        guardApplied = guardApplied,
    )

    private fun com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.arabicLabel(): String = when (this) {
        com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.TIME -> "الوقت"
        com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.DISTANCE -> "المسافة"
        com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.BOTH -> "الوقت والمسافة"
        com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.NONE -> "غير محدد"
    }
}
