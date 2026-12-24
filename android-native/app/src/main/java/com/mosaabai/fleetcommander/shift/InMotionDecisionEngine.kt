package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.economics.RideOfferEconomicsInput
import com.mosaabai.fleetcommander.economics.RideOfferFareBasis

enum class InMotionPhase { SEARCHING_EMPTY, APPROACHING_PICKUP_UNPAID, PASSENGER_ONBOARD, UNKNOWN }
enum class InMotionAction {
    WAIT_IN_CURRENT_ZONE, STOP_MOVING_AND_WAIT_SAFELY, REPOSITION_TO_BETTER_ZONE,
    ACCEPT_OFFER_TO_KEEP_GOAL_ON_TRACK, ACCEPT_LOW_FARE_AS_BETTER_THAN_WAIT,
    WAIT_FOR_BETTER_OFFER, SKIP_UNPROFITABLE_OFFER, CONTINUE_TO_PICKUP,
    CONTINUE_PASSENGER_TRIP, STOP_SHIFT_GOAL_REACHED, STOP_SHIFT_NO_REMAINING_CAPACITY,
    NEEDS_DATA, STALE_TELEMETRY
}
enum class ShiftGoalRisk { ON_TRACK, AT_RISK, REACHED, UNKNOWN }
enum class DriverInteractionMode { VOICE_ONLY, SCREEN_ALLOWED }

enum class ZonePerformanceEvidenceSource {
    COMPLETED_RIDES,
    OPERATING_WINDOWS,
}

data class InMotionZoneEstimate(
    val zoneId: String,
    /** Historical realized net EGP/hour from one evidence cohort, never a mixed denominator. */
    val realizedNetPerHourEgp: Double,
    /** Historical realized net EGP per total operating kilometre from the same cohort. */
    val realizedNetPerKmEgp: Double,
    val sampleCount: Int,
    val observedAtEpochMillis: Long,
    val evidenceSource: ZonePerformanceEvidenceSource = ZonePerformanceEvidenceSource.COMPLETED_RIDES,
)

data class InMotionVehicleCosts(
    val fuelConsumptionLitersPer100Km: Double?,
    val fuelPriceEgpPerLiter: Double?,
    val maintenanceCostEgpPerKm: Double,
    val timeValueEgpPerHour: Double,
    val blendedFuelCostEgpPerKm: Double? = null,
    val rentalCostEgpPerMinute: Double = 0.0,
)

data class InMotionShiftBudget(
    val targetNetEgp: Double,
    val actualNetEgp: Double,
    val remainingMinutes: Double,
    val remainingKilometers: Double
)

data class InMotionContext(
    val phase: InMotionPhase,
    val speedKmh: Double?,
    val telemetryAgeSeconds: Long,
    val nowEpochMillis: Long,
    val shift: InMotionShiftBudget,
    val vehicleCosts: InMotionVehicleCosts?,
    val currentZone: InMotionZoneEstimate? = null,
    val alternativeZone: InMotionZoneEstimate? = null,
    /** Route estimate to the alternative zone; must be refreshed with the location signal. */
    val alternativeTravelKm: Double? = null,
    val alternativeTravelMinutes: Double? = null,
    val pickupRemainingKm: Double? = null,
    val pickupRemainingMinutes: Double? = null,
    val acceptedOfferId: String? = null
)

data class InMotionPolicy(
    val maximumTelemetryAgeSeconds: Long = 30L,
    val maximumZoneEvidenceAgeMillis: Long = 15L * 60L * 1000L,
    val minimumZoneSamples: Int = 5,
    val minimumRepositionAdvantageEgp: Double = 20.0,
    val minimumRepositionAdvantagePercent: Double = 10.0
)

/**
 * A ride candidate carries its full operating cycle and provenance. Return time
 * is required separately from passenger-ride time; null is never treated as zero.
 */
data class InMotionOfferCandidate(
    val economics: RideOfferEconomicsInput,
    val pickupApproachDurationMinutes: Double?,
    val emptyReturnDurationMinutes: Double?,
    val inputSources: Map<String, ShiftInputSource>,
)

data class InMotionDecision(
    val action: InMotionAction,
    val phase: InMotionPhase,
    val goalRisk: ShiftGoalRisk,
    val interactionMode: DriverInteractionMode,
    val headlineArabic: String,
    val spokenMessageArabic: String,
    val reasonArabic: String,
    val requiredNetPerHourEgp: Double? = null,
    val requiredNetPerKmEgp: Double? = null,
    val estimatedNetEgp: Double? = null,
    val estimatedNetPerHourEgp: Double? = null,
    val estimatedNetPerKmEgp: Double? = null,
    val unpaidPickupFuelAndWearCostEgp: Double? = null,
    val unpaidPickupTimeCostEgp: Double? = null,
    val unpaidPickupRentalCostEgp: Double? = null,
    val estimatedFuelCostEgp: Double? = null,
    val estimatedRentalCostEgp: Double? = null,
    val repositionCostEgp: Double? = null,
    val expectedAdvantageEgp: Double? = null,
    val missingFields: List<String> = emptyList(),
    val validationErrors: List<String> = emptyList(),
    val requiresDriverConfirmation: Boolean = true,
    val automaticRideActionPerformed: Boolean = false
)

/** Offline, deterministic in-motion advisor. It never accepts/rejects rides automatically. */
class InMotionDecisionEngine(private val policy: InMotionPolicy = InMotionPolicy()) {

