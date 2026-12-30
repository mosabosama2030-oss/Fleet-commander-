package com.mosaabai.fleetcommander.shift

import kotlin.math.min

enum class ZoneRepositionStatus {
    RECOMMEND_MOVE,
    BELOW_REQUIRED_ADVANTAGE,
    NEEDS_ROUTE,
    STALE_ROUTE,
    INFEASIBLE,
    UNUSABLE_ZONE_EVIDENCE,
}

data class ZoneRepositionRouteInput(
    val zoneId: String,
    val travelDistanceKm: Double?,
    val travelDurationMinutes: Double?,
    val observedAtEpochMillis: Long?,
)

data class ZoneRepositionAssessment(
    val zoneId: String,
    val rank: Int,
    val status: ZoneRepositionStatus,
    val expectedNetAfterMoveEgp: Double?,
    val repositionCostEgp: Double?,
    val expectedAdvantageEgp: Double?,
    val requiredAdvantageEgp: Double?,
    val reason: String,
)

data class ZoneRepositionReport(
    val currentExpectedNetIfStayingEgp: Double?,
    val goalGapEgp: Double?,
    val recommendedZoneId: String?,
    val assessments: List<ZoneRepositionAssessment>,
    val blockingReason: String?,
)

/**
 * Deterministic multi-destination ranker built on one source-selected, non-pooled zone-evidence cohort.
 *
 * It requires:
 * - A usable, fresh current-zone estimate and fresh zone evidence for each destination.
 * - A route distance + duration observed recently for every destination.
 * - Valid remaining shift time/km and vehicle operating costs.
 *
 * The target estimate is capped by the remaining shift goal gap, time, and distance.
 * Reposition fuel, vehicle wear, and the driver's time opportunity cost are deducted.
 * This is a calculation engine only: it never requests a route or starts navigation.
 */
