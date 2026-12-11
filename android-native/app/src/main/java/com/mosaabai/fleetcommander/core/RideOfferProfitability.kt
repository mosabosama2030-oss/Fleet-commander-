package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import kotlin.math.round

/**
 * Driver-entered operating assumptions. Null means the value has not been configured;
 * zero is an explicit value and is not silently substituted for missing costs.
 */
data class DriverCostProfile(
    val fuelPriceEgpPerLiter: Double? = null,
    val fuelEfficiencyKmPerLiter: Double? = null,
    val platformFeePercent: Double? = null,
    val vehicleReserveEgpPerKm: Double? = null,
    val averageSpeedKmh: Double? = null,
    val pickupAndWaitBufferMinutes: Double? = null,
    val otherTripCostEgp: Double? = null,
    val targetNetEgpPerHour: Double? = null,
)

enum class RideOfferDecision {
    INSUFFICIENT_DATA,
    NEGATIVE_NET,
    BELOW_TARGET,
    MEETS_TARGET_FOR_REVIEW,
}

data class RideOfferEvaluation(
    val decision: RideOfferDecision,
    val missingInputs: List<String> = emptyList(),
    val grossFareEgp: Double? = null,
    val platformFeeEgp: Double? = null,
    val fuelCostEgp: Double? = null,
    val vehicleReserveEgp: Double? = null,
    val otherTripCostEgp: Double? = null,
    val totalDistanceKm: Double? = null,
    val estimatedDurationMinutes: Double? = null,
    val estimatedNetEgp: Double? = null,
    val estimatedNetPerHourEgp: Double? = null,
    val targetNetEgpPerHour: Double? = null,
) {
    val isCalculated: Boolean
        get() = decision != RideOfferDecision.INSUFFICIENT_DATA
}

/**
 * Transparent estimate only. It does not accept/reject an offer and does not infer
 * missing distances, commission, vehicle costs, traffic, tolls, or real trip time.
 */
object RideOfferProfitabilityPolicy {
    fun evaluate(
        event: RideOfferEvent,
        profile: DriverCostProfile,
        pickupDistanceKm: Double?,
        tripDistanceKm: Double?,
    ): RideOfferEvaluation {
        val missing = mutableListOf<String>()

        val fare = event.fareAmount.validPositive("أجرة الرحلة")
        if (event.currency != "EGP") missing += "تأكيد أن الأجرة بالجنيه المصري (EGP)"

        val fuelPrice = profile.fuelPriceEgpPerLiter.validPositive("سعر الوقود جنيه/لتر")
        val efficiency = profile.fuelEfficiencyKmPerLiter.validPositive("كفاءة السيارة كم/لتر")
        val commission = profile.platformFeePercent.validRange(
            label = "نسبة خصم المنصة 0–100%",
            min = 0.0,
            max = 100.0,
        )
        val reserve = profile.vehicleReserveEgpPerKm.validNonNegative("احتياطي صيانة/استهلاك جنيه/كم")
        val averageSpeed = profile.averageSpeedKmh.validRange(
            label = "متوسط السرعة كم/ساعة",
            min = 1.0,
            max = 120.0,
        )
        val waitBuffer = profile.pickupAndWaitBufferMinutes.validRange(
            label = "زمن الوصول والانتظار بالدقائق",
            min = 0.0,
            max = 240.0,
        )
        val otherCost = profile.otherTripCostEgp.validRange(
            label = "مصروفات الرحلة الإضافية بالجنيه",
            min = 0.0,
            max = 10_000.0,
        )
        val target = profile.targetNetEgpPerHour.validPositive("هدف صافي الربح جنيه/ساعة")

        val pickup = pickupDistanceKm.validRange(
            label = "مسافة الوصول للراكب كم",
            min = 0.0,
            max = 250.0,
        )
        val trip = tripDistanceKm.validRange(
            label = "مسافة الرحلة مع الراكب كم",
            min = 0.01,
            max = 300.0,
        )

        val totalDistance = if (pickup != null && trip != null) pickup + trip else null
        if (totalDistance != null && (!totalDistance.isFinite() || totalDistance > 400.0)) {
            missing += "إجمالي مسافة لا يتجاوز 400 كم"
        }

        if (missing.isNotEmpty() || fare == null || fuelPrice == null || efficiency == null ||
            commission == null || reserve == null || averageSpeed == null || waitBuffer == null ||
            otherCost == null || target == null || totalDistance == null
        ) {
            return RideOfferEvaluation(
                decision = RideOfferDecision.INSUFFICIENT_DATA,
                missingInputs = missing.distinct(),
                targetNetEgpPerHour = target,
            )
        }

        val platformFeeCost = fare * commission / 100.0
        val fuelCost = (totalDistance / efficiency) * fuelPrice
        val reserveCost = totalDistance * reserve
        val durationMinutes = (totalDistance / averageSpeed) * 60.0 + waitBuffer
        if (!durationMinutes.isFinite() || durationMinutes <= 0.0) {
            return RideOfferEvaluation(
                decision = RideOfferDecision.INSUFFICIENT_DATA,
                missingInputs = listOf("زمن تقديري صالح للرحلة"),
                targetNetEgpPerHour = target,
            )
        }

        val net = fare - platformFeeCost - fuelCost - reserveCost - otherCost
        val netPerHour = net * 60.0 / durationMinutes
        if (!net.isFinite() || !netPerHour.isFinite()) {
            return RideOfferEvaluation(
                decision = RideOfferDecision.INSUFFICIENT_DATA,
                missingInputs = listOf("مدخلات حسابية ضمن الحدود"),
                targetNetEgpPerHour = target,
            )
        }

        val decision = when {
            net <= 0.0 -> RideOfferDecision.NEGATIVE_NET
            netPerHour < target -> RideOfferDecision.BELOW_TARGET
            else -> RideOfferDecision.MEETS_TARGET_FOR_REVIEW
        }

        return RideOfferEvaluation(
            decision = decision,
            grossFareEgp = fare.round2(),
            platformFeeEgp = platformFeeCost.round2(),
            fuelCostEgp = fuelCost.round2(),
            vehicleReserveEgp = reserveCost.round2(),
            otherTripCostEgp = otherCost.round2(),
            totalDistanceKm = totalDistance.round2(),
            estimatedDurationMinutes = durationMinutes.round2(),
            estimatedNetEgp = net.round2(),
            estimatedNetPerHourEgp = netPerHour.round2(),
            targetNetEgpPerHour = target.round2(),
        )
    }

    private fun Double?.validPositive(label: String): Double? {
        val value = this
        if (value == null || !value.isFinite() || value <= 0.0) {
            return null.also { /* missing is recorded by the caller below */ }
        }
        return value
    }

    private fun Double?.validNonNegative(label: String): Double? {
        val value = this
        return value?.takeIf { it.isFinite() && it >= 0.0 }
    }

    private fun Double?.validRange(label: String, min: Double, max: Double): Double? {
        val value = this
        return value?.takeIf { it.isFinite() && it >= min && it <= max }
    }

    private fun Double.round2(): Double = round(this * 100.0) / 100.0
}