    init {
        require(policy.maximumTelemetryAgeSeconds > 0L) { "maximumTelemetryAgeSeconds must be positive" }
        require(policy.maximumZoneEvidenceAgeMillis > 0L) { "maximumZoneEvidenceAgeMillis must be positive" }
        require(policy.minimumZoneSamples > 0) { "minimumZoneSamples must be positive" }
        require(policy.minimumRepositionAdvantageEgp.isFinite() && policy.minimumRepositionAdvantageEgp >= 0.0)
        require(policy.minimumRepositionAdvantagePercent.isFinite() && policy.minimumRepositionAdvantagePercent >= 0.0)
    }

    fun evaluate(context: InMotionContext, candidate: InMotionOfferCandidate? = null): InMotionDecision {
        val telemetryFresh = context.telemetryAgeSeconds in 0L..policy.maximumTelemetryAgeSeconds
        val knownStationary = context.speedKmh?.let {
            it.isFinite() && it in 0.0..<MOVING_SPEED_THRESHOLD_KMH
        } == true
        // A stale low-speed sample is not proof that the vehicle is stationary.
        val interaction = if (
            context.phase == InMotionPhase.SEARCHING_EMPTY && telemetryFresh && knownStationary
        ) DriverInteractionMode.SCREEN_ALLOWED else DriverInteractionMode.VOICE_ONLY
        val invalid = validateContext(context)
        if (invalid.isNotEmpty()) return result(
            InMotionAction.NEEDS_DATA, context, interaction, ShiftGoalRisk.UNKNOWN,
            "بيانات الوردية غير مكتملة",
            "لا أستطيع حساب القرار الآن. أكمل بيانات الهدف والوقت والكيلومترات المتبقية.",
            "لا يتم افتراض أي قيمة ناقصة.", validationErrors = invalid
        )

        when (context.phase) {
            InMotionPhase.PASSENGER_ONBOARD -> return result(
                InMotionAction.CONTINUE_PASSENGER_TRIP, context, interaction,
                goalRisk(context.shift, null), "استمر في الرحلة الحالية",
                "أنت في رحلة فعلية. أكمل الرحلة بأمان، وسأعيد حساب وضع الوردية بعد انتهائها.",
                "لا يصدر النظام قرار توقف أو قبول رحلة جديدة أثناء وجود راكب."
            )
            InMotionPhase.APPROACHING_PICKUP_UNPAID -> {
                if (context.telemetryAgeSeconds > policy.maximumTelemetryAgeSeconds) return result(
                    InMotionAction.STALE_TELEMETRY, context, interaction,
                    goalRisk(context.shift, null), "بيانات الحركة قديمة",
                    "استمر في التوجه الآمن إلى نقطة الالتقاء. بيانات الموقع قديمة؛ لن أقدّر تكلفة الوصول الآن.",
                    "لا يتم إلغاء رحلة مقبولة بناءً على موقع قديم."
                )
                return evaluatePickupApproach(context, interaction)
            }
            InMotionPhase.UNKNOWN -> return result(
                InMotionAction.NEEDS_DATA, context, interaction, ShiftGoalRisk.UNKNOWN,
                "حدد حالة التشغيل",
                "هل تبحث عن رحلة، أم تتوجه إلى الراكب، أم يوجد راكب معك؟",
                "حالة التشغيل غير معروفة."
            )
            InMotionPhase.SEARCHING_EMPTY -> Unit
        }

        if (context.telemetryAgeSeconds > policy.maximumTelemetryAgeSeconds) return result(
            InMotionAction.STALE_TELEMETRY, context, interaction,
            goalRisk(context.shift, null), "إشارة الحركة قديمة",
            "ابقَ على قرارك الحالي ولا تتحرك إلى منطقة أخرى اعتمادًا على بيانات قديمة.",
            "يلزم تحديث بيانات الحركة قبل توصية التحرك."
        )
        if (context.shift.remainingMinutes <= 0.0 || context.shift.remainingKilometers <= 0.0) {
            val reached = context.shift.targetNetEgp <= context.shift.actualNetEgp
            return result(
                if (reached) InMotionAction.STOP_SHIFT_GOAL_REACHED else InMotionAction.STOP_SHIFT_NO_REMAINING_CAPACITY,
                context, interaction, if (reached) ShiftGoalRisk.REACHED else ShiftGoalRisk.AT_RISK,
                if (reached) "وصلت إلى هدف الوردية" else "انتهت سعة الوردية المتاحة",
                if (reached) "حققت صافي هدفك. يمكنك إنهاء الوردية في مكان آمن."
                else "الوقت أو الكيلومترات المتبقية وصلت إلى الصفر. أوقف استقبال رحلات جديدة وراجع الوردية بأمان.",
                "لا توجد سعة زمنية أو مسافية متبقية لرحلة جديدة."
            )
        }
        if (context.shift.targetNetEgp <= context.shift.actualNetEgp) return result(
            InMotionAction.STOP_SHIFT_GOAL_REACHED, context, interaction, ShiftGoalRisk.REACHED,
            "وصلت إلى هدف الوردية", "حققت صافي هدفك. يمكنك إنهاء الوردية في مكان آمن.",
            "صافي الدخل الفعلي بلغ الهدف المسجل."
        )
        if (candidate != null) return evaluateCandidate(context, interaction, candidate)
        return evaluateZones(context, interaction)
    }

