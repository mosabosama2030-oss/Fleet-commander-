package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import com.mosaabai.fleetcommander.shift.InMotionAction
import com.mosaabai.fleetcommander.shift.InMotionDecision
import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import com.mosaabai.fleetcommander.shift.ShiftRecommendation

enum class UnifiedDrivingAction {
    CONTINUE_PASSENGER_TRIP, CONTINUE_TO_PICKUP, ACCEPT_OFFER, WAIT_FOR_OFFER, SKIP_OFFER,
    OFFER_NEEDS_EVALUATION, MOVE_TO_ZONE, STOP_AND_WAIT, WAIT_IN_ZONE, END_SHIFT,
    HOLD_POSITION, NEEDS_DATA,
}

enum class UnifiedDrivingDecisionStatus { READY, NEEDS_DATA, STALE, PENDING_STABILITY }

data class UnifiedDrivingDecisionFrame(
    val phase: DrivingPhase,
    val speedKmh: Double?,
    val gpsFreshness: GpsSignalFreshnessStatus,
    val latestOffer: RideOfferEvent? = null,
    val offerDecision: ShiftDecisionCard? = null,
    val motionDecision: InMotionDecision? = null,
    val confirmedMovementZoneId: String? = null,
    val nowEpochMillis: Long,
)

data class UnifiedDrivingDecision(
    val action: UnifiedDrivingAction,
    val status: UnifiedDrivingDecisionStatus,
    val interactionMode: DriverInteractionMode,
    val headlineArabic: String,
    val spokenMessageArabic: String,
    val reasonArabic: String,
    val sourceOfferId: String? = null,
    val destinationZoneId: String? = null,
    val estimatedNetEgp: Double? = null,
    val estimatedNetPerHourEgp: Double? = null,
    val estimatedNetPerKmEgp: Double? = null,
    val baseMotionAction: InMotionAction? = null,
    val offerRecommendation: ShiftRecommendation? = null,
    val requiresDriverConfirmation: Boolean = true,
    val automaticRideActionPerformed: Boolean = false,
)

/**
 * Deterministic priority arbiter for the complete driving cycle.
 * Passenger > unpaid pickup > fresh offer > empty-search movement.
 * This component only advises. It never taps another app or performs a ride action.
 */
