package com.mosaabai.fleetcommander.shift

/**
 * Deterministic, offline decision calculation.
 *
 * This class has no Android, network, LLM, or platform-automation dependency.
 * It produces a recommendation only when every required value is present,
 * valid, and accompanied by its source.
 */
class ShiftDecisionEngine {

    fun assess(input: ShiftDecisionInput): ShiftDecisionAssessment {
        val missing = mutableListOf<String>()
        val invalid = mutableListOf<String>()
        val provenance = linkedMapOf<String, ShiftInputSource>()

        fun number(
            field: String,
            sourced: SourcedValue<Double>,
            minimum: Double,
            maximum: Double
        ): Double? {
            val value = sourced.value
            val source = sourced.source
            if (value == null || source == null) {
                missing += field
                return null
            }
            if (!value.isFinite() || value < minimum || value > maximum) {
                invalid += field
                return null
            }
            provenance[field] = source
            return value
        }

        val fare = number("fareEgp", input.fareEgp, 0.01, 1_000_000.0)
        val fareBasis = input.fareBasis.value
        if (fareBasis == null || input.fareBasis.source == null) {
            missing += "fareBasis"
        } else {
            provenance["fareBasis"] = input.fareBasis.source
        }

        val pickupKm = number("pickupDistanceKm", input.pickupDistanceKm, 0.0, 10_000.0)
        val tripKm = number("tripDistanceKm", input.tripDistanceKm, 0.0, 10_000.0)
        val returnKm = number("emptyReturnDistanceKm", input.emptyReturnDistanceKm, 0.0, 10_000.0)
        val durationMinutes = number("totalDurationMinutes", input.totalDurationMinutes, 0.1, 10_080.0)
        val fuelConsumption = number(
            "fuelConsumptionLitersPer100Km",
            input.fuelConsumptionLitersPer100Km,
            1.0,
            50.0
        )
        val fuelPrice = number("fuelPriceEgpPerLiter", input.fuelPriceEgpPerLiter, 0.01, 10_000.0)
        val maintenance = number(
            "maintenanceCostEgpPerKm",
            input.maintenanceCostEgpPerKm,
            0.0,
            1_000.0
        )
        val otherCost = number("otherCostEgp", input.otherCostEgp, 0.0, 1_000_000.0)
        val targetPerHour = number(
            "minimumNetPerHourEgp",
            input.minimumNetPerHourEgp,
            0.0,
            100_000.0
        )
        val targetPerKm = number(
            "minimumNetPerKmEgp",
            input.minimumNetPerKmEgp,
            0.0,
            10_000.0
        )

        val commission = if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
            number("commissionPercent", input.commissionPercent, 0.0, 100.0)
        } else {
            null
        }

        if (missing.isNotEmpty()) {
            return ShiftDecisionAssessment(
                status = ShiftDecisionStatus.NEEDS_DATA,
                recommendation = ShiftRecommendation.NEEDS_DATA,
                missingFields = missing.distinct(),
                invalidFields = invalid.distinct(),
                provenance = provenance.toMap()
            )
        }

        if (invalid.isNotEmpty()) {
            return ShiftDecisionAssessment(
                status = ShiftDecisionStatus.INVALID_INPUT,
                recommendation = ShiftRecommendation.INVALID_INPUT,
                invalidFields = invalid.distinct(),
                provenance = provenance.toMap()
            )
        }

        // All values below are non-null after the completeness/validation gates.
        val validFare = requireNotNull(fare)
        val validPickupKm = requireNotNull(pickupKm)
        val validTripKm = requireNotNull(tripKm)
        val validReturnKm = requireNotNull(returnKm)
        val validDuration = requireNotNull(durationMinutes)
        val validFuelConsumption = requireNotNull(fuelConsumption)
        val validFuelPrice = requireNotNull(fuelPrice)
        val validMaintenance = requireNotNull(maintenance)
        val validOtherCost = requireNotNull(otherCost)
        val validTargetPerHour = requireNotNull(targetPerHour)
        val validTargetPerKm = requireNotNull(targetPerKm)
        val validFareBasis = requireNotNull(fareBasis)

        val totalDistance = validPickupKm + validTripKm + validReturnKm
        if (!totalDistance.isFinite() || totalDistance <= 0.0) {
            return ShiftDecisionAssessment(
                status = ShiftDecisionStatus.INVALID_INPUT,
                recommendation = ShiftRecommendation.INVALID_INPUT,
                invalidFields = listOf("totalDistanceKm"),
                provenance = provenance.toMap()
            )
        }

        val payout = when (validFareBasis) {
            ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE ->
                validFare * (1.0 - requireNotNull(commission) / 100.0)
            ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE -> validFare
        }
        val fuelCost = totalDistance * validFuelConsumption / 100.0 * validFuelPrice
        val maintenanceCost = totalDistance * validMaintenance
        val operatingCost = fuelCost + maintenanceCost + validOtherCost
        val net = payout - operatingCost
        val netPerHour = net / validDuration * 60.0
        val netPerKm = net / totalDistance

        if (!payout.isFinite() || !operatingCost.isFinite() ||
            !net.isFinite() || !netPerHour.isFinite() || !netPerKm.isFinite()
        ) {
            return ShiftDecisionAssessment(
                status = ShiftDecisionStatus.INVALID_INPUT,
                recommendation = ShiftRecommendation.INVALID_INPUT,
                invalidFields = listOf("calculatedResult"),
                provenance = provenance.toMap()
            )
        }

        val recommendation = when {
            net <= 0.0 -> ShiftRecommendation.SKIP
            netPerHour >= validTargetPerHour && netPerKm >= validTargetPerKm ->
                ShiftRecommendation.ACCEPT
            else -> ShiftRecommendation.WAIT
        }

        return ShiftDecisionAssessment(
            status = ShiftDecisionStatus.READY,
            recommendation = recommendation,
            driverPayoutEgp = payout,
            operatingCostEgp = operatingCost,
            netEgp = net,
            totalDistanceKm = totalDistance,
            netPerHourEgp = netPerHour,
            netPerKmEgp = netPerKm,
            provenance = provenance.toMap()
        )
    }
}