    private fun evaluatePickupApproach(c: InMotionContext, interaction: DriverInteractionMode): InMotionDecision {
        val vehicle = c.vehicleCosts
        val km = c.pickupRemainingKm
        val minutes = c.pickupRemainingMinutes
        val missing = buildList {
            if (vehicle == null) add("vehicleCosts")
            if (km == null) add("pickupRemainingKm")
            if (minutes == null) add("pickupRemainingMinutes")
        }
        if (missing.isNotEmpty()) return result(
            InMotionAction.CONTINUE_TO_PICKUP, c, interaction, goalRisk(c.shift, null),
            "توجّه إلى الراكب",
            "أنت في طريقك إلى الراكب. أكمل التوجه بأمان؛ لا تتوفر بيانات كافية لحساب تكلفة الوصول غير المدفوعة.",
            "لا يتم إسقاط رحلة مقبولة بسبب نقص تقدير التكلفة.", missingFields = missing
        )
        val v = requireNotNull(vehicle)
        val distance = requireNotNull(km)
        val duration = requireNotNull(minutes)
        val errors = validateVehicle(v) + buildList {
            if (!distance.isFinite() || distance < 0.0) add("pickupRemainingKm")
            if (!duration.isFinite() || duration < 0.0) add("pickupRemainingMinutes")
        }
        if (errors.isNotEmpty()) return result(
            InMotionAction.CONTINUE_TO_PICKUP, c, interaction, goalRisk(c.shift, null),
            "توجّه بحذر إلى الراكب",
            "تعذر حساب تكلفة الوصول غير المدفوعة. أكمل بأمان وراجع بيانات السيارة لاحقًا.",
            "قيمة مسافة أو زمن الوصول غير صالحة.", validationErrors = errors
        )
        val operatingCosts = VehicleOperatingCostEngine.calculate(distance, duration, v)
        if (operatingCosts == null) {
            return result(
                InMotionAction.CONTINUE_TO_PICKUP, c, interaction, goalRisk(c.shift, null),
                "تعذر حساب تكلفة الوصول بدقة",
                "تجاوز حساب تكلفة الوقود أو الوقت النطاق الرقمي. أكمل التوجه إلى الراكب بأمان؛ لم أعرض رقمًا غير موثوق.",
                "الرحلة مقبولة بالفعل؛ فشل تقدير التكلفة لا يلغيها ولا يوصي بترك نقطة الالتقاء.",
                validationErrors = listOf("pickupEconomicsOverflow")
            )
        }
        val cost = operatingCosts.fuelAndWearCostEgp
        val timeCost = operatingCosts.timeCostEgp
        val rentalCost = operatingCosts.rentalCostEgp
        return result(
            InMotionAction.CONTINUE_TO_PICKUP, c, interaction, goalRisk(c.shift, null),
            "الوصول إلى الراكب تكلفة غير مدفوعة",
            "تكلفة الوقود والاستهلاك للوصول ${money(cost)} جنيه، وقيمة الوقت ${money(timeCost)} جنيه، وحصة الإيجار ${money(rentalCost)} جنيه. أكمل بأمان.",
            "مسافة الوصول قبل بدء الرحلة لا تدخل ضمن أجرة الراكب، لذلك نحتسب الوقود والصيانة والوقت والإيجار كتكاليف منفصلة.",
            unpaidPickupFuelAndWearCostEgp = cost,
            unpaidPickupTimeCostEgp = timeCost,
            unpaidPickupRentalCostEgp = rentalCost
        )
    }

    private fun evaluateCandidate(
        c: InMotionContext,
        interaction: DriverInteractionMode,
        candidate: InMotionOfferCandidate,
    ): InMotionDecision {
        val offer = candidate.economics
        val pickupKm = offer.pickupDistanceKm
        val tripKm = offer.tripDistanceKm
        val returnKm = offer.emptyReturnDistanceKm
        val rideMinutes = offer.estimatedMinutes
        val pickupMinutes = candidate.pickupApproachDurationMinutes
        val returnMinutes = candidate.emptyReturnDurationMinutes

        val shift = c.shift
        val gap = (shift.targetNetEgp - shift.actualNetEgp).coerceAtLeast(0.0)
        val requiredPace = gap / (shift.remainingMinutes / 60.0)
        val requiredNetPerKm = gap / shift.remainingKilometers
        if (!requiredPace.isFinite() || !requiredNetPerKm.isFinite()) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "وتيرة هدف الوردية خارج النطاق الرقمي",
            "لا أستطيع حساب الوتيرة المطلوبة من الوقت أو المسافة المتبقية. راجع ميزانية الوردية.",
            "نتجت قيمة غير محدودة عند اشتقاق صافي الساعة أو صافي الكيلومتر المطلوب.",
            validationErrors = listOf("shiftPaceOverflow")
        )

