package com.mosaabai.fleetcommander.economics

/**
 * Inputs for a transparent, deterministic ride-offer estimate.
 *
 * Distances must be separated: pickupDistanceKm is the empty approach to the rider;
 * tripDistanceKm is the passenger journey. estimatedMinutes is door-to-door time
 * from accepting the offer until drop-off, including pickup and trip time.
 * All monetary values are EGP.
 */
data class RideOfferEconomicsInput(
    val fareEgp: Double?,
    val pickupDistanceKm: Double?,
    val tripDistanceKm: Double?,
    val estimatedMinutes: Double?,
    val fuelConsumptionLitersPer100Km: Double?,
    val fuelPriceEgpPerLiter: Double?,
    val platformFeePercent: Double?,
    val maintenanceCostEgpPerKm: Double?,
    val minimumNetPerHourEgp: Double?,
    val minimumNetPerKmEgp: Double?,
)

enum class RideOfferDecision {
    NEEDS_DATA,
    INVALID_INPUT,
    ACCEPT,
    WAIT,
    SKIP,
}

enum class RideOfferDecisionReason {
    MISSING_REQUIRED_INPUT,
    INVALID_REQUIRED_INPUT,
    NET_REVENUE_NOT_POSITIVE,
    BOTH_TARGETS_MET,
    TARGETS_NOT_MET,
}

data class RideOfferEconomicsResult(
    val decision: RideOfferDecision,
    val reason: RideOfferDecisionReason,
    val missingInputs: List<String> = emptyList(),
    val validationErrors: List<String> = emptyList(),
    val grossFareEgp: Double? = null,
    val platformFeeEgp: Double? = null,
    val fuelCostEgp: Double? = null,
    val maintenanceCostEgp: Double? = null,
    val totalCostEgp: Double? = null,
    val netEarningsEgp: Double? = null,
    val totalDistanceKm: Double? = null,
    val netPerHourEgp: Double? = null,
    val netPerKmEgp: Double? = null,
)

/**
 * No external model or network is used. Missing or invalid values fail closed:
 * the engine never guesses a distance, duration, fare, fee, or vehicle cost.
 */
