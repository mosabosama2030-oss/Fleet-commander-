package com.mosaabai.fleetcommander.shift

enum class ShiftForecastStatus {
    GOAL_REACHED,
    NO_CAPACITY,
    ON_TRACK,
    AT_RISK,
    NEEDS_EVIDENCE,
    INVALID_INPUT,
}

enum class ShiftForecastConstraint {
    TIME,
    DISTANCE,
    BOTH,
    NONE,
}

data class ShiftGoalForecast(
    val status: ShiftForecastStatus,
    val goalGapEgp: Double?,
    val requiredNetPerHourEgp: Double?,
    val requiredNetPerKmEgp: Double?,
    val projectedAdditionalNetEgp: Double?,
    val capacityByTimeEgp: Double?,
    val capacityByDistanceEgp: Double?,
    val limitingConstraint: ShiftForecastConstraint,
    val evidenceSource: ZonePerformanceEvidenceSource?,
    val sampleCount: Int,
    val reasonArabic: String,
)

/**
 * Forecasts what the driver's current, source-selected zone performance could
 * add within the remaining shift budgets. It never mixes ride and operating-
 * window cohorts; the supplied zone estimate must already pass freshness and
 * sample eligibility checks.
 */
object ShiftGoalForecastEngine {
    fun evaluate(
        shift: InMotionShiftBudget,
        currentZone: InMotionZoneEstimate?,
        nowEpochMillis: Long,
        minimumSamples: Int = ZonePerformanceIntelligenceEngine.MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE,
        maximumEvidenceAgeMillis: Long = ZonePerformanceIntelligenceEngine.DEFAULT_MAX_EVIDENCE_AGE_MILLIS,
    ): ShiftGoalForecast {
        if (nowEpochMillis <= 0L || minimumSamples <= 0 || maximumEvidenceAgeMillis <= 0L ||
            !shift.targetNetEgp.isFinite() || shift.targetNetEgp < 0.0 ||
            !shift.actualNetEgp.isFinite() ||
            !shift.remainingMinutes.isFinite() || shift.remainingMinutes < 0.0 ||
            !shift.remainingKilometers.isFinite() || shift.remainingKilometers < 0.0
        ) return invalid()

        val gap = (shift.targetNetEgp - shift.actualNetEgp).coerceAtLeast(0.0)
        if (gap <= 0.0) return ShiftGoalForecast(
            status = ShiftForecastStatus.GOAL_REACHED,
            goalGapEgp = 0.0,
            requiredNetPerHourEgp = 0.0,
            requiredNetPerKmEgp = 0.0,
            projectedAdditionalNetEgp = 0.0,
            capacityByTimeEgp = 0.0,
            capacityByDistanceEgp = 0.0,
            limitingConstraint = ShiftForecastConstraint.NONE,
            evidenceSource = currentZone?.evidenceSource,
            sampleCount = currentZone?.sampleCount ?: 0,
            reasonArabic = "تم تحقيق صافي هدف الوردية المسجل.",
        )

        if (shift.remainingMinutes <= 0.0 || shift.remainingKilometers <= 0.0) {
            return ShiftGoalForecast(
                status = ShiftForecastStatus.NO_CAPACITY,
                goalGapEgp = gap,
                requiredNetPerHourEgp = null,
                requiredNetPerKmEgp = null,
                projectedAdditionalNetEgp = 0.0,
                capacityByTimeEgp = 0.0,
                capacityByDistanceEgp = 0.0,
                limitingConstraint = if (shift.remainingMinutes <= 0.0 && shift.remainingKilometers <= 0.0) {
                    ShiftForecastConstraint.BOTH
                } else if (shift.remainingMinutes <= 0.0) {
                    ShiftForecastConstraint.TIME
                } else ShiftForecastConstraint.DISTANCE,
                evidenceSource = currentZone?.evidenceSource,
                sampleCount = currentZone?.sampleCount ?: 0,
                reasonArabic = "لا توجد سعة زمنية أو مسافية كافية لمواصلة الوردية.",
            )
        }

        val zone = currentZone ?: return needsEvidence(gap, null, 0)
        if (zone.zoneId.isBlank() || zone.sampleCount < minimumSamples ||
            !zone.realizedNetPerHourEgp.isFinite() || !zone.realizedNetPerKmEgp.isFinite() ||
            zone.observedAtEpochMillis <= 0L || zone.observedAtEpochMillis > nowEpochMillis ||
            nowEpochMillis - zone.observedAtEpochMillis > maximumEvidenceAgeMillis
        ) return needsEvidence(gap, zone.evidenceSource, zone.sampleCount)

        val requiredPerHour = gap / (shift.remainingMinutes / 60.0)
        val requiredPerKm = gap / shift.remainingKilometers
        val rawTimeCapacity = zone.realizedNetPerHourEgp * (shift.remainingMinutes / 60.0)
        val rawDistanceCapacity = zone.realizedNetPerKmEgp * shift.remainingKilometers
        if (!listOf(requiredPerHour, requiredPerKm, rawTimeCapacity, rawDistanceCapacity).all(Double::isFinite)) {
            return invalid()
        }

        // Positive forecasts are capped by the goal gap; negative realized rates
        // remain negative so a loss-making baseline is never hidden as zero.
        val timeCapacity = capAtGoal(rawTimeCapacity, gap)
        val distanceCapacity = capAtGoal(rawDistanceCapacity, gap)
        val projected = minOf(timeCapacity, distanceCapacity)
        if (!listOf(timeCapacity, distanceCapacity, projected).all(Double::isFinite)) return invalid()

        val constraint = when {
            rawTimeCapacity >= gap && rawDistanceCapacity >= gap -> ShiftForecastConstraint.NONE
            rawTimeCapacity < rawDistanceCapacity -> ShiftForecastConstraint.TIME
            rawDistanceCapacity < rawTimeCapacity -> ShiftForecastConstraint.DISTANCE
            else -> ShiftForecastConstraint.BOTH
        }
        val onTrack = projected >= gap
        return ShiftGoalForecast(
            status = if (onTrack) ShiftForecastStatus.ON_TRACK else ShiftForecastStatus.AT_RISK,
            goalGapEgp = gap,
            requiredNetPerHourEgp = requiredPerHour,
            requiredNetPerKmEgp = requiredPerKm,
            projectedAdditionalNetEgp = projected,
            capacityByTimeEgp = timeCapacity,
            capacityByDistanceEgp = distanceCapacity,
            limitingConstraint = constraint,
            evidenceSource = zone.evidenceSource,
            sampleCount = zone.sampleCount,
            reasonArabic = if (onTrack) {
                "وسيط أداء المنطقة الحالية يغطي فجوة الهدف ضمن قيدي الوقت والكيلومترات."
            } else {
                "الأداء التاريخي للمنطقة لا يغطي فجوة الهدف؛ القيد الأشد هو ${constraint.labelArabic()}."
            },
        )
    }

