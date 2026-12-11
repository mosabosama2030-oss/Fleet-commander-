package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideOfferOutcome
import com.mosaabai.fleetcommander.notifications.RideOfferOutcomeStatus
import kotlin.math.round

data class RideOutcomeEvaluation(
    val actualFuelCostEgp: Double? = null,
    val actualVehicleReserveEgp: Double? = null,
    val actualOperatingNetEgp: Double? = null,
    val actualNetPerHourEgp: Double? = null,
    /** Actual minus estimate; positive means the actual result exceeded the estimate. */
    val netVarianceEgp: Double? = null,
    val hourlyVarianceEgp: Double? = null,
    val missingInputs: List<String> = emptyList(),
) {
    val isCalculated: Boolean
        get() = actualOperatingNetEgp != null && actualNetPerHourEgp != null
}

/**
 * Validates manual outcome records and computes an operating result using the
 * the fuel/efficiency/wear assumptions snapshotted with that record. Payout
 * is entered AFTER platform deductions, so no platform fee is subtracted here.
 */
object RideOfferOutcomePolicy {
    fun validate(outcome: RideOfferOutcome) {
        require(outcome.offerId.isNotBlank() && outcome.offerId.length <= 128) {
            "Offer ID is invalid"
        }
        require(outcome.offerReceivedAtEpochMillis >= 0L) {
            "Offer received time cannot be negative"
        }
        require(outcome.recordedAtEpochMillis >= outcome.offerReceivedAtEpochMillis) {
            "Outcome cannot be recorded before the offer was received"
        }

        listOf(
            outcome.estimatedNetEgp,
            outcome.estimatedNetPerHourEgp,
        ).filterNotNull().forEach { value ->
            require(value.isFinite() && value in -1_000_000_000.0..1_000_000_000.0) {
                "Estimated values must be finite and bounded"
            }
        }

        requireOptionalInRange(outcome.fuelPriceEgpPerLiterSnapshot, 0.01, 1_000.0, "Fuel price snapshot")
        requireOptionalInRange(outcome.fuelEfficiencyKmPerLiterSnapshot, 0.1, 100.0, "Fuel efficiency snapshot")
        requireOptionalInRange(outcome.vehicleReserveEgpPerKmSnapshot, 0.0, 500.0, "Vehicle reserve snapshot")

        if (outcome.status == RideOfferOutcomeStatus.COMPLETED) {
            requireInRange(outcome.actualDriverPayoutEgp, 0.0, 100_000.0, "Actual payout")
            requireInRange(outcome.actualTotalDistanceKm, 0.01, 600.0, "Actual distance")
            requireInRange(outcome.actualDurationMinutes, 0.1, 1_440.0, "Actual duration")
            requireInRange(outcome.actualOtherCostsEgp, 0.0, 100_000.0, "Actual extra costs")
        } else {
            require(
                outcome.actualDriverPayoutEgp == null &&
                    outcome.actualTotalDistanceKm == null &&
                    outcome.actualDurationMinutes == null &&
                    outcome.actualOtherCostsEgp == null &&
                    outcome.fuelPriceEgpPerLiterSnapshot == null &&
                    outcome.fuelEfficiencyKmPerLiterSnapshot == null &&
                    outcome.vehicleReserveEgpPerKmSnapshot == null,
            ) {
                "Non-completed outcomes must not contain completed-trip financial values"
            }
        }
    }

    fun calculate(
        outcome: RideOfferOutcome,
    ): RideOutcomeEvaluation {
        if (outcome.status != RideOfferOutcomeStatus.COMPLETED) return RideOutcomeEvaluation()

        val missing = mutableListOf<String>()
        val payout = outcome.actualDriverPayoutEgp.validRange(
            "صافي مستحق السائق الفعلي بعد خصم المنصة",
            0.0,
            100_000.0,
            missing,
        )
        val distance = outcome.actualTotalDistanceKm.validRange(
            "إجمالي المسافة الفعلية بالكيلومتر",
            0.01,
            600.0,
            missing,
        )
        val duration = outcome.actualDurationMinutes.validRange(
            "المدة الفعلية بالدقائق",
            0.1,
            1_440.0,
            missing,
        )
        val otherCosts = outcome.actualOtherCostsEgp.validRange(
            "المصاريف الأخرى الفعلية بالجنيه",
            0.0,
            100_000.0,
            missing,
        )
        val fuelPrice = outcome.fuelPriceEgpPerLiterSnapshot.validRange(
            "سعر الوقود وقت تسجيل النتيجة جنيه/لتر",
            0.01,
            1_000.0,
            missing,
        )
        val efficiency = outcome.fuelEfficiencyKmPerLiterSnapshot.validRange(
            "كفاءة السيارة وقت تسجيل النتيجة كم/لتر",
            0.1,
            100.0,
            missing,
        )
        val reservePerKm = outcome.vehicleReserveEgpPerKmSnapshot.validRange(
            "احتياطي الصيانة والاستهلاك وقت تسجيل النتيجة جنيه/كم",
            0.0,
            500.0,
            missing,
        )

        if (missing.isNotEmpty() || payout == null || distance == null || duration == null ||
            otherCosts == null || fuelPrice == null || efficiency == null || reservePerKm == null
        ) {
            return RideOutcomeEvaluation(missingInputs = missing.distinct())
        }

        val fuelCost = distance / efficiency * fuelPrice
        val vehicleReserve = distance * reservePerKm
        val actualNet = payout - fuelCost - vehicleReserve - otherCosts
        val actualNetPerHour = actualNet * 60.0 / duration
        if (!fuelCost.isFinite() || !vehicleReserve.isFinite() ||
            !actualNet.isFinite() || !actualNetPerHour.isFinite()
        ) {
            return RideOutcomeEvaluation(missingInputs = listOf("مدخلات فعلية ضمن الحدود الحسابية"))
        }

        val netVariance = outcome.estimatedNetEgp?.let { actualNet - it }
        val hourlyVariance = outcome.estimatedNetPerHourEgp?.let { actualNetPerHour - it }

        return RideOutcomeEvaluation(
            actualFuelCostEgp = fuelCost.round2(),
            actualVehicleReserveEgp = vehicleReserve.round2(),
            actualOperatingNetEgp = actualNet.round2(),
            actualNetPerHourEgp = actualNetPerHour.round2(),
            netVarianceEgp = netVariance?.round2(),
            hourlyVarianceEgp = hourlyVariance?.round2(),
        )
    }

    private fun requireOptionalInRange(value: Double?, min: Double, max: Double, label: String) {
        if (value != null) {
            require(value.isFinite() && value in min..max) {
                "$label must be between $min and $max"
            }
        }
    }

    private fun requireInRange(value: Double?, min: Double, max: Double, label: String) {
        require(value != null && value.isFinite() && value in min..max) {
            "$label must be between $min and $max"
        }
    }

    private fun Double?.validRange(
        label: String,
        min: Double,
        max: Double,
        missing: MutableList<String>,
    ): Double? {
        val value = this
        if (value == null || !value.isFinite() || value !in min..max) {
            missing += label
            return null
        }
        return value
    }

    private fun Double.round2(): Double = round(this * 100.0) / 100.0
}
