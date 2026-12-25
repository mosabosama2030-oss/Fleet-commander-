package com.mosaabai.fleetcommander.shift

enum class ShiftDataReadiness {
    BLOCKED,
    READY_FOR_DRIVER_REVIEW
}

/**
 * Coverage is a count of known, valid required inputs. It is not a probability
 * that the estimate, route, or platform notification is correct.
 */
data class ShiftDataQualityReport(
    val readiness: ShiftDataReadiness,
    val completenessPercent: Int,
    val requiredFieldCount: Int,
    val completeFieldCount: Int,
    val missingFields: List<String>,
    val invalidFields: List<String>,
    val caveats: List<String>,
)

object ShiftDataQualityAnalyzer {
    fun analyze(
        notification: NotificationRideOfferFacts,
        operations: ShiftOperationalFacts,
        card: ShiftDecisionCard,
    ): ShiftDataQualityReport {
        val required = linkedSetOf(
            "fareEgp",
            "fareBasis",
            "pickupDistanceKm",
            "tripDistanceKm",
            "emptyReturnDistanceKm",
            "pickupApproachDurationMinutes",
            "rideDurationMinutes",
            "emptyReturnDurationMinutes",
            "maintenanceCostEgpPerKm",
            "otherCostEgp",
            "minimumNetPerHourEgp",
            "minimumNetPerKmEgp",
        )
        if (operations.blendedFuelCostEgpPerKm.value != null ||
            operations.blendedFuelCostEgpPerKm.source != null
        ) {
            required += "blendedFuelCostEgpPerKm"
        } else {
            required += "fuelConsumptionLitersPer100Km"
            required += "fuelPriceEgpPerLiter"
        }
        required += "allocatedRentalCostEgp"
        if (operations.fareBasis.value == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
            required += "commissionPercent"
        }

        val missing = card.missingFields.filter { it in required }.distinct()
        val invalid = card.invalidFields.filter { it in required }.distinct()
        val incomplete = (missing + invalid).toSet()
        val completeCount = (required - incomplete).size
        val completeness = ((completeCount * 100.0) / required.size)
            .toInt()
            .coerceIn(0, 100)

        val readiness = if (
            card.recommendation == ShiftRecommendation.NEEDS_DATA ||
            card.recommendation == ShiftRecommendation.INVALID_INPUT ||
            missing.isNotEmpty() ||
            invalid.isNotEmpty()
        ) {
            ShiftDataReadiness.BLOCKED
        } else {
            ShiftDataReadiness.READY_FOR_DRIVER_REVIEW
        }

        val caveats = buildList {
            if (operations.fareManualOverrideEgp.value != null) {
                add("السعر المستخدم تم إدخاله يدويًا بدلًا من الاعتماد على السعر المستخرج من الإشعار.")
            } else if (notification.fareEgp.value == null) {
                add("لم يتم تأكيد سعر بالجنيه المصري من الإشعار.")
            }

            if (notification.singleDistanceKm.value != null &&
                notification.distanceMeaning.value == OfferDistanceMeaning.UNKNOWN &&
                (operations.pickupDistanceManualKm.value == null ||
                    operations.tripDistanceManualKm.value == null)
            ) {
                add("الإشعار يحتوي على مسافة غير محدد معناها؛ لا تُعامل تلقائيًا كمسافة وصول أو رحلة.")
            } else if (notification.singleDistanceKm.value == null &&
                (operations.pickupDistanceManualKm.value == null ||
                    operations.tripDistanceManualKm.value == null)
            ) {
                add("مسافتا الوصول والرحلة تحتاجان إلى إدخال أو تأكيد يدوي.")
            }

            val rideDurationIsManual =
                notification.estimatedDurationMinutes.value == null &&
                    operations.durationManualMinutes.value != null
            if (rideDurationIsManual) {
                add("زمن الرحلة بالراكب مدخل يدويًا؛ محلل الإشعارات الحالي لا يستخرج مدة مؤكدة.")
            }

            if (operations.emptyReturnDistanceKm.value != null) {
                add("مسافة الرجوع الفارغ افتراض تشغيلي أدخله السائق وليست مسار عودة محسوبًا من خريطة.")
            }
            if (operations.pickupApproachDurationMinutes.value != null) {
                add("زمن الوصول للاستلام مدخل يدويًا أو من مصدر مسار؛ تحقق من ملاءمته للوقت الفعلي.")
            }
            if (operations.emptyReturnDurationMinutes.value != null) {
                add("زمن الرجوع الفارغ تقدير يدوي؛ لا يوجد حاليًا محرك مسارات يؤكد زمن العودة.")
            }
            if (operations.allocatedRentalCostEgp.source == ShiftInputSource.VEHICLE_PROFILE) {
                add("حصة الإيجار موزعة زمنيًا على دورة العرض؛ وقت البحث والانتظار خارج زمن العرض يظل ضمن تكلفة الوردية ويجب تسويته مرة واحدة.")
            }

            add("نسبة الاكتمال تقيس توفر المدخلات المطلوبة فقط؛ لا تمثل احتمال صحة السعر أو دقة الإشعار أو ضمان الربح.")
            add("يجب مراجعة العرض ومقارنته بما يظهر فعليًا في تطبيق السائق قبل اتخاذ القرار.")
        }.distinct()

        return ShiftDataQualityReport(
            readiness = readiness,
            completenessPercent = completeness,
            requiredFieldCount = required.size,
            completeFieldCount = completeCount,
            missingFields = missing,
            invalidFields = invalid,
            caveats = caveats,
        )
    }
}