object UnifiedDrivingDecisionLoop {
    fun evaluate(frame: UnifiedDrivingDecisionFrame): UnifiedDrivingDecision {
        val interaction = interactionMode(frame)
        if (frame.nowEpochMillis <= 0L) return build(
            UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
            "توقيت الجهاز غير صالح",
            "لا أستطيع إصدار قرار حي الآن. راجع وقت الجهاز وإشارة الموقع.",
            "لا يتم استخدام توقيت غير موجب في دمج الإشارات.",
        )

        when (frame.phase) {
            DrivingPhase.PASSENGER_ONBOARD -> return build(
                UnifiedDrivingAction.CONTINUE_PASSENGER_TRIP, UnifiedDrivingDecisionStatus.READY, interaction,
                "أكمل الرحلة الحالية",
                "معك راكب الآن. أكمل الرحلة بأمان؛ لن أقترح قبولًا أو تحركًا بحثًا عن رحلة أخرى.",
                "حالة الراكب لها الأولوية الأعلى، وتُهمل عروض الإشعارات أثناء الرحلة الفعلية.",
            )
            DrivingPhase.APPROACHING_PICKUP_UNPAID -> return build(
                UnifiedDrivingAction.CONTINUE_TO_PICKUP, UnifiedDrivingDecisionStatus.READY, interaction,
                "توجّه إلى الراكب",
                frame.motionDecision?.spokenMessageArabic
                    ?: "أنت في طريقك إلى الراكب. أكمل التوجه بأمان؛ لا تبدأ البحث عن رحلة أخرى.",
                "مرحلة الوصول غير المدفوع تتقدم على أي عرض جديد أو توصية إعادة تموضع.",
                baseMotionAction = frame.motionDecision?.action,
            )
            DrivingPhase.UNKNOWN -> return build(
                UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
                "حدد حالة التشغيل أولًا",
                "حدد هل تبحث عن رحلة، أم تتجه إلى الراكب، أم يوجد راكب معك.",
                "لا يمكن دمج قرارات العرض والحركة دون مرحلة تشغيل صريحة.",
            )
            DrivingPhase.SEARCHING_EMPTY -> Unit
        }

        val freshness = RideOfferFreshnessPolicy.evaluate(frame.latestOffer, frame.nowEpochMillis)
        when (freshness.status) {
            RideOfferFreshnessStatus.INVALID -> return build(
                UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
                "إشارة العرض غير موثوقة", freshness.reasonArabic, freshness.reasonArabic,
                sourceOfferId = frame.latestOffer?.id,
            )
            RideOfferFreshnessStatus.FRESH -> {
                val event = requireNotNull(frame.latestOffer)
                val card = frame.offerDecision ?: return build(
                    UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
                    "عرض جديد — أكمل حسابه قبل القرار",
                    "وصل عرض جديد من " + event.provider.displayName + ". لا تقبله أو تتركه اعتمادًا على السعر والمسافة الظاهرين فقط؛ أكمل حساب الوصول والرحلة والعودة والتكاليف أولًا.",
                    "تم التقاط إشعار حديث، لكن لم يصل تقييم اقتصادي مرتبط بنفس معرّف العرض. لا تُفترض مسافة العودة أو عمولة المنصة أو زمن العودة.",
                    sourceOfferId = event.id,
                )

                if (card.offerId != event.id) return build(
                    UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
                    "تقييم العرض لا يطابق الإشعار الحالي",
                    "توقف عن استخدام نتيجة التقييم القديمة. أعد تقييم العرض الحالي قبل القبول أو الترك.",
                    "معرّف العرض في بطاقة الاقتصاد لا يطابق معرّف إشعار العرض الحي.",
                    sourceOfferId = event.id, offerRecommendation = card.recommendation,
                )

                val incomplete = card.automaticRideActionPerformed || !card.requiresDriverConfirmation ||
                    card.invalidFields.isNotEmpty() || card.missingFields.isNotEmpty() ||
                    card.recommendation == ShiftRecommendation.NEEDS_DATA ||
                    card.recommendation == ShiftRecommendation.INVALID_INPUT ||
                    card.netEgp?.isFinite() != true ||
                    card.netPerHourEgp?.isFinite() != true ||
                    card.netPerKmEgp?.isFinite() != true ||
                    card.totalDistanceKm?.let { it.isFinite() && it > 0.0 } != true
                if (incomplete) return build(
                    UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
                    "بيانات العرض غير مكتملة",
                    "لا تصدر قرار قبول أو ترك بعد. أكمل المدخلات الناقصة أو صحح القيم ثم أعد الحساب.",
                    buildString {
                        append(card.explanationArabic.ifBlank { "الحساب الاقتصادي لم يكتمل." })
                        if (card.missingFields.isNotEmpty()) append(" · الناقص: " + card.missingFields.joinToString())
                        if (card.invalidFields.isNotEmpty()) append(" · غير الصالح: " + card.invalidFields.joinToString())
                    },
                    sourceOfferId = event.id, offerRecommendation = card.recommendation,
                )

                val action = when (card.recommendation) {
                    ShiftRecommendation.ACCEPT -> UnifiedDrivingAction.ACCEPT_OFFER
                    ShiftRecommendation.WAIT -> UnifiedDrivingAction.WAIT_FOR_OFFER
                    ShiftRecommendation.SKIP -> UnifiedDrivingAction.SKIP_OFFER
                    ShiftRecommendation.NEEDS_DATA, ShiftRecommendation.INVALID_INPUT -> UnifiedDrivingAction.OFFER_NEEDS_EVALUATION
                }
                val command = when (action) {
                    UnifiedDrivingAction.ACCEPT_OFFER -> "اقبل العرض بعد مراجعة شاشة التطبيق الأصلي."
                    UnifiedDrivingAction.WAIT_FOR_OFFER -> "انتظر عرضًا أفضل؛ لا تغيّر حالة العرض الحالي تلقائيًا."
                    UnifiedDrivingAction.SKIP_OFFER -> "سيب العرض بعد مراجعة النتيجة في التطبيق الأصلي."
                    else -> "أكمل بيانات العرض أولًا."
                }
                val headline = when (action) {
                    UnifiedDrivingAction.ACCEPT_OFFER -> "التوصية: اقبل"
                    UnifiedDrivingAction.WAIT_FOR_OFFER -> "التوصية: انتظر"
                    UnifiedDrivingAction.SKIP_OFFER -> "التوصية: سيب العرض"
                    else -> "العرض يحتاج استكمالًا"
                }
                return build(
                    action, UnifiedDrivingDecisionStatus.READY, interaction, headline, command, card.explanationArabic,
                    sourceOfferId = event.id, estimatedNetEgp = card.netEgp,
                    estimatedNetPerHourEgp = card.netPerHourEgp, estimatedNetPerKmEgp = card.netPerKmEgp,
                    offerRecommendation = card.recommendation,
                )
            }
            RideOfferFreshnessStatus.STALE -> Unit
        }

        val motion = frame.motionDecision ?: return build(
            UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
            "لا توجد توصية حركة مكتملة",
            "أكمل بيانات الوردية والمنطقة والسيارة، ثم حدّث إشارة GPS.",
            "لا يوجد تقييم حركة صالح لدمجه مع عدم وجود عرض حي حديث.",
        )
        if (motion.action == InMotionAction.STOP_MOVING_AND_WAIT_SAFELY) return build(
            UnifiedDrivingAction.STOP_AND_WAIT, UnifiedDrivingDecisionStatus.READY, interaction,
            "توقف في مكان آمن وانتظر", motion.spokenMessageArabic, motion.reasonArabic,
            baseMotionAction = motion.action,
        )
        val gpsUsable = frame.gpsFreshness == GpsSignalFreshnessStatus.FRESH ||
            frame.gpsFreshness == GpsSignalFreshnessStatus.AGING
        if (motion.action == InMotionAction.STALE_TELEMETRY || !gpsUsable) return build(
            UnifiedDrivingAction.HOLD_POSITION, UnifiedDrivingDecisionStatus.STALE,
            DriverInteractionMode.VOICE_ONLY, "بيانات الحركة قديمة — لا تعِد التموضع",
            "لا تتحرك إلى منطقة أخرى اعتمادًا على موقع قديم. استمر بأمان إلى أن تتجدد إشارة GPS.",
            motion.reasonArabic, baseMotionAction = motion.action,
        )

        return when (motion.action) {
            InMotionAction.REPOSITION_TO_BETTER_ZONE -> {
                val zone = frame.confirmedMovementZoneId?.trim()?.takeIf { it.isNotEmpty() }
                if (zone == null) build(
                    UnifiedDrivingAction.HOLD_POSITION, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
                    "وجهة التحرك غير مثبتة",
                    "لا تتحرك إلى منطقة بديلة بعد. انتظر تثبيت رمز المنطقة وتأكيد المسار.",
                    "محرك الحركة اقترح إعادة التموضع، لكن لم يُمرر معرّف وجهة مثبت.",
                    baseMotionAction = motion.action,
                ) else build(
                    UnifiedDrivingAction.MOVE_TO_ZONE, UnifiedDrivingDecisionStatus.READY, interaction,
                    "تحرك إلى المنطقة الأفضل بعد التأكد من أمان الطريق",
                    motion.spokenMessageArabic, motion.reasonArabic, destinationZoneId = zone,
                    baseMotionAction = motion.action,
                )
            }
            InMotionAction.STOP_MOVING_AND_WAIT_SAFELY -> build(
                UnifiedDrivingAction.STOP_AND_WAIT, UnifiedDrivingDecisionStatus.READY, interaction,
                "توقف في مكان آمن وانتظر", motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.WAIT_IN_CURRENT_ZONE -> build(
                UnifiedDrivingAction.WAIT_IN_ZONE, UnifiedDrivingDecisionStatus.READY, interaction,
                "ابقَ في منطقتك الحالية", motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.ACCEPT_OFFER_TO_KEEP_GOAL_ON_TRACK, InMotionAction.ACCEPT_LOW_FARE_AS_BETTER_THAN_WAIT -> build(
                UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
                "اربط تقييم العرض بالإشعار الحالي",
                "يوجد قرار اقتصادي لعرض، لكن لم يصل معرّف الإشعار المطابق. لن أعرض أمر قبول غير مرتبط بعرض حي.",
                motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.WAIT_FOR_BETTER_OFFER -> build(
                UnifiedDrivingAction.WAIT_FOR_OFFER, UnifiedDrivingDecisionStatus.READY, interaction,
                "انتظر عرضًا أفضل", motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.SKIP_UNPROFITABLE_OFFER -> build(
                UnifiedDrivingAction.SKIP_OFFER, UnifiedDrivingDecisionStatus.READY, interaction,
                "سيب العرض غير المربح", motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.CONTINUE_TO_PICKUP -> build(
                UnifiedDrivingAction.CONTINUE_TO_PICKUP, UnifiedDrivingDecisionStatus.READY, interaction,
                motion.headlineArabic, motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.CONTINUE_PASSENGER_TRIP -> build(
                UnifiedDrivingAction.CONTINUE_PASSENGER_TRIP, UnifiedDrivingDecisionStatus.READY, interaction,
                motion.headlineArabic, motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.STOP_SHIFT_GOAL_REACHED, InMotionAction.STOP_SHIFT_NO_REMAINING_CAPACITY -> build(
                UnifiedDrivingAction.END_SHIFT, UnifiedDrivingDecisionStatus.READY, interaction,
                motion.headlineArabic, motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.NEEDS_DATA -> build(
                UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionStatus.NEEDS_DATA, interaction,
                motion.headlineArabic, motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
            InMotionAction.STALE_TELEMETRY -> build(
                UnifiedDrivingAction.HOLD_POSITION, UnifiedDrivingDecisionStatus.STALE, DriverInteractionMode.VOICE_ONLY,
                motion.headlineArabic, motion.spokenMessageArabic, motion.reasonArabic, baseMotionAction = motion.action,
            )
        }
    }

    private fun interactionMode(frame: UnifiedDrivingDecisionFrame): DriverInteractionMode {
        val gpsUsable = frame.gpsFreshness == GpsSignalFreshnessStatus.FRESH ||
            frame.gpsFreshness == GpsSignalFreshnessStatus.AGING
        val speed = frame.speedKmh
        return if (frame.phase == DrivingPhase.SEARCHING_EMPTY && gpsUsable &&
            speed != null && speed.isFinite() && speed >= 0.0 && speed < 5.0
        ) DriverInteractionMode.SCREEN_ALLOWED else DriverInteractionMode.VOICE_ONLY
    }

    private fun build(
        action: UnifiedDrivingAction,
        status: UnifiedDrivingDecisionStatus,
        interaction: DriverInteractionMode,
        headline: String,
        spoken: String,
        reason: String,
        sourceOfferId: String? = null,
        destinationZoneId: String? = null,
        estimatedNetEgp: Double? = null,
        estimatedNetPerHourEgp: Double? = null,
        estimatedNetPerKmEgp: Double? = null,
        baseMotionAction: InMotionAction? = null,
        offerRecommendation: ShiftRecommendation? = null,
    ) = UnifiedDrivingDecision(
        action = action, status = status, interactionMode = interaction,
        headlineArabic = headline, spokenMessageArabic = spoken, reasonArabic = reason,
        sourceOfferId = sourceOfferId, destinationZoneId = destinationZoneId,
        estimatedNetEgp = estimatedNetEgp, estimatedNetPerHourEgp = estimatedNetPerHourEgp,
        estimatedNetPerKmEgp = estimatedNetPerKmEgp, baseMotionAction = baseMotionAction,
        offerRecommendation = offerRecommendation, requiresDriverConfirmation = true,
        automaticRideActionPerformed = false,
    )
}
