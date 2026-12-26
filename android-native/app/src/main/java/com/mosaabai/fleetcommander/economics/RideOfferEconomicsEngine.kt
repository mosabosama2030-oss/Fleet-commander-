package com.mosaabai.fleetcommander.economics

enum class RideOfferFareBasis {
    /** The displayed fare is before the platform deducts its fee. */
    GROSS_BEFORE_PLATFORM_FEE,
    /** The displayed fare is already the driver's payout after the platform fee. */
    DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
}

/**
 * Compatibility contract for the standalone ride-offer calculator.
 *
 * emptyReturnDistanceKm is mandatory at evaluation time. Supply an explicit 0.0
 * only when a zero empty return is confirmed; null means unknown and blocks advice.
 */
data class RideOfferEconomicsInput(
    val fareEgp: Double?,
    val fareBasis: RideOfferFareBasis?,
    val pickupDistanceKm: Double?,
    val tripDistanceKm: Double?,
    val estimatedMinutes: Double?,
    val fuelConsumptionLitersPer100Km: Double?,
    val fuelPriceEgpPerLiter: Double?,
    val platformFeePercent: Double?,
    val maintenanceCostEgpPerKm: Double?,
    val otherCostsEgp: Double?,
    val minimumNetPerHourEgp: Double?,
    val minimumNetPerKmEgp: Double?,
    val emptyReturnDistanceKm: Double? = null,
    val platformFeeAmountEgp: Double? = null,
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
    val driverPayoutBeforeCostsEgp: Double? = null,
    val platformFeeEgp: Double? = null,
    val platformFeePercentageEgp: Double? = null,
    val platformFeeFixedEgp: Double? = null,
    val fuelCostEgp: Double? = null,
    val maintenanceCostEgp: Double? = null,
    val otherCostsEgp: Double? = null,
    val totalCostEgp: Double? = null,
    val netEarningsEgp: Double? = null,
    val totalDistanceKm: Double? = null,
    val netPerHourEgp: Double? = null,
    val netPerKmEgp: Double? = null,
)

/**
 * Backward-facing decision adapter. All arithmetic now delegates to
 * UnifiedRideEconomicsEngine; this class applies only the offer's profitability floors.
 */
object RideOfferEconomicsEngine {
    fun evaluate(input: RideOfferEconomicsInput): RideOfferEconomicsResult {
        val economics = UnifiedRideEconomicsEngine.evaluate(
            UnifiedRideEconomicsInput(
                fareEgp = input.fareEgp,
                fareBasis = input.fareBasis,
                platformFeePercent = input.platformFeePercent,
                pickupDistanceKm = input.pickupDistanceKm,
                tripDistanceKm = input.tripDistanceKm,
                emptyReturnDistanceKm = input.emptyReturnDistanceKm,
                durationMinutes = input.estimatedMinutes,
                fuelConsumptionLitersPer100Km = input.fuelConsumptionLitersPer100Km,
                fuelPriceEgpPerLiter = input.fuelPriceEgpPerLiter,
                maintenanceCostEgpPerKm = input.maintenanceCostEgpPerKm,
                otherCostsEgp = input.otherCostsEgp,
                platformFeeAmountEgp = input.platformFeeAmountEgp,
            )
        )

        val missing = buildList {
            addAll(economics.missingInputs)
            if (input.minimumNetPerHourEgp == null) add("minimumNetPerHourEgp")
            if (input.minimumNetPerKmEgp == null) add("minimumNetPerKmEgp")
        }.distinct()
        if (missing.isNotEmpty()) {
            return RideOfferEconomicsResult(
                decision = RideOfferDecision.NEEDS_DATA,
                reason = RideOfferDecisionReason.MISSING_REQUIRED_INPUT,
                missingInputs = missing,
            )
        }

        if (economics.status == UnifiedEconomicsStatus.INVALID_INPUT) {
            return RideOfferEconomicsResult(
                decision = RideOfferDecision.INVALID_INPUT,
                reason = RideOfferDecisionReason.INVALID_REQUIRED_INPUT,
                validationErrors = economics.validationErrors,
            )
        }

        val targetErrors = buildList {
            input.minimumNetPerHourEgp?.let {
                if (!it.isFinite() || it !in 0.0..100_000.0) add("minimumNetPerHourEgp must be between 0 and 100,000")
            }
            input.minimumNetPerKmEgp?.let {
                if (!it.isFinite() || it !in 0.0..10_000.0) add("minimumNetPerKmEgp must be between 0 and 10,000")
            }
        }
        if (targetErrors.isNotEmpty()) {
            return RideOfferEconomicsResult(
                decision = RideOfferDecision.INVALID_INPUT,
                reason = RideOfferDecisionReason.INVALID_REQUIRED_INPUT,
                validationErrors = targetErrors,
            )
        }

        // Unified status is READY after the missing/invalid gates above.
        val net = requireNotNull(economics.netEgp)
        val netPerHour = requireNotNull(economics.netPerHourEgp)
        val netPerKm = requireNotNull(economics.netPerKmEgp)
        val minimumPerHour = requireNotNull(input.minimumNetPerHourEgp)
        val minimumPerKm = requireNotNull(input.minimumNetPerKmEgp)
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
            grossFareEgp = economics.grossFareEgp,
            driverPayoutBeforeCostsEgp = economics.driverPayoutEgp,
            platformFeeEgp = economics.platformFeeEgp,
            platformFeePercentageEgp = economics.platformFeePercentageEgp,
            platformFeeFixedEgp = economics.platformFeeFixedEgp,
            fuelCostEgp = economics.fuelCostEgp,
            maintenanceCostEgp = economics.maintenanceCostEgp,
            otherCostsEgp = economics.otherCostsEgp,
            totalCostEgp = economics.totalDeductionEgp,
            netEarningsEgp = economics.netEgp,
            totalDistanceKm = economics.totalDistanceKm,
            netPerHourEgp = economics.netPerHourEgp,
            netPerKmEgp = economics.netPerKmEgp,
        )
    }
}