object RideOfferEconomicsEngine {
    fun evaluate(input: RideOfferEconomicsInput): RideOfferEconomicsResult {
        val missing = buildList {
            if (input.fareEgp == null) add("fareEgp")
            if (input.pickupDistanceKm == null) add("pickupDistanceKm")
            if (input.tripDistanceKm == null) add("tripDistanceKm")
            if (input.estimatedMinutes == null) add("estimatedMinutes")
            if (input.fuelConsumptionLitersPer100Km == null) add("fuelConsumptionLitersPer100Km")
            if (input.fuelPriceEgpPerLiter == null) add("fuelPriceEgpPerLiter")
            if (input.platformFeePercent == null) add("platformFeePercent")
            if (input.maintenanceCostEgpPerKm == null) add("maintenanceCostEgpPerKm")
            if (input.minimumNetPerHourEgp == null) add("minimumNetPerHourEgp")
            if (input.minimumNetPerKmEgp == null) add("minimumNetPerKmEgp")
        }
        if (missing.isNotEmpty()) {
            return RideOfferEconomicsResult(
                decision = RideOfferDecision.NEEDS_DATA,
                reason = RideOfferDecisionReason.MISSING_REQUIRED_INPUT,
                missingInputs = missing,
            )
        }

        val errors = buildList {
            input.fareEgp?.let { if (!it.isFinite() || it <= 0.0) add("fareEgp must be finite and > 0") }
            input.pickupDistanceKm?.let { if (!it.isFinite() || it < 0.0) add("pickupDistanceKm must be finite and >= 0") }
            input.tripDistanceKm?.let { if (!it.isFinite() || it <= 0.0) add("tripDistanceKm must be finite and > 0") }
            input.estimatedMinutes?.let { if (!it.isFinite() || it <= 0.0) add("estimatedMinutes must be finite and > 0") }
            input.fuelConsumptionLitersPer100Km?.let {
                if (!it.isFinite() || it <= 0.0) add("fuelConsumptionLitersPer100Km must be finite and > 0")
            }
            input.fuelPriceEgpPerLiter?.let { if (!it.isFinite() || it <= 0.0) add("fuelPriceEgpPerLiter must be finite and > 0") }
            input.platformFeePercent?.let { if (!it.isFinite() || it !in 0.0..100.0) add("platformFeePercent must be between 0 and 100") }
            input.maintenanceCostEgpPerKm?.let {
                if (!it.isFinite() || it < 0.0) add("maintenanceCostEgpPerKm must be finite and >= 0")
            }
            input.minimumNetPerHourEgp?.let { if (!it.isFinite() || it < 0.0) add("minimumNetPerHourEgp must be finite and >= 0") }
            input.minimumNetPerKmEgp?.let { if (!it.isFinite() || it < 0.0) add("minimumNetPerKmEgp must be finite and >= 0") }
        }
        if (errors.isNotEmpty()) {
            return RideOfferEconomicsResult(
                decision = RideOfferDecision.INVALID_INPUT,
                reason = RideOfferDecisionReason.INVALID_REQUIRED_INPUT,
                validationErrors = errors,
            )
        }

        // Values are non-null and validated above.
        val fare = input.fareEgp!!
        val pickupKm = input.pickupDistanceKm!!
        val tripKm = input.tripDistanceKm!!
        val minutes = input.estimatedMinutes!!
        val consumption = input.fuelConsumptionLitersPer100Km!!
        val fuelPrice = input.fuelPriceEgpPerLiter!!
        val feePercent = input.platformFeePercent!!
        val maintenancePerKm = input.maintenanceCostEgpPerKm!!
        val minimumPerHour = input.minimumNetPerHourEgp!!
        val minimumPerKm = input.minimumNetPerKmEgp!!

        val totalKm = pickupKm + tripKm
        if (!totalKm.isFinite() || totalKm <= 0.0) {
            return RideOfferEconomicsResult(
                decision = RideOfferDecision.INVALID_INPUT,
                reason = RideOfferDecisionReason.INVALID_REQUIRED_INPUT,
                validationErrors = listOf("total distance must be finite and > 0"),
            )
        }

        val platformFee = fare * feePercent / 100.0
        val fuelCost = totalKm * consumption / 100.0 * fuelPrice
        val maintenanceCost = totalKm * maintenancePerKm
        val totalCost = platformFee + fuelCost + maintenanceCost
        val net = fare - totalCost
        val netPerHour = net / (minutes / 60.0)
        val netPerKm = net / totalKm

        if (listOf(platformFee, fuelCost, maintenanceCost, totalCost, net, netPerHour, netPerKm)
                .any { !it.isFinite() }
        ) {
            return RideOfferEconomicsResult(
                decision = RideOfferDecision.INVALID_INPUT,
                reason = RideOfferDecisionReason.INVALID_REQUIRED_INPUT,
                validationErrors = listOf("calculated values exceeded the supported numeric range"),
            )
        }

        val decision = when {
            net <= 0.0 -> RideOfferDecision.SKIP
            netPerHour >= minimumPerHour && netPerKm >= minimumPerKm -> RideOfferDecision.ACCEPT
            else -> RideOfferDecision.WAIT
        }
        val reason = when (decision) {
            RideOfferDecision.SKIP -> RideOfferDecisionReason.NET_REVENUE_NOT_POSITIVE
            RideOfferDecision.ACCEPT -> RideOfferDecisionReason.BOTH_TARGETS_MET
            RideOfferDecision.WAIT -> RideOfferDecisionReason.TARGETS_NOT_MET
            else -> error("Unexpected evaluated decision: $decision")
        }

        return RideOfferEconomicsResult(
            decision = decision,
            reason = reason,
            grossFareEgp = fare,
            platformFeeEgp = platformFee,
            fuelCostEgp = fuelCost,
            maintenanceCostEgp = maintenanceCost,
            totalCostEgp = totalCost,
            netEarningsEgp = net,
            totalDistanceKm = totalKm,
            netPerHourEgp = netPerHour,
            netPerKmEgp = netPerKm,
        )
    }
}