class ZoneRepositionRankingEngine(
    private val minimumSamples: Int = ZonePerformanceIntelligenceEngine.MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE,
    private val maximumZoneEvidenceAgeMillis: Long = ZonePerformanceIntelligenceEngine.DEFAULT_MAX_EVIDENCE_AGE_MILLIS,
    private val maximumRouteAgeMillis: Long = ZoneRouteFreshnessPolicy.MAX_ROUTE_AGE_MILLIS,
    private val minimumAdvantageEgp: Double = 20.0,
    private val minimumAdvantagePercent: Double = 10.0,
) {
    init {
        require(minimumSamples > 0) { "minimumSamples must be positive" }
        require(maximumZoneEvidenceAgeMillis > 0L) { "maximumZoneEvidenceAgeMillis must be positive" }
        require(maximumRouteAgeMillis > 0L) { "maximumRouteAgeMillis must be positive" }
        require(minimumAdvantageEgp.isFinite() && minimumAdvantageEgp >= 0.0)
        require(minimumAdvantagePercent.isFinite() && minimumAdvantagePercent >= 0.0)
    }

    fun rank(
        zoneReport: ZonePerformanceReport,
        currentZoneId: String?,
        destinations: List<ZoneRepositionRouteInput>,
        shift: InMotionShiftBudget,
        vehicle: InMotionVehicleCosts?,
        nowEpochMillis: Long,
    ): ZoneRepositionReport {
        if (nowEpochMillis < 0L) return blocked("وقت التقييم غير صالح.")
        if (!shift.targetNetEgp.isFinite() || shift.targetNetEgp < 0.0 ||
            !shift.actualNetEgp.isFinite() ||
            !shift.remainingMinutes.isFinite() || shift.remainingMinutes <= 0.0 ||
            !shift.remainingKilometers.isFinite() || shift.remainingKilometers <= 0.0
        ) return blocked("ميزانية الوردية غير صالحة أو لا توجد سعة زمنية/مسافية.")
        if (vehicle == null) return blocked("تكاليف السيارة غير متاحة.")
        val invalidFuel = if (vehicle.blendedFuelCostEgpPerKm != null) {
            !vehicle.blendedFuelCostEgpPerKm.isFinite() || vehicle.blendedFuelCostEgpPerKm !in 0.0..10_000.0
        } else {
            vehicle.fuelConsumptionLitersPer100Km == null ||
                !vehicle.fuelConsumptionLitersPer100Km.isFinite() ||
                vehicle.fuelConsumptionLitersPer100Km !in 1.0..50.0 ||
                vehicle.fuelPriceEgpPerLiter == null ||
                !vehicle.fuelPriceEgpPerLiter.isFinite() || vehicle.fuelPriceEgpPerLiter <= 0.0
        }
        if (invalidFuel ||
            !vehicle.maintenanceCostEgpPerKm.isFinite() || vehicle.maintenanceCostEgpPerKm < 0.0 ||
            !vehicle.timeValueEgpPerHour.isFinite() || vehicle.timeValueEgpPerHour < 0.0
        ) return blocked("تكاليف الوقود أو الصيانة أو الوقت غير صالحة.")
        if (currentZoneId.isNullOrBlank()) return blocked("المنطقة الحالية غير محددة.")
        val goalGap = (shift.targetNetEgp - shift.actualNetEgp).coerceAtLeast(0.0)
        if (goalGap <= 0.0) return blocked("تم تحقيق صافي هدف الوردية؛ لا توجد حاجة لإعادة التموضع.")

        val currentMetrics = zoneReport.zones.singleOrNull { it.zoneId == currentZoneId }
            ?: return blocked("لا توجد عينة أداء كافية للمنطقة الحالية.")
        val current = ZonePerformanceIntelligenceEngine.toLiveEstimate(
            metrics = currentMetrics,
            nowEpochMillis = nowEpochMillis,
            minimumSamples = minimumSamples,
            maximumAgeMillis = maximumZoneEvidenceAgeMillis,
        ) ?: return blocked("دليل أداء المنطقة الحالية قديم أو غير كافٍ أو غير ربحي.")

        val stayCapacityByTime = current.realizedNetPerHourEgp * shift.remainingMinutes / 60.0
        val stayCapacityByDistance = current.realizedNetPerKmEgp * shift.remainingKilometers
        val stayExpected = min(goalGap, min(stayCapacityByTime, stayCapacityByDistance))
        if (!stayExpected.isFinite()) return blocked("تعذر حساب صافي العائد المتوقع للبقاء.")

        val uniqueDestinations = destinations
            .filter { it.zoneId.isNotBlank() && it.zoneId != currentZoneId }
            .distinctBy { it.zoneId }
        val preliminary = uniqueDestinations.map { destination ->
            assessDestination(
                destination = destination,
                zoneReport = zoneReport,
                shift = shift,
                goalGap = goalGap,
                vehicle = vehicle,
                nowEpochMillis = nowEpochMillis,
                stayExpected = stayExpected,
            )
        }.sortedWith(
            compareByDescending<ZoneRepositionAssessment> {
                it.expectedAdvantageEgp ?: Double.NEGATIVE_INFINITY
            }.thenBy { it.zoneId }
        )
        val ranked = preliminary.mapIndexed { index, assessment ->
            assessment.copy(rank = index + 1)
        }
        val recommended = ranked.firstOrNull {
            it.status == ZoneRepositionStatus.RECOMMEND_MOVE
        }?.zoneId

        return ZoneRepositionReport(
            currentExpectedNetIfStayingEgp = stayExpected,
            goalGapEgp = goalGap,
            recommendedZoneId = recommended,
            assessments = ranked,
            blockingReason = null,
        )
    }

    private fun assessDestination(
        destination: ZoneRepositionRouteInput,
        zoneReport: ZonePerformanceReport,
        shift: InMotionShiftBudget,
        goalGap: Double,
        vehicle: InMotionVehicleCosts,
        nowEpochMillis: Long,
        stayExpected: Double,
    ): ZoneRepositionAssessment {
        val metrics = zoneReport.zones.singleOrNull { it.zoneId == destination.zoneId }
        val zone = ZonePerformanceIntelligenceEngine.toLiveEstimate(
            metrics = metrics,
            nowEpochMillis = nowEpochMillis,
            minimumSamples = minimumSamples,
            maximumAgeMillis = maximumZoneEvidenceAgeMillis,
        ) ?: return assessment(
            destination.zoneId,
            ZoneRepositionStatus.UNUSABLE_ZONE_EVIDENCE,
            "بيانات المنطقة البديلة قديمة أو أقل من الحد الأدنى للعينة.",
        )

        val distanceInput = destination.travelDistanceKm
        val durationInput = destination.travelDurationMinutes
        val routeFreshness = ZoneRouteFreshnessPolicy.evaluate(
            distanceKm = distanceInput,
            durationMinutes = durationInput,
            confirmedAtEpochMillis = destination.observedAtEpochMillis,
            nowEpochMillis = nowEpochMillis,
            maximumAgeMillis = maximumRouteAgeMillis,
        )
        when (routeFreshness.status) {
            ZoneRouteFreshnessStatus.MISSING -> return assessment(
                destination.zoneId,
                ZoneRepositionStatus.NEEDS_ROUTE,
                "مسافة وزمن طريق حديثان مطلوبان قبل المقارنة.",
            )
            ZoneRouteFreshnessStatus.FUTURE,
            ZoneRouteFreshnessStatus.STALE -> return assessment(
                destination.zoneId,
                ZoneRepositionStatus.STALE_ROUTE,
                "بيانات الطريق أقدم من حد الحداثة أو وقتها غير صالح؛ يلزم تحديثها.",
            )
            ZoneRouteFreshnessStatus.INVALID -> return assessment(
                destination.zoneId,
                ZoneRepositionStatus.INFEASIBLE,
                "مسافة أو زمن الطريق غير صالح.",
            )
            ZoneRouteFreshnessStatus.READY -> Unit
        }
        val distanceKm = requireNotNull(distanceInput)
        val durationMinutes = requireNotNull(durationInput)
        if (distanceKm >= shift.remainingKilometers ||
            durationMinutes >= shift.remainingMinutes
        ) return assessment(
            destination.zoneId,
            ZoneRepositionStatus.INFEASIBLE,
            "الانتقال يستهلك كل الوقت/الكيلومترات المتبقية.",
        )

        val operatingCosts = VehicleOperatingCostEngine.calculate(
            distanceKm = distanceKm,
            durationMinutes = durationMinutes,
            vehicle = vehicle,
        ) ?: return assessment(
            destination.zoneId,
            ZoneRepositionStatus.INFEASIBLE,
            "تجاوز حساب تكلفة الانتقال الحدود الرقمية الآمنة.",
        )
        val repositionCost = operatingCosts.totalCostEgp
        val availableMinutes = shift.remainingMinutes - durationMinutes
        val availableKilometers = shift.remainingKilometers - distanceKm
        val targetCapacityByTime = zone.realizedNetPerHourEgp * availableMinutes / 60.0
        val targetCapacityByDistance = zone.realizedNetPerKmEgp * availableKilometers
        val targetCapacity = min(goalGap, min(targetCapacityByTime, targetCapacityByDistance))
        val expectedAfterMove = targetCapacity - repositionCost
        val advantage = expectedAfterMove - stayExpected

        if (!listOf(
                operatingCosts.fuelCostEgp, operatingCosts.wearCostEgp,
                operatingCosts.timeCostEgp, repositionCost,
                targetCapacityByTime, targetCapacityByDistance, targetCapacity,
                expectedAfterMove, advantage,
            ).all { it.isFinite() }
        ) return assessment(
            destination.zoneId,
            ZoneRepositionStatus.INFEASIBLE,
            "تجاوزت إحدى نتائج الحساب الحدود الرقمية الآمنة.",
        )

        val requiredAdvantage = maxOf(
            minimumAdvantageEgp,
            stayExpected * minimumAdvantagePercent / 100.0,
        )
        val status = if (advantage >= requiredAdvantage) {
            ZoneRepositionStatus.RECOMMEND_MOVE
        } else {
            ZoneRepositionStatus.BELOW_REQUIRED_ADVANTAGE
        }
        return ZoneRepositionAssessment(
            zoneId = destination.zoneId,
            rank = 0,
            status = status,
            expectedNetAfterMoveEgp = expectedAfterMove,
            repositionCostEgp = repositionCost,
            expectedAdvantageEgp = advantage,
            requiredAdvantageEgp = requiredAdvantage,
            reason = if (status == ZoneRepositionStatus.RECOMMEND_MOVE)
                "صافي العائد المتوقع بعد خصم الانتقال يتجاوز حد التفوق المطلوب."
            else "ميزة الانتقال لا تتجاوز حد الأمان؛ البقاء أفضل حاليًا.",
        )
    }

    private fun assessment(
        zoneId: String,
        status: ZoneRepositionStatus,
        reason: String,
    ) = ZoneRepositionAssessment(
        zoneId = zoneId,
        rank = 0,
        status = status,
        expectedNetAfterMoveEgp = null,
        repositionCostEgp = null,
        expectedAdvantageEgp = null,
        requiredAdvantageEgp = null,
        reason = reason,
    )

    private fun blocked(reason: String) = ZoneRepositionReport(
        currentExpectedNetIfStayingEgp = null,
        goalGapEgp = null,
        recommendedZoneId = null,
        assessments = emptyList(),
        blockingReason = reason,
    )
}