    private fun capAtGoal(value: Double, goalGap: Double): Double =
        if (value < 0.0) value else minOf(value, goalGap)

    private fun needsEvidence(
        gap: Double,
        source: ZonePerformanceEvidenceSource?,
        samples: Int,
    ) = ShiftGoalForecast(
        status = ShiftForecastStatus.NEEDS_EVIDENCE,
        goalGapEgp = gap,
        requiredNetPerHourEgp = null,
        requiredNetPerKmEgp = null,
        projectedAdditionalNetEgp = null,
        capacityByTimeEgp = null,
        capacityByDistanceEgp = null,
        limitingConstraint = ShiftForecastConstraint.NONE,
        evidenceSource = source,
        sampleCount = samples,
        reasonArabic = "لا توجد عينة أداء حديثة ومكتملة كافية لتوقع صافي الوردية.",
    )

    private fun invalid() = ShiftGoalForecast(
        status = ShiftForecastStatus.INVALID_INPUT,
        goalGapEgp = null,
        requiredNetPerHourEgp = null,
        requiredNetPerKmEgp = null,
        projectedAdditionalNetEgp = null,
        capacityByTimeEgp = null,
        capacityByDistanceEgp = null,
        limitingConstraint = ShiftForecastConstraint.NONE,
        evidenceSource = null,
        sampleCount = 0,
        reasonArabic = "بيانات هدف الوردية أو توقيتها غير صالحة؛ لم يتم إنتاج توقع.",
    )

    private fun ShiftForecastConstraint.labelArabic(): String = when (this) {
        ShiftForecastConstraint.TIME -> "الوقت"
        ShiftForecastConstraint.DISTANCE -> "الكيلومترات"
        ShiftForecastConstraint.BOTH -> "الوقت والكيلومترات"
        ShiftForecastConstraint.NONE -> "غير معروف"
    }
}