        val missing = buildList {
            if (offer.fareEgp == null) add("fareEgp")
            if (offer.fareBasis == null) add("fareBasis")
            if (pickupKm == null) add("pickupDistanceKm")
            if (tripKm == null) add("tripDistanceKm")
            if (returnKm == null) add("emptyReturnDistanceKm")
            if (pickupMinutes == null) add("pickupApproachDurationMinutes")
            else if (candidate.inputSources["pickupApproachDurationMinutes"] == null) add("pickupApproachDurationMinutes.source")
            if (rideMinutes == null) add("estimatedMinutes")
            else if (candidate.inputSources["estimatedMinutes"] == null) add("estimatedMinutes.source")
            if (returnMinutes == null) add("emptyReturnDurationMinutes")
            else if (candidate.inputSources["emptyReturnDurationMinutes"] == null) {
                add("emptyReturnDurationMinutes.source")
            }
        }
        if (missing.isNotEmpty()) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "بيانات دورة الرحلة أو مصادرها ناقصة",
            "لا أستطيع تقييم العرض قبل تأكيد الأجرة والمصدر ومسافات الوصول والرحلة والعودة وزمن العودة. لن أفترض أن العودة صفر.",
            "يجب أن تكون مصادر المدخلات معروفة، وأن تشمل الحساب دورة التشغيل كاملة.",
            requiredNetPerHourEgp = requiredPace,
            requiredNetPerKmEgp = requiredNetPerKm,
            missingFields = missing
        )

        val validPickupKm = requireNotNull(pickupKm)
        val validTripKm = requireNotNull(tripKm)
        val validReturnKm = requireNotNull(returnKm)
        val validRideMinutes = requireNotNull(rideMinutes)
        val validPickupMinutes = requireNotNull(pickupMinutes)
        val validReturnMinutes = requireNotNull(returnMinutes)
        val totalCandidateKm = validPickupKm + validTripKm + validReturnKm
        val totalCandidateMinutes = validPickupMinutes + validRideMinutes + validReturnMinutes
        val candidateErrors = buildList {
            if (!validPickupKm.isFinite() || validPickupKm < 0.0) add("pickupDistanceKm")
            if (!validTripKm.isFinite() || validTripKm <= 0.0) add("tripDistanceKm")
            if (!validReturnKm.isFinite() || validReturnKm < 0.0) add("emptyReturnDistanceKm")
            if (!validPickupMinutes.isFinite() || validPickupMinutes < 0.0) add("pickupApproachDurationMinutes")
            if (!validRideMinutes.isFinite() || validRideMinutes <= 0.0) add("estimatedMinutes")
            if (!validReturnMinutes.isFinite() || validReturnMinutes < 0.0) {
                add("emptyReturnDurationMinutes")
            }
            if (!totalCandidateKm.isFinite()) add("totalCandidateDistanceOverflow")
            if (!totalCandidateMinutes.isFinite()) add("totalCandidateDurationOverflow")
        }
        if (candidateErrors.isNotEmpty()) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "مدخلات دورة الرحلة غير صالحة",
            "راجع مسافات وزمن الوصول والرحلة والعودة؛ لا يمكن إصدار قرار موثوق بهذه القيم.",
            "مجموع المسافة أو الزمن تجاوز النطاق الحسابي أو احتوى قيمة غير صالحة.",
            requiredNetPerHourEgp = requiredPace,
            requiredNetPerKmEgp = requiredNetPerKm,
            validationErrors = candidateErrors
        )

        if (totalCandidateKm > shift.remainingKilometers ||
            totalCandidateMinutes > shift.remainingMinutes
        ) return result(
            InMotionAction.SKIP_UNPROFITABLE_OFFER, c, interaction, ShiftGoalRisk.AT_RISK,
            "سيب العرض — يتجاوز ميزانية الوردية",
            "الدورة الكاملة، بما فيها الوصول والرحلة والرجوع الفارغ، تتجاوز الوقت أو الكيلومترات المتبقية في ورديتك.",
            "تم احتساب كل مراحل المسافة والزمن ضمن سعة الوردية.",
            requiredNetPerHourEgp = requiredPace,
            requiredNetPerKmEgp = requiredNetPerKm
        )

        val vehicle = c.vehicleCosts ?: return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "بيانات تكلفة السيارة ناقصة",
            "أحتاج استهلاك الوقود وسعره وتكلفة الكيلومتر قبل تقييم العرض.",
            "لا يمكن حساب صافي الرحلة دون تكلفة تشغيل السيارة.",
            requiredNetPerHourEgp = requiredPace,
            requiredNetPerKmEgp = requiredNetPerKm,
            missingFields = listOf("vehicleCosts")
        )
        val vehicleErrors = validateVehicle(vehicle)
        if (vehicleErrors.isNotEmpty()) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "بيانات السيارة غير صالحة",
            "راجع إعدادات الوقود وتكلفة الكيلومتر وقيمة الوقت.",
            "مدخلات تشغيل السيارة خارج النطاق.",
            requiredNetPerHourEgp = requiredPace,
            requiredNetPerKmEgp = requiredNetPerKm,
            validationErrors = vehicleErrors
        )

        fun sourced(value: Double?, field: String) =
            SourcedValue(value, candidate.inputSources[field])

        val fareBasis = offer.fareBasis?.let {
            when (it) {
                RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE ->
                    ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE
                RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE ->
                    ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
            }
        }
        val allocatedRentalCost = vehicle.rentalCostEgpPerMinute * totalCandidateMinutes
        if (!allocatedRentalCost.isFinite() || allocatedRentalCost !in 0.0..1_000_000.0) {
            return result(
                InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
                "تعذر حساب حصة إيجار دورة الرحلة",
                "مدة الدورة أو معدل الإيجار خارج النطاق؛ لن أخمّن التكلفة.",
                "تعذر حساب المبلغ المخصص للإيجار على زمن الوصول والرحلة والرجوع.",
                validationErrors = listOf("allocatedRentalCostEgp")
            )
        }
        val assessment = ShiftDecisionEngine().assess(
            ShiftDecisionInput(
                fareEgp = sourced(offer.fareEgp, "fareEgp"),
                fareBasis = SourcedValue(fareBasis, candidate.inputSources["fareBasis"]),
                commissionPercent = sourced(offer.platformFeePercent, "commissionPercent"),
                pickupDistanceKm = sourced(validPickupKm, "pickupDistanceKm"),
                tripDistanceKm = sourced(validTripKm, "tripDistanceKm"),
                emptyReturnDistanceKm = sourced(validReturnKm, "emptyReturnDistanceKm"),
                totalDurationMinutes = SourcedValue(totalCandidateMinutes, ShiftInputSource.DERIVED),
                fuelConsumptionLitersPer100Km = if (vehicle.blendedFuelCostEgpPerKm == null)
                    SourcedValue(requireNotNull(vehicle.fuelConsumptionLitersPer100Km), ShiftInputSource.VEHICLE_PROFILE)
                else SourcedValue(null, null),
                fuelPriceEgpPerLiter = if (vehicle.blendedFuelCostEgpPerKm == null)
                    SourcedValue(requireNotNull(vehicle.fuelPriceEgpPerLiter), ShiftInputSource.VEHICLE_PROFILE)
                else SourcedValue(null, null),
                maintenanceCostEgpPerKm = SourcedValue(
                    vehicle.maintenanceCostEgpPerKm, ShiftInputSource.VEHICLE_PROFILE
                ),
                otherCostEgp = sourced(offer.otherCostsEgp, "otherCostEgp"),
                minimumNetPerHourEgp = sourced(offer.minimumNetPerHourEgp, "minimumNetPerHourEgp"),
                minimumNetPerKmEgp = sourced(offer.minimumNetPerKmEgp, "minimumNetPerKmEgp"),
                blendedFuelCostEgpPerKm = if (vehicle.blendedFuelCostEgpPerKm != null)
                    SourcedValue(vehicle.blendedFuelCostEgpPerKm, ShiftInputSource.VEHICLE_PROFILE)
                else SourcedValue(null, null),
                allocatedRentalCostEgp = SourcedValue(
                    allocatedRentalCost,
                    if (vehicle.rentalCostEgpPerMinute > 0.0) ShiftInputSource.VEHICLE_PROFILE else ShiftInputSource.DERIVED
                )
            )
        )
        if (assessment.status != ShiftDecisionStatus.READY) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            if (assessment.status == ShiftDecisionStatus.INVALID_INPUT) {
                "مدخلات العرض غير صالحة"
            } else {
                "لا يمكن تقييم العرض"
            },
            "بيانات الأجرة أو العمولة أو التكاليف ناقصة أو بلا مصدر موثوق أو غير صالحة. لن أخمّنها.",
            "تم تمرير الحساب إلى محرك اقتصاد الرحلة الموحد مع التحقق من مصدر كل قيمة.",
            requiredNetPerHourEgp = requiredPace,
            requiredNetPerKmEgp = requiredNetPerKm,
            missingFields = assessment.missingFields,
            validationErrors = assessment.invalidFields
        )

        val totalOperatingDistanceKm = requireNotNull(assessment.totalDistanceKm)
        if (totalOperatingDistanceKm > shift.remainingKilometers) return candidateResult(
            InMotionAction.SKIP_UNPROFITABLE_OFFER, c, interaction, ShiftGoalRisk.AT_RISK,
            "سيب العرض — يتجاوز كيلومترات الوردية",
            "مسافة الوصول والرحلة والرجوع الفارغ تتجاوز الكيلومترات المتبقية في ورديتك.",
            assessment, requiredPace, requiredNetPerKm
        )

        val net = requireNotNull(assessment.netEgp)
        val perHour = requireNotNull(assessment.netPerHourEgp)
        val perKm = requireNotNull(assessment.netPerKmEgp)
        val minimumPerKm = requireNotNull(offer.minimumNetPerKmEgp)
        val meetsPace = perHour >= requiredPace && perKm >= requiredNetPerKm
        val risk = if (meetsPace) ShiftGoalRisk.ON_TRACK else ShiftGoalRisk.AT_RISK
        if (net <= 0.0 || assessment.recommendation == ShiftRecommendation.SKIP) return candidateResult(
            InMotionAction.SKIP_UNPROFITABLE_OFFER, c, interaction, risk,
            "سيب العرض — صافي دورة التشغيل غير موجب",
            "العرض لا يغطي تكاليف دورة التشغيل بعد احتساب العودة الفارغة. سيبه وانتظر عرضًا أفضل.",
            assessment, requiredPace, requiredNetPerKm
        )
        if (perKm < minimumPerKm) return candidateResult(
            InMotionAction.SKIP_UNPROFITABLE_OFFER, c, interaction, risk,
            "سيب العرض — العائد لكل كيلومتر منخفض",
            "العائد لكل كيلومتر بعد احتساب العودة أقل من الحد الأدنى لسيارتك. لا تقبل لمجرد تعويض الوقت.",
            assessment, requiredPace, requiredNetPerKm
        )
        if (meetsPace && assessment.recommendation == ShiftRecommendation.ACCEPT) return candidateResult(
            InMotionAction.ACCEPT_OFFER_TO_KEEP_GOAL_ON_TRACK, c, interaction, ShiftGoalRisk.ON_TRACK,
            "اقبل — يحافظ على وتيرة هدف الوردية",
            "الدورة الكاملة تحقق حد الربحية وتتماشى مع صافي الساعة المطلوب للوصول إلى هدفك. راجع العرض ثم قرر.",
            assessment, requiredPace, requiredNetPerKm
        )

        val current = c.currentZone
        if (perKm >= minimumPerKm && isUsable(current, c.nowEpochMillis) &&
            perHour > requireNotNull(current).realizedNetPerHourEgp
        ) return candidateResult(
            InMotionAction.ACCEPT_LOW_FARE_AS_BETTER_THAN_WAIT, c, interaction,
            ShiftGoalRisk.AT_RISK, "اقبل كحل تعويضي — الهدف ما زال في خطر",
            "العرض أقل من وتيرة هدفك، لكنه أفضل من متوسط صافي الساعة في منطقتك الحالية ويغطي الحد الأدنى لكل كيلومتر. قبوله يحسن فرصك ولا يضمن بلوغ الهدف. القرار لك.",
            assessment, requiredPace, requiredNetPerKm
        )

        return candidateResult(
            InMotionAction.WAIT_FOR_BETTER_OFFER, c, interaction, ShiftGoalRisk.AT_RISK,
            "انتظر عرضًا أفضل",
            "العرض لا يحقق وتيرة هدف الوردية، ولا توجد مقارنة محلية موثوقة تثبت أنه أفضل من الانتظار.",
            assessment, requiredPace, requiredNetPerKm
        )
    }

    private fun evaluateZones(c: InMotionContext, interaction: DriverInteractionMode): InMotionDecision {
        val current = c.currentZone
        val alternative = c.alternativeZone
        if (!isUsable(current, c.nowEpochMillis) || !isUsable(alternative, c.nowEpochMillis)) return result(
            InMotionAction.STOP_MOVING_AND_WAIT_SAFELY, c, interaction,
            current?.takeIf { isUsable(it, c.nowEpochMillis) }?.let { zoneGoalRisk(c.shift, it) }
                ?: goalRisk(c.shift, null),
            "توقف عن الدوران وانتظر في مكان آمن",
            "لا توجد مقارنة حديثة وموثوقة تبرر مواصلة البحث بالسيارة. لا تحرق البنزين في الدوران؛ عند أقرب مكان آمن توقف وانتظر عرضًا جديدًا.",
            "بيانات المنطقة الحالية أو البديلة غير كافية لتبرير استهلاك وقود إضافي."
        )
        if (requireNotNull(current).zoneId == requireNotNull(alternative).zoneId) return result(
            InMotionAction.STOP_MOVING_AND_WAIT_SAFELY, c, interaction, goalRisk(c.shift, null),
            "توقف عن الدوران وانتظر في مكان آمن", "المنطقة البديلة هي نفس منطقتك الحالية. لا توجد فائدة من التحرك؛ توقف عند أقرب مكان آمن وانتظر.",
            "لا يوجد انتقال جغرافي فعلي."
        )
        val travelKm = c.alternativeTravelKm
        val travelMinutes = c.alternativeTravelMinutes
        if (travelKm == null || travelMinutes == null) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "مسافة الانتقال مطلوبة",
            "توجد بيانات أداء أفضل في منطقة أخرى، لكن أحتاج مسافة وزمن الانتقال لحساب تكلفة البنزين والوقت قبل التوصية بالحركة.",
            "لا يصدر النظام قرار إعادة تموضع اعتمادًا على معدل دخل المنطقة وحده."
        )
        if (!travelKm.isFinite() || travelKm <= 0.0 ||
            !travelMinutes.isFinite() || travelMinutes <= 0.0 ||
            travelMinutes >= c.shift.remainingMinutes
        ) return result(
            InMotionAction.WAIT_IN_CURRENT_ZONE, c, interaction, goalRisk(c.shift, null),
            "ابقَ في المنطقة الحالية",
            "الانتقال المقترح يستهلك وقتًا أكبر من المتاح أو يحتوي على بيانات غير صالحة.",
            "مدة أو مسافة إعادة التموضع غير صالحة أو تتجاوز الوقت المتبقي."
        )
        if (travelKm > c.shift.remainingKilometers) return result(
            InMotionAction.WAIT_IN_CURRENT_ZONE, c, interaction, goalRisk(c.shift, null),
            "لا تستهلك كيلومترات الوردية في الانتقال",
            "المسافة إلى المنطقة البديلة تتجاوز ميزانية الكيلومترات المتبقية.",
            "إعادة التموضع تتجاوز المسافة المتاحة."
        )
        val vehicle = c.vehicleCosts ?: return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "بيانات تكلفة السيارة ناقصة", "أحتاج تكلفة الوقود والصيانة وقيمة الوقت قبل المقارنة.",
            "تعذر حساب تكلفة الانتقال.", missingFields = listOf("vehicleCosts")
        )
        val errors = validateVehicle(vehicle)
        if (errors.isNotEmpty()) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "بيانات تكلفة السيارة غير صالحة", "راجع إعدادات السيارة.",
            "مدخلات تكلفة الانتقال غير صالحة.", validationErrors = errors
        )
        val operatingCosts = VehicleOperatingCostEngine.calculate(
            distanceKm = travelKm,
            durationMinutes = travelMinutes,
            vehicle = vehicle,
        ) ?: return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "تكلفة الانتقال خارج النطاق الحسابي",
            "لا تتحرك بناءً على تقدير تكلفة غير صالح؛ راجع مسافة وزمن الطريق وبيانات السيارة.",
            "فشل محرك تكلفة تشغيل السيارة بسبب overflow أو مدخل غير صالح.",
            validationErrors = listOf("repositionEconomicsOverflow")
        )
        val repositionCost = operatingCosts.totalCostEgp
        val currentZoneEstimate = requireNotNull(current)
        val alternativeZoneEstimate = requireNotNull(alternative)
        val goalGap = c.shift.targetNetEgp - c.shift.actualNetEgp
        if (!goalGap.isFinite()) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "فجوة هدف الوردية خارج النطاق الرقمي",
            "لا تتحرك بناءً على مقارنة المناطق؛ راجع صافي الدخل والهدف المسجلين.",
            "طرح صافي الدخل الفعلي من الهدف تجاوز النطاق الرقمي.",
            validationErrors = listOf("shiftGoalGapOverflow")
        )
        val remainingGoalGap = goalGap.coerceAtLeast(0.0)
        // Compute capped capacities without first multiplying potentially huge rates.
        // This keeps valid high-rate estimates bounded by the actual remaining goal.
        val currentExpected = minOf(
            cappedCapacity(
                currentZoneEstimate.realizedNetPerHourEgp,
                c.shift.remainingMinutes / 60.0,
                remainingGoalGap,
            ),
            cappedCapacity(
                currentZoneEstimate.realizedNetPerKmEgp,
                c.shift.remainingKilometers,
                remainingGoalGap,
            ),
        )
        val alternativeWorkingMinutes = c.shift.remainingMinutes - travelMinutes
        val alternativeWorkingKilometers = c.shift.remainingKilometers - travelKm
        val alternativeExpected = minOf(
            cappedCapacity(
                alternativeZoneEstimate.realizedNetPerHourEgp,
                alternativeWorkingMinutes / 60.0,
                remainingGoalGap,
            ),
            cappedCapacity(
                alternativeZoneEstimate.realizedNetPerKmEgp,
                alternativeWorkingKilometers,
                remainingGoalGap,
            ),
        ) - repositionCost
        val advantage = alternativeExpected - currentExpected
        val requiredAdvantage = maxOf(
            policy.minimumRepositionAdvantageEgp,
            currentExpected * policy.minimumRepositionAdvantagePercent / 100.0
        )
        if (!listOf(
                operatingCosts.fuelCostEgp, operatingCosts.wearCostEgp,
                operatingCosts.timeCostEgp, repositionCost, goalGap, currentExpected,
                alternativeExpected, advantage, requiredAdvantage,
            ).all(Double::isFinite)
        ) return result(
            InMotionAction.NEEDS_DATA, c, interaction, ShiftGoalRisk.UNKNOWN,
            "تعذر حساب مقارنة المناطق بأمان",
            "لا تتحرك بناءً على هذه المقارنة؛ توجد قيمة حسابية خارج النطاق. راجع بيانات التكلفة والوردية والطريق.",
            "نتجت قيمة غير محدودة أثناء تقدير العائد أو تكلفة الانتقال.",
            validationErrors = listOf("zoneEconomicsOverflow")
        )
        val shouldMove = advantage >= requiredAdvantage
        return result(
            if (shouldMove) InMotionAction.REPOSITION_TO_BETTER_ZONE
            else if (advantage <= 0.0) InMotionAction.STOP_MOVING_AND_WAIT_SAFELY
            else InMotionAction.WAIT_IN_CURRENT_ZONE,
            c, interaction,
            if (shouldMove) zoneGoalRisk(
                c.shift, alternativeZoneEstimate, alternativeWorkingMinutes, alternativeWorkingKilometers
            ) else zoneGoalRisk(c.shift, currentZoneEstimate),
            if (shouldMove) "تحرّك إلى المنطقة الأعلى عائدًا" else "ابقَ في منطقتك الحالية",
            if (shouldMove) "بعد خصم تكلفة الوقود والصيانة وقيمة وقت الانتقال، المنطقة البديلة يُتوقع أن تحقق زيادة صافية تقارب ${money(advantage)} جنيه. تحرّك فقط عندما يكون ذلك آمنًا."
            else if (advantage <= 0.0) "الانتقال سيستهلك وقتًا ووقودًا أكثر مما سيضيفه. لا تواصل الدوران؛ توقف عند أقرب مكان آمن وانتظر."
            else "الفرق المتوقع لا يبرر الانتقال. ابقَ في منطقتك الحالية وانتظر عرضًا أفضل.",
            "المقارنة تستخدم متوسط صافي الساعة الفعلي في المنطقتين وعدد العينات وحداثتها.",
            repositionCostEgp = repositionCost, expectedAdvantageEgp = advantage
        )
    }

    private fun candidateResult(
        action: InMotionAction, c: InMotionContext, interaction: DriverInteractionMode,
        risk: ShiftGoalRisk, headline: String, spoken: String,
        assessment: ShiftDecisionAssessment, requiredPace: Double, requiredNetPerKm: Double
    ) = result(
        action, c, interaction, risk, headline, spoken,
        "الحساب يستخدم محرك اقتصاد الرحلة الموحد مع وقت ومسافة دورة التشغيل كاملة.",
        requiredNetPerHourEgp = requiredPace,
        requiredNetPerKmEgp = requiredNetPerKm,
        estimatedNetEgp = assessment.netEgp,
        estimatedNetPerHourEgp = assessment.netPerHourEgp,
        estimatedNetPerKmEgp = assessment.netPerKmEgp,
        estimatedFuelCostEgp = assessment.fuelCostEgp,
        estimatedRentalCostEgp = assessment.rentalCostEgp
    )

    private fun result(
        action: InMotionAction, c: InMotionContext, interaction: DriverInteractionMode,
        risk: ShiftGoalRisk, headline: String, spoken: String, reason: String,
        requiredNetPerHourEgp: Double? = null, requiredNetPerKmEgp: Double? = null,
        estimatedNetEgp: Double? = null,
        estimatedNetPerHourEgp: Double? = null, estimatedNetPerKmEgp: Double? = null,
        unpaidPickupFuelAndWearCostEgp: Double? = null, unpaidPickupTimeCostEgp: Double? = null,
        unpaidPickupRentalCostEgp: Double? = null,
        estimatedFuelCostEgp: Double? = null, estimatedRentalCostEgp: Double? = null,
        repositionCostEgp: Double? = null, expectedAdvantageEgp: Double? = null,
        missingFields: List<String> = emptyList(), validationErrors: List<String> = emptyList()
    ) = InMotionDecision(
        action, c.phase, risk, interaction, headline, spoken, reason,
        requiredNetPerHourEgp, requiredNetPerKmEgp, estimatedNetEgp, estimatedNetPerHourEgp, estimatedNetPerKmEgp,
        unpaidPickupFuelAndWearCostEgp, unpaidPickupTimeCostEgp, unpaidPickupRentalCostEgp,
        estimatedFuelCostEgp, estimatedRentalCostEgp, repositionCostEgp, expectedAdvantageEgp,
        missingFields, validationErrors
    )

    private fun validateContext(c: InMotionContext): List<String> = buildList {
        if (c.nowEpochMillis < 0L) add("nowEpochMillis")
        if (c.telemetryAgeSeconds < 0L) add("telemetryAgeSeconds")
        c.speedKmh?.let { if (!it.isFinite() || it !in 0.0..250.0) add("speedKmh") }
        if (!c.shift.targetNetEgp.isFinite() || c.shift.targetNetEgp < 0.0) add("targetNetEgp")
        if (!c.shift.actualNetEgp.isFinite()) add("actualNetEgp")
        if (!c.shift.remainingMinutes.isFinite() || c.shift.remainingMinutes < 0.0) add("remainingMinutes")
        if (!c.shift.remainingKilometers.isFinite() || c.shift.remainingKilometers < 0.0) add("remainingKilometers")
    }

    private fun validateVehicle(v: InMotionVehicleCosts): List<String> = buildList {
        if (v.blendedFuelCostEgpPerKm != null) {
            if (!v.blendedFuelCostEgpPerKm.isFinite() || v.blendedFuelCostEgpPerKm !in 0.0..10_000.0) {
                add("blendedFuelCostEgpPerKm")
            }
        } else {
            if (v.fuelConsumptionLitersPer100Km == null ||
                !v.fuelConsumptionLitersPer100Km.isFinite() || v.fuelConsumptionLitersPer100Km !in 1.0..50.0
            ) add("fuelConsumptionLitersPer100Km")
            if (v.fuelPriceEgpPerLiter == null ||
                !v.fuelPriceEgpPerLiter.isFinite() || v.fuelPriceEgpPerLiter <= 0.0
            ) add("fuelPriceEgpPerLiter")
        }
        if (!v.maintenanceCostEgpPerKm.isFinite() || v.maintenanceCostEgpPerKm < 0.0) add("maintenanceCostEgpPerKm")
        if (!v.timeValueEgpPerHour.isFinite() || v.timeValueEgpPerHour < 0.0) add("timeValueEgpPerHour")
        if (!v.rentalCostEgpPerMinute.isFinite() || v.rentalCostEgpPerMinute < 0.0 ||
            v.rentalCostEgpPerMinute > 100_000.0
        ) add("rentalCostEgpPerMinute")
    }

    private fun isUsable(zone: InMotionZoneEstimate?, now: Long): Boolean =
        zone != null && zone.zoneId.isNotBlank() && zone.realizedNetPerHourEgp.isFinite() &&
            zone.realizedNetPerKmEgp.isFinite() && zone.sampleCount >= policy.minimumZoneSamples &&
            zone.observedAtEpochMillis in (now - policy.maximumZoneEvidenceAgeMillis)..now

    private fun zoneGoalRisk(
        shift: InMotionShiftBudget,
        zone: InMotionZoneEstimate,
        availableMinutes: Double = shift.remainingMinutes,
        availableKilometers: Double = shift.remainingKilometers,
    ): ShiftGoalRisk {
        val gap = shift.targetNetEgp - shift.actualNetEgp
        if (!gap.isFinite()) return ShiftGoalRisk.UNKNOWN
        if (gap <= 0.0) return ShiftGoalRisk.REACHED
        if (availableMinutes <= 0.0 || availableKilometers <= 0.0) return ShiftGoalRisk.AT_RISK
        val feasibleNet = minOf(
            cappedCapacity(zone.realizedNetPerHourEgp, availableMinutes / 60.0, gap),
            cappedCapacity(zone.realizedNetPerKmEgp, availableKilometers, gap),
        )
        return if (feasibleNet >= gap) ShiftGoalRisk.ON_TRACK else ShiftGoalRisk.AT_RISK
    }

    private fun cappedCapacity(rate: Double, availableUnits: Double, goalCap: Double): Double {
        if (availableUnits <= 0.0) return 0.0
        // Preserve a loss-making baseline instead of disguising it as zero.
        // Positive forecasts remain capped by the remaining shift goal.
        if (rate < 0.0) return rate * availableUnits
        if (goalCap <= 0.0 || rate == 0.0) return 0.0
        val rateNeededToReachGoal = goalCap / availableUnits
        return if (rate >= rateNeededToReachGoal) goalCap else rate * availableUnits
    }

    private fun goalRisk(s: InMotionShiftBudget, candidatePerHour: Double?): ShiftGoalRisk {
        val gap = s.targetNetEgp - s.actualNetEgp
        if (gap <= 0.0) return ShiftGoalRisk.REACHED
        if (s.remainingMinutes <= 0.0 || s.remainingKilometers <= 0.0) return ShiftGoalRisk.AT_RISK
        if (candidatePerHour == null) return ShiftGoalRisk.UNKNOWN
        return if (candidatePerHour >= gap / (s.remainingMinutes / 60.0)) ShiftGoalRisk.ON_TRACK else ShiftGoalRisk.AT_RISK
    }

    private fun money(value: Double) = String.format(java.util.Locale.US, "%.2f", value)

    companion object { private const val MOVING_SPEED_THRESHOLD_KMH = 5.0 }
}
