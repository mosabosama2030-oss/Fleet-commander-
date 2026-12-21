package com.mosaabai.fleetcommander.driving

enum class ShiftDistanceBudgetStatus {
    READY,
    NEEDS_INPUT,
    NEEDS_GAP_RECONCILIATION,
    INVALID,
}

data class ShiftDistanceBudgetAssessment(
    val status: ShiftDistanceBudgetStatus,
    val accountedDistanceKm: Double?,
    val remainingKilometers: Double?,
    val reasonArabic: String,
)

/**
 * A GPS distance gap makes the observed distance a lower bound, not a complete
 * odometer reading. Distance-constrained decisions remain blocked until the
 * driver enters the total missed kilometres from the vehicle trip meter.
 */
object ShiftDistanceBudgetPolicy {
    fun evaluate(
        maximumShiftKilometers: Double?,
        distanceBeforeTrackingKm: Double?,
        observedDistanceKm: Double,
        unobservedGapCount: Int,
        gpsGapDistanceCorrectionKm: Double?,
    ): ShiftDistanceBudgetAssessment {
        if (!observedDistanceKm.isFinite() || observedDistanceKm < 0.0 ||
            unobservedGapCount < 0 ||
            gpsGapDistanceCorrectionKm?.let { !it.isFinite() || it < 0.0 } == true ||
            maximumShiftKilometers?.let { !it.isFinite() || it <= 0.0 } == true ||
            distanceBeforeTrackingKm?.let { !it.isFinite() || it < 0.0 } == true
        ) return ShiftDistanceBudgetAssessment(
            ShiftDistanceBudgetStatus.INVALID,
            null,
            null,
            "بيانات مسافة الوردية غير صالحة؛ لم يتم حساب المتبقي.",
        )

        if (maximumShiftKilometers == null || distanceBeforeTrackingKm == null) {
            return ShiftDistanceBudgetAssessment(
                ShiftDistanceBudgetStatus.NEEDS_INPUT,
                null,
                null,
                "أدخل حد كيلومترات الوردية والمسافة السابقة لبدء GPS.",
            )
        }

        if (unobservedGapCount > 0 && gpsGapDistanceCorrectionKm == null) {
            return ShiftDistanceBudgetAssessment(
                ShiftDistanceBudgetStatus.NEEDS_GAP_RECONCILIATION,
                null,
                null,
                "انقطعت قراءات GPS خلال الوردية. أدخل مجموع الكيلومترات المقطوعة أثناء الانقطاعات من عداد الرحلة قبل استخدام ميزانية المسافة.",
            )
        }

        val accountedDistance = distanceBeforeTrackingKm +
            observedDistanceKm +
            (gpsGapDistanceCorrectionKm ?: 0.0)
        if (!accountedDistance.isFinite()) {
            return ShiftDistanceBudgetAssessment(
                ShiftDistanceBudgetStatus.INVALID,
                null,
                null,
                "تجاوز مجموع المسافة النطاق الحسابي؛ لم يتم إصدار ميزانية.",
            )
        }

        return ShiftDistanceBudgetAssessment(
            ShiftDistanceBudgetStatus.READY,
            accountedDistance,
            (maximumShiftKilometers - accountedDistance).coerceAtLeast(0.0),
            "ميزانية المسافة محدثة.",
        )
    }
}
