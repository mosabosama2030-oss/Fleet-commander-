package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.economics.RideOfferFareBasis
import com.mosaabai.fleetcommander.economics.UnifiedEconomicsStatus
import com.mosaabai.fleetcommander.economics.UnifiedRideEconomicsEngine
import com.mosaabai.fleetcommander.economics.UnifiedRideEconomicsInput

/**
 * Shift-facing adapter over the canonical offline economics kernel.
 *
 * This layer additionally enforces source provenance and the driver's shift
 * profitability floors; it does not implement a second fare/fee/cost formula.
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
        val blendedFuelRequested = input.blendedFuelCostEgpPerKm.value != null ||
            input.blendedFuelCostEgpPerKm.source != null
        val blendedFuelCost = if (blendedFuelRequested) {
            number("blendedFuelCostEgpPerKm", input.blendedFuelCostEgpPerKm, 0.0, 10_000.0)
        } else null
        val fuelConsumption = if (blendedFuelRequested) null else number(
            "fuelConsumptionLitersPer100Km",
            input.fuelConsumptionLitersPer100Km,
            1.0,
            50.0
        )
        val fuelPrice = if (blendedFuelRequested) null else number(
            "fuelPriceEgpPerLiter",
            input.fuelPriceEgpPerLiter,
            0.01,
            10_000.0
        )
        val rentalCost = number(
            "allocatedRentalCostEgp",
            input.allocatedRentalCostEgp,
            0.0,
            1_000_000.0
        )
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

        val unifiedFareBasis = when (requireNotNull(fareBasis)) {
            ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE -> RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE
            ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE -> RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
        }
        val economics = UnifiedRideEconomicsEngine.evaluate(
            UnifiedRideEconomicsInput(
                fareEgp = fare,
                fareBasis = unifiedFareBasis,
                platformFeePercent = commission,
                pickupDistanceKm = pickupKm,
                tripDistanceKm = tripKm,
                emptyReturnDistanceKm = returnKm,
                durationMinutes = durationMinutes,
                fuelConsumptionLitersPer100Km = fuelConsumption,
                fuelPriceEgpPerLiter = fuelPrice,
                maintenanceCostEgpPerKm = maintenance,
                otherCostsEgp = otherCost,
                blendedFuelCostEgpPerKm = blendedFuelCost,
                allocatedRentalCostEgp = rentalCost,
            )
        )

        if (economics.status == UnifiedEconomicsStatus.NEEDS_DATA) {
            return ShiftDecisionAssessment(
                status = ShiftDecisionStatus.NEEDS_DATA,
                recommendation = ShiftRecommendation.NEEDS_DATA,
                missingFields = economics.missingInputs,
                provenance = provenance.toMap()
            )
        }
        if (economics.status == UnifiedEconomicsStatus.INVALID_INPUT) {
            return ShiftDecisionAssessment(
                status = ShiftDecisionStatus.INVALID_INPUT,
                recommendation = ShiftRecommendation.INVALID_INPUT,
                invalidFields = economics.validationErrors,
                provenance = provenance.toMap()
            )
        }

        val net = requireNotNull(economics.netEgp)
        val netPerHour = requireNotNull(economics.netPerHourEgp)
        val netPerKm = requireNotNull(economics.netPerKmEgp)
        val recommendation = when {
            net <= 0.0 -> ShiftRecommendation.SKIP
            netPerHour >= requireNotNull(targetPerHour) &&
                netPerKm >= requireNotNull(targetPerKm) -> ShiftRecommendation.ACCEPT
            else -> ShiftRecommendation.WAIT
        }

        return ShiftDecisionAssessment(
            status = ShiftDecisionStatus.READY,
            recommendation = recommendation,
            driverPayoutEgp = economics.driverPayoutEgp,
            operatingCostEgp = economics.operatingCostsEgp,
            fuelCostEgp = economics.fuelCostEgp,
            rentalCostEgp = economics.rentalCostEgp,
            netEgp = net,
            totalDistanceKm = economics.totalDistanceKm,
            netPerHourEgp = netPerHour,
            netPerKmEgp = netPerKm,
            provenance = provenance.toMap()
        )
    }
}
