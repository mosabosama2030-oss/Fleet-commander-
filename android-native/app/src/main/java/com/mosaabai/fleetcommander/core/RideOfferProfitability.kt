package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideProvider
import kotlin.math.round

/**
 * Driver-entered operating assumptions. Null means the value has not been configured;
 * zero is an explicit value and is not silently substituted for missing costs.
 */
data class DriverCostProfile(
    val fuelPriceEgpPerLiter: Double? = null,
    val fuelEfficiencyKmPerLiter: Double? = null,
    val uberPlatformFeePercent: Double? = null,
    val didiPlatformFeePercent: Double? = null,
    val vehicleReserveEgpPerKm: Double? = null,
    val averageSpeedKmh: Double? = null,
    val additionalWaitBufferMinutes: Double? = null,
    val otherTripCostEgp: Double? = null,
    val targetNetEgpPerHour: Double? = null,
)

enum class FareAmountBasis {
    UNCONFIRMED,
    GROSS_BEFORE_PLATFORM_FEE,
    DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
}

enum class RideOfferDecision {
    INSUFFICIENT_DATA,
    NEGATIVE_NET,
    BELOW_TARGET,
    MEETS_TARGET_FOR_REVIEW,
}

data class RideOfferEvaluation(
    val decision: RideOfferDecision,
    val fareAmountBasis: FareAmountBasis = FareAmountBasis.UNCONFIRMED,
    val missingInputs: List<String> = emptyList(),
    val fareAmountEgp: Double? = null,
    val pickupDistanceKm: Double? = null,
    val tripDistanceKm: Double? = null,
    val platformFeeEgp: Double? = null,
    val fuelCostEgp: Double? = null,
    val vehicleReserveEgp: Double? = null,
    val otherTripCostEgp: Double? = null,
    val totalOperatingCostEgp: Double? = null,
    val totalDistanceKm: Double? = null,
    val repositionDistanceKm: Double? = null,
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
        fareAmountBasis: FareAmountBasis = FareAmountBasis.UNCONFIRMED,
        emptyRepositionDistanceKm: Double? = null,
    ): RideOfferEvaluation {
        val missing = mutableListOf<String>()

        val fare = event.fareAmount.validPositive("أجرة الرحلة", missing)
        if (event.currency != "EGP") missing += "تأكيد أن الأجرة بالجنيه المصري (EGP)"
        if (fareAmountBasis == FareAmountBasis.UNCONFIRMED) {
            missing += "حدد طبيعة المبلغ: إجمالي قبل خصم المنصة أم مستحق السائق بعد الخصم"
        }

        val fuelPrice = profile.fuelPriceEgpPerLiter.validPositive("سعر الوقود جنيه/لتر", missing)
        val efficiency = profile.fuelEfficiencyKmPerLiter.validPositive("كفاءة السيارة كم/لتر", missing)
        val commission = when (fareAmountBasis) {
            FareAmountBasis.UNCONFIRMED -> null
            FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE -> when (event.provider) {
                RideProvider.UBER -> profile.uberPlatformFeePercent.validRange(
                    label = "نسبة خصم Uber 0–100%",
                    min = 0.0,
                    max = 100.0,
                    missing = missing,
                )
                RideProvider.DIDI -> profile.didiPlatformFeePercent.validRange(
                    label = "نسبة خصم DiDi 0–100%",
                    min = 0.0,
                    max = 100.0,
                    missing = missing,
                )
            }
            FareAmountBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE -> 0.0
        }
        val reserve = profile.vehicleReserveEgpPerKm.validRange(
            label = "احتياطي صيانة/استهلاك جنيه/كم",
            min = 0.0,
            max = 500.0,
            missing = missing,
        )
        val averageSpeed = profile.averageSpeedKmh.validRange(
            label = "متوسط السرعة كم/ساعة",
            min = 1.0,
            max = 120.0,
            missing = missing,
        )
        val waitBuffer = profile.additionalWaitBufferMinutes.validRange(
            label = "الانتظار/التوقف الإضافي بالدقائق",
            min = 0.0,
            max = 240.0,
            missing = missing,
        )
        val otherCost = profile.otherTripCostEgp.validRange(
            label = "مصروفات الرحلة الإضافية بالجنيه",
            min = 0.0,
            max = 10_000.0,
            missing = missing,
        )
        val target = profile.targetNetEgpPerHour.validPositive("هدف صافي الربح جنيه/ساعة", missing)

        val pickup = pickupDistanceKm.validRange(
            label = "مسافة الوصول للراكب كم",
            min = 0.0,
            max = 250.0,
            missing = missing,
        )
        val trip = tripDistanceKm.validRange(
            label = "مسافة الرحلة مع الراكب كم",
            min = 0.01,
            max = 300.0,
            missing = missing,
        )
        val reposition = emptyRepositionDistanceKm.validRange(
            label = "مسافة التحرك الفارغ بعد التوصيل كم (اكتب 0 صراحةً إن لم تحتسبها)",
            min = 0.0,
            max = 250.0,
            missing = missing,
        )

        val totalDistance = if (pickup != null && trip != null && reposition != null) {
            pickup + trip + reposition
        } else null
        if (totalDistance != null && (!totalDistance.isFinite() || totalDistance > 400.0)) {
            missing += "إجمالي مسافة لا يتجاوز 400 كم"
        }

        if (missing.isNotEmpty() || fare == null || fuelPrice == null || efficiency == null ||
            commission == null || reserve == null || averageSpeed == null || waitBuffer == null ||
            otherCost == null || target == null || pickup == null || trip == null || totalDistance == null || reposition == null
        ) {
            return RideOfferEvaluation(
                decision = RideOfferDecision.INSUFFICIENT_DATA,
                fareAmountBasis = fareAmountBasis,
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
                fareAmountBasis = fareAmountBasis,
                missingInputs = listOf("زمن تقديري صالح للرحلة"),
                targetNetEgpPerHour = target,
            )
        }

        val net = fare - platformFeeCost - fuelCost - reserveCost - otherCost
        val netPerHour = net * 60.0 / durationMinutes
        if (!net.isFinite() || !netPerHour.isFinite()) {
            return RideOfferEvaluation(
                decision = RideOfferDecision.INSUFFICIENT_DATA,
                fareAmountBasis = fareAmountBasis,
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
            fareAmountBasis = fareAmountBasis,
            fareAmountEgp = fare.round2(),
            pickupDistanceKm = pickup.round2(),
            tripDistanceKm = trip.round2(),
            platformFeeEgp = platformFeeCost.round2(),
            fuelCostEgp = fuelCost.round2(),
            vehicleReserveEgp = reserveCost.round2(),
            otherTripCostEgp = otherCost.round2(),
            totalOperatingCostEgp = (platformFeeCost + fuelCost + reserveCost + otherCost).round2(),
            totalDistanceKm = totalDistance.round2(),
            repositionDistanceKm = reposition.round2(),
            estimatedDurationMinutes = durationMinutes.round2(),
            estimatedNetEgp = net.round2(),
            estimatedNetPerHourEgp = netPerHour.round2(),
            targetNetEgpPerHour = target.round2(),
        )
    }

    private fun Double?.validPositive(label: String, missing: MutableList<String>): Double? {
        val value = this
        if (value == null || !value.isFinite() || value <= 0.0) {
            missing += label
            return null
        }
        return value
    }

    private fun Double?.validRange(
        label: String,
        min: Double,
        max: Double,
        missing: MutableList<String>,
    ): Double? {
        val value = this
        if (value == null || !value.isFinite() || value < min || value > max) {
            missing += label
            return null
        }
        return value
    }

    private fun Double.round2(): Double = round(this * 100.0) / 100.0
}
