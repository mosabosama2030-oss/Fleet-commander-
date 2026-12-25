package com.mosaabai.fleetcommander.economics

/**
 * Canonical economic input shared by offer, shift, and in-motion decision layers.
 *
 * Distances are independent legs: empty approach to pickup, passenger trip, and
 * empty return after drop-off. A missing leg is unknown, not zero. Use an explicit
 * 0.0 only when the driver or a trusted source confirms that no distance is required.
 *
 * Fare basis determines whether platformFeePercent is deducted. All money is EGP.
 */
data class UnifiedRideEconomicsInput(
    val fareEgp: Double?,
    val fareBasis: RideOfferFareBasis?,
    val platformFeePercent: Double?,
    val pickupDistanceKm: Double?,
    val tripDistanceKm: Double?,
    val emptyReturnDistanceKm: Double?,
    val durationMinutes: Double?,
    val fuelConsumptionLitersPer100Km: Double?,
    val fuelPriceEgpPerLiter: Double?,
    val maintenanceCostEgpPerKm: Double?,
    val otherCostsEgp: Double?,
    val blendedFuelCostEgpPerKm: Double? = null,
    val allocatedRentalCostEgp: Double? = 0.0,
)

enum class UnifiedEconomicsStatus {
    READY,
    NEEDS_DATA,
    INVALID_INPUT,
}

/**
 * One calculation result for every decision surface. totalDeductionEgp includes
 * the platform fee plus vehicle and other operating costs; operatingCostsEgp does
 * not include the platform fee. Net is always driver payout minus operating costs.
 */
data class UnifiedRideEconomicsAssessment(
    val status: UnifiedEconomicsStatus,
    val missingInputs: List<String> = emptyList(),
    val validationErrors: List<String> = emptyList(),
    val grossFareEgp: Double? = null,
    val driverPayoutEgp: Double? = null,
    val platformFeeEgp: Double? = null,
    val fuelCostEgp: Double? = null,
    val rentalCostEgp: Double? = null,
    val maintenanceCostEgp: Double? = null,
    val otherCostsEgp: Double? = null,
    val operatingCostsEgp: Double? = null,
    val totalDeductionEgp: Double? = null,
    val totalDistanceKm: Double? = null,
    val netEgp: Double? = null,
    val netPerHourEgp: Double? = null,
    val netPerKmEgp: Double? = null,
)

/**
 * Offline, deterministic, fail-closed economics kernel.
 *
 * It owns the only fare/fee/fuel/wear/distance calculation used by downstream
 * profitability decision engines. It does not choose a shift target or perform
 * platform actions.
 */
