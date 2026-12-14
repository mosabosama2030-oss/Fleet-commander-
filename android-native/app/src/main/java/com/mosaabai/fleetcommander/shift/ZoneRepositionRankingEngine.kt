package com.mosaabai.fleetcommander.shift

import kotlin.math.min

enum class ZoneRepositionAssessmentStatus {
    RECOMMEND_MOVE, BELOW_REQUIRED_ADVANTAGE, NEEDS_ROUTE, INFEASIBLE, UNUSABLE_EVIDENCE
}

data class ZoneRepositionRouteCandidate(
    val estimate: InMotionZoneEstimate,
    val travelKm: Double?,
    val travelMinutes: Double?,
)

data class ZoneRepositionAssessment(
    val zoneId: String,
    val rank: Int,
    val status: ZoneRepositionAssessmentStatus,
    val expectedNetAfterMoveEgp: Double?,
    val repositionCostEgp: Double?,
    val expectedAdvantageEgp: Double?,
    val requiredAdvantageEgp: Double?,
    val reason: String,
)

data class ZoneRepositionRankingReport(
    val currentExpectedNetIfStayingEgp: Double?,
    val recommendedZoneId: String?,
    val assessments: List<ZoneRepositionAssessment>,
    val blockingReason: String?,
)

/** Ranks several targets after deducting fuel, wear, and driver-time opportunity cost. */
class ZoneRepositionRankingEngine(
    private val maximumEvidenceAgeMillis: Long = 15L * 60L * 1000L,
    private val minimumSamples: Int = 5,
    private val minimumAdvantageEgp: Double = 20.0,
    private val minimumAdvantagePercent: Double = 10.0,
) {
    init {
        require(maximumEvidenceAgeMillis > 0L)
        require(minimumSamples > 0)
        require(minimumAdvantageEgp.isFinite() && minimumAdvantageEgp >= 0.0)
        require(minimumAdvantagePercent.isFinite() && minimumAdvantagePercent >= 0.0)
    }

    fun rank(
        currentZone: InMotionZoneEstimate?,
        alternatives: List<ZoneRepositionRouteCandidate>,
        shift: InMotionShiftBudget,
        vehicle: InMotionVehicleCosts?,
        nowEpochMillis: Long,
    ): ZoneRepositionRankingReport {
        val validShift = nowEpochMillis >= 0L &&
            shift.targetNetEgp.isFinite() && shift.targetNetEgp >= 0.0 &&
            shift.actualNetEgp.isFinite() &&
            shift.remainingMinutes.isFinite() && shift.remainingMinutes > 0.0 &&
            shift.remainingKilometers.isFinite() && shift.remainingKilometers > 0.0
        if (!validShift) return blocked("ميزانية الوردية غير صالحة أو لا توجد سعة زمنية/مسافية.")
        if (vehicle == null) return blocked("تكاليف السيارة غير متاحة.")
        if (!vehicle.fuelConsumptionLitersPer100Km.isFinite() ||
            vehicle.fuelConsumptionLitersPer100Km !in 1.0..50.0 ||
            !vehicle.fuelPriceEgpPerLiter.isFinite() || vehicle.fuelPriceEgpPerLiter <= 0.0 ||
            !vehicle.maintenanceCostEgpPerKm.isFinite() || vehicle.maintenanceCostEgpPerKm < 0.0 ||
            !vehicle.timeValueEgpPerHour.isFinite() || vehicle.timeValueEgpPerHour < 0.0
        ) return blocked("تكاليف الوقود أو الصيانة أو الوقت غير صالحة.")
        val current = currentZone ?: return blocked("لا يوجد دليل حديث على أداء المنطقة الحالية.")
        if (!isUsable(current, nowEpochMillis)) {
            return blocked("دليل المنطقة الحالية قديم أو أقل من الحد الأدنى للعينة.")
        }

        val stayExpected = min(
            current.realizedNetPerHourEgp * shift.remainingMinutes / 60.0,
            current.realizedNetPerKmEgp * shift.remainingKilometers,
        )
        if (!stayExpected.isFinite()) return blocked("تعذر حساب العائد المتوقع للمنطقة الحالية.")

        val preliminary = alternatives
            .distinctBy { it.estimate.zoneId }
            .filter { it.estimate.zoneId != current.zoneId }
            .map { assess(it, shift, vehicle, nowEpochMillis, stayExpected) }
            .sortedWith(
                compareByDescending<ZoneRepositionAssessment> {
                    it.expectedAdvantageEgp ?: Double.NEGATIVE_INFINITY
                }.thenBy { it.zoneId }
            )
        val ranked = preliminary.mapIndexed { index, item -> item.copy(rank = index + 1) }
        val recommended = ranked.firstOrNull {
            it.status == ZoneRepositionAssessmentStatus.RECOMMEND_MOVE
        }?.zoneId

        return ZoneRepositionRankingReport(
            currentExpectedNetIfStayingEgp = stayExpected,
            recommendedZoneId = recommended,
            assessments = ranked,
            blockingReason = null,
        )
    }

    private fun assess(
        candidate: ZoneRepositionRouteCandidate,
        shift: InMotionShiftBudget,
        vehicle: InMotionVehicleCosts,
        now: Long,
        stayExpected: Double,
    ): ZoneRepositionAssessment {
        val zone = candidate.estimate
        if (!isUsable(zone, now)) return assessment(
            zone.zoneId, ZoneRepositionAssessmentStatus.UNUSABLE_EVIDENCE,
            "بيانات المنطقة البديلة قديمة أو غير كافية.",
        )
        val km = candidate.travelKm
        val minutes = candidate.travelMinutes
        if (km == null || minutes == null) return assessment(
            zone.zoneId, ZoneRepositionAssessmentStatus.NEEDS_ROUTE,
            "مسافة وزمن الانتقال مطلوبان قبل المقارنة.",
        )
        if (!km.isFinite() || km < 0.0 || !minutes.isFinite() || minutes < 0.0 ||
            km >= shift.remainingKilometers || minutes >= shift.remainingMinutes
        ) return assessment(
            zone.zoneId, ZoneRepositionAssessmentStatus.INFEASIBLE,
            "الانتقال غير صالح أو يستهلك كل الوقت/الكيلومترات المتبقية.",
        )

        val fuelCost = km * vehicle.fuelConsumptionLitersPer100Km / 100.0 *
            vehicle.fuelPriceEgpPerLiter
        val wearCost = km * vehicle.maintenanceCostEgpPerKm
        val timeCost = minutes / 60.0 * vehicle.timeValueEgpPerHour
        val repositionCost = fuelCost + wearCost + timeCost
        val availableMinutes = shift.remainingMinutes - minutes
        val availableKm = shift.remainingKilometers - km
        val targetCapacity = min(
            zone.realizedNetPerHourEgp * availableMinutes / 60.0,
            zone.realizedNetPerKmEgp * availableKm,
        )
        val expectedAfterMove = targetCapacity - repositionCost
        val advantage = expectedAfterMove - stayExpected
        if (!listOf(
                fuelCost, wearCost, timeCost, repositionCost, targetCapacity, expectedAfterMove, advantage
            ).all { it.isFinite() }
        ) return assessment(
            zone.zoneId, ZoneRepositionAssessmentStatus.INFEASIBLE,
            "تجاوزت إحدى نتائج الحساب الحدود الرقمية الآمنة.",
        )

        val required = maxOf(
            minimumAdvantageEgp,
            maxOf(0.0, stayExpected) * minimumAdvantagePercent / 100.0,
        )
        val status = if (advantage >= required) {
            ZoneRepositionAssessmentStatus.RECOMMEND_MOVE
        } else {
            ZoneRepositionAssessmentStatus.BELOW_REQUIRED_ADVANTAGE
        }
        return ZoneRepositionAssessment(
            zoneId = zone.zoneId,
            rank = 0,
            status = status,
            expectedNetAfterMoveEgp = expectedAfterMove,
            repositionCostEgp = repositionCost,
            expectedAdvantageEgp = advantage,
            requiredAdvantageEgp = required,
            reason = if (status == ZoneRepositionAssessmentStatus.RECOMMEND_MOVE)
                "صافي العائد بعد خصم تكلفة الانتقال يتجاوز حد التفوق المطلوب."
            else "ميزة الانتقال لا تتجاوز حد الأمان؛ البقاء أفضل حاليًا.",
        )
    }

    private fun isUsable(zone: InMotionZoneEstimate, now: Long): Boolean =
        zone.zoneId.isNotBlank() &&
            zone.realizedNetPerHourEgp.isFinite() && zone.realizedNetPerHourEgp >= 0.0 &&
            zone.realizedNetPerKmEgp.isFinite() && zone.realizedNetPerKmEgp >= 0.0 &&
            zone.sampleCount >= minimumSamples &&
            now >= zone.observedAtEpochMillis &&
            now - zone.observedAtEpochMillis <= maximumEvidenceAgeMillis

    private fun assessment(
        zoneId: String,
        status: ZoneRepositionAssessmentStatus,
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

    private fun blocked(reason: String) = ZoneRepositionRankingReport(
        currentExpectedNetIfStayingEgp = null,
        recommendedZoneId = null,
        assessments = emptyList(),
        blockingReason = reason,
    )
}
