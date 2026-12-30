package com.mosaabai.fleetcommander.driving

enum class EmptySearchCostStatus {
    READY,
    PARTIAL_DUE_TO_GPS_GAPS,
    NEEDS_VEHICLE_PROFILE,
    INVALID,
}

data class EmptySearchCostEstimate(
    val status: EmptySearchCostStatus,
    val observedDistanceKm: Double,
    val fuelLiters: Double?,
    val fuelCostEgp: Double?,
    val wearCostEgp: Double?,
    val knownCostSubtotalEgp: Double?,
    val reasonArabic: String,
)

/**
 * Estimates only fuel and maintenance wear for GPS-observed empty-search movement.
 * It deliberately excludes driver-time opportunity cost and never fills distance
 * lost during GPS gaps. A partial result is a lower bound, not a complete shift cost.
 */
object EmptySearchCostEngine {
    fun evaluate(
        observedEmptySearchDistanceKm: Double,
        fuelConsumptionLitersPer100Km: Double?,
        fuelPriceEgpPerLiter: Double?,
        maintenanceCostEgpPerKm: Double?,
        unobservedGapCount: Int,
        blendedFuelCostEgpPerKm: Double? = null,
    ): EmptySearchCostEstimate {
        if (!observedEmptySearchDistanceKm.isFinite() || observedEmptySearchDistanceKm < 0.0 ||
            unobservedGapCount < 0 ||
            if (blendedFuelCostEgpPerKm == null) {
                fuelConsumptionLitersPer100Km?.let { !it.isFinite() || it !in 1.0..50.0 } == true ||
                    fuelPriceEgpPerLiter?.let { !it.isFinite() || it <= 0.0 } == true
            } else {
                !blendedFuelCostEgpPerKm.isFinite() || blendedFuelCostEgpPerKm !in 0.0..10_000.0
            } ||
            maintenanceCostEgpPerKm?.let { !it.isFinite() || it < 0.0 } == true
        ) return EmptySearchCostEstimate(
            EmptySearchCostStatus.INVALID,
            observedEmptySearchDistanceKm.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
            null, null, null, null,
            "تعذر حساب تكلفة البحث؛ راجع المسافة أو بيانات التكلفة.",
        )

        if ((blendedFuelCostEgpPerKm == null &&
                (fuelConsumptionLitersPer100Km == null || fuelPriceEgpPerLiter == null)) ||
            maintenanceCostEgpPerKm == null
        ) return EmptySearchCostEstimate(
            EmptySearchCostStatus.NEEDS_VEHICLE_PROFILE,
            observedEmptySearchDistanceKm,
            null, null, null, null,
            if (blendedFuelCostEgpPerKm == null) "أكمل استهلاك الوقود وسعر اللتر وتكلفة الصيانة لكل كيلومتر."
            else "أكمل تكلفة الوقود المجمعة وتكلفة الصيانة لكل كيلومتر.",
        )

        val liters = if (blendedFuelCostEgpPerKm == null) {
            observedEmptySearchDistanceKm * requireNotNull(fuelConsumptionLitersPer100Km) / 100.0
        } else null
        val fuelCost = blendedFuelCostEgpPerKm?.let { observedEmptySearchDistanceKm * it }
            ?: (requireNotNull(liters) * requireNotNull(fuelPriceEgpPerLiter))
        val wearCost = observedEmptySearchDistanceKm * requireNotNull(maintenanceCostEgpPerKm)
        val total = fuelCost + wearCost
        if (!listOfNotNull(liters, fuelCost, wearCost, total).all(Double::isFinite)) {
            return EmptySearchCostEstimate(
                EmptySearchCostStatus.INVALID,
                observedEmptySearchDistanceKm,
                null, null, null, null,
                "تجاوز حساب تكلفة البحث النطاق الرقمي؛ لم أعرض قيمة تقديرية.",
            )
        }

        val partial = unobservedGapCount > 0
        return EmptySearchCostEstimate(
            if (partial) EmptySearchCostStatus.PARTIAL_DUE_TO_GPS_GAPS else EmptySearchCostStatus.READY,
            observedEmptySearchDistanceKm,
            liters,
            fuelCost,
            wearCost,
            total,
            if (partial) {
                "هذا حد أدنى للمسافة المرصودة فقط؛ توجد انقطاعات GPS لم تُحتسب."
            } else {
                "تكلفة الوقود والصيانة للمسافة المرصودة أثناء البحث الفارغ؛ لا تشمل قيمة وقتك."
            },
        )
    }
}