object UnifiedRideEconomicsEngine {
    fun evaluate(input: UnifiedRideEconomicsInput): UnifiedRideEconomicsAssessment {
        val missing = buildList {
            if (input.fareEgp == null) add("fareEgp")
            if (input.fareBasis == null) add("fareBasis")
            if (input.pickupDistanceKm == null) add("pickupDistanceKm")
            if (input.tripDistanceKm == null) add("tripDistanceKm")
            if (input.emptyReturnDistanceKm == null) add("emptyReturnDistanceKm")
            if (input.durationMinutes == null) add("durationMinutes")
            if (input.blendedFuelCostEgpPerKm == null) {
                if (input.fuelConsumptionLitersPer100Km == null) add("fuelConsumptionLitersPer100Km")
                if (input.fuelPriceEgpPerLiter == null) add("fuelPriceEgpPerLiter")
            }
            if (input.allocatedRentalCostEgp == null) add("allocatedRentalCostEgp")
            if (input.maintenanceCostEgpPerKm == null) add("maintenanceCostEgpPerKm")
            if (input.otherCostsEgp == null) add("otherCostsEgp")
            if (input.fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE &&
                input.platformFeePercent == null
            ) add("platformFeePercent")
        }
        if (missing.isNotEmpty()) {
            return UnifiedRideEconomicsAssessment(
                status = UnifiedEconomicsStatus.NEEDS_DATA,
                missingInputs = missing.distinct(),
            )
        }

        val errors = buildList {
            input.fareEgp?.let {
                if (!it.isFinite() || it !in 0.01..1_000_000.0) add("fareEgp must be finite and between 0.01 and 1,000,000")
            }
            input.pickupDistanceKm?.let {
                if (!it.isFinite() || it !in 0.0..10_000.0) add("pickupDistanceKm must be between 0 and 10,000 km")
            }
            input.tripDistanceKm?.let {
                if (!it.isFinite() || it <= 0.0 || it > 10_000.0) add("tripDistanceKm must be greater than 0 and no more than 10,000 km")
            }
            input.emptyReturnDistanceKm?.let {
                if (!it.isFinite() || it !in 0.0..10_000.0) add("emptyReturnDistanceKm must be between 0 and 10,000 km")
            }
            input.durationMinutes?.let {
                if (!it.isFinite() || it !in 0.1..10_080.0) add("durationMinutes must be between 0.1 and 10,080")
            }
            if (input.blendedFuelCostEgpPerKm == null) {
                input.fuelConsumptionLitersPer100Km?.let {
                    if (!it.isFinite() || it !in 1.0..50.0) add("fuelConsumptionLitersPer100Km must be between 1 and 50")
                }
                input.fuelPriceEgpPerLiter?.let {
                    if (!it.isFinite() || it !in 0.01..10_000.0) add("fuelPriceEgpPerLiter must be between 0.01 and 10,000")
                }
            }
            input.blendedFuelCostEgpPerKm?.let {
                if (!it.isFinite() || it !in 0.0..10_000.0) add("blendedFuelCostEgpPerKm must be between 0 and 10,000")
            }
            input.allocatedRentalCostEgp?.let {
                if (!it.isFinite() || it !in 0.0..1_000_000.0) add("allocatedRentalCostEgp must be between 0 and 1,000,000")
            }
            input.maintenanceCostEgpPerKm?.let {
                if (!it.isFinite() || it !in 0.0..1_000.0) add("maintenanceCostEgpPerKm must be between 0 and 1,000")
            }
            input.otherCostsEgp?.let {
                if (!it.isFinite() || it !in 0.0..1_000_000.0) add("otherCostsEgp must be between 0 and 1,000,000")
            }
            if (input.fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
                input.platformFeePercent?.let {
                    if (!it.isFinite() || it !in 0.0..100.0) add("platformFeePercent must be between 0 and 100")
                }
            }
        }
        if (errors.isNotEmpty()) {
            return UnifiedRideEconomicsAssessment(
                status = UnifiedEconomicsStatus.INVALID_INPUT,
                validationErrors = errors,
            )
        }

        val fare = requireNotNull(input.fareEgp)
        val fareBasis = requireNotNull(input.fareBasis)
        val pickupKm = requireNotNull(input.pickupDistanceKm)
        val tripKm = requireNotNull(input.tripDistanceKm)
        val returnKm = requireNotNull(input.emptyReturnDistanceKm)
        val minutes = requireNotNull(input.durationMinutes)
        val blendedFuelCostPerKm = input.blendedFuelCostEgpPerKm
        val consumption = input.fuelConsumptionLitersPer100Km
        val fuelPrice = input.fuelPriceEgpPerLiter
        val maintenancePerKm = requireNotNull(input.maintenanceCostEgpPerKm)
        val otherCosts = requireNotNull(input.otherCostsEgp)
        val rentalCost = requireNotNull(input.allocatedRentalCostEgp)
        val feePercent = if (fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
            requireNotNull(input.platformFeePercent)
        } else {
            0.0
        }

        val totalKm = pickupKm + tripKm + returnKm
        if (!totalKm.isFinite() || totalKm <= 0.0) {
            return UnifiedRideEconomicsAssessment(
                status = UnifiedEconomicsStatus.INVALID_INPUT,
                validationErrors = listOf("totalDistanceKm must be finite and greater than zero"),
            )
        }

        val platformFee = fare * feePercent / 100.0
        val driverPayout = fare - platformFee
        val fuelCost = blendedFuelCostPerKm?.let { totalKm * it } ?: run {
            val legacyConsumption = requireNotNull(consumption)
            val legacyFuelPrice = requireNotNull(fuelPrice)
            totalKm * legacyConsumption / 100.0 * legacyFuelPrice
        }
        val maintenanceCost = totalKm * maintenancePerKm
        val operatingCosts = fuelCost + maintenanceCost + rentalCost + otherCosts
        val totalDeductions = platformFee + operatingCosts
        val net = driverPayout - operatingCosts
        val netPerHour = net / (minutes / 60.0)
        val netPerKm = net / totalKm

        val calculated = listOf(
            platformFee, driverPayout, fuelCost, rentalCost, maintenanceCost, otherCosts,
            operatingCosts, totalDeductions, net, netPerHour, netPerKm
        )
        if (calculated.any { !it.isFinite() }) {
            return UnifiedRideEconomicsAssessment(
                status = UnifiedEconomicsStatus.INVALID_INPUT,
                validationErrors = listOf("calculated values exceeded the supported numeric range"),
            )
        }

        return UnifiedRideEconomicsAssessment(
            status = UnifiedEconomicsStatus.READY,
            grossFareEgp = fare.takeIf { fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE },
            driverPayoutEgp = driverPayout,
            platformFeeEgp = platformFee,
            fuelCostEgp = fuelCost,
            rentalCostEgp = rentalCost,
            maintenanceCostEgp = maintenanceCost,
            otherCostsEgp = otherCosts,
            operatingCostsEgp = operatingCosts,
            totalDeductionEgp = totalDeductions,
            totalDistanceKm = totalKm,
            netEgp = net,
            netPerHourEgp = netPerHour,
            netPerKmEgp = netPerKm,
        )
    }
}
