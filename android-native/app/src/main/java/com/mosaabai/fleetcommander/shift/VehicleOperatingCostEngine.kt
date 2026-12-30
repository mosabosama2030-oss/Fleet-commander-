package com.mosaabai.fleetcommander.shift

data class VehicleOperatingCostBreakdown(
    val distanceKm: Double,
    val durationMinutes: Double,
    val fuelLiters: Double?,
    val fuelCostEgp: Double,
    val wearCostEgp: Double,
    val timeCostEgp: Double,
    val rentalCostEgp: Double = 0.0,
    val totalCostEgp: Double,
) {
    val fuelAndWearCostEgp: Double
        get() = fuelCostEgp + wearCostEgp
}

/**
 * Shared deterministic calculator for unpaid approach and reposition legs.
 * The caller supplies measured/confirmed route distance and duration; this
 * calculator does not estimate traffic, route geometry, or hidden costs.
 */
object VehicleOperatingCostEngine {
    fun calculate(
        distanceKm: Double,
        durationMinutes: Double,
        vehicle: InMotionVehicleCosts,
    ): VehicleOperatingCostBreakdown? {
        if (!distanceKm.isFinite() || distanceKm < 0.0 ||
            !durationMinutes.isFinite() || durationMinutes < 0.0 ||
            (vehicle.blendedFuelCostEgpPerKm == null &&
                (vehicle.fuelConsumptionLitersPer100Km == null ||
                    !vehicle.fuelConsumptionLitersPer100Km.isFinite() ||
                    vehicle.fuelConsumptionLitersPer100Km !in 1.0..50.0 ||
                    vehicle.fuelPriceEgpPerLiter == null ||
                    !vehicle.fuelPriceEgpPerLiter.isFinite() || vehicle.fuelPriceEgpPerLiter <= 0.0)) ||
            (vehicle.blendedFuelCostEgpPerKm != null &&
                (!vehicle.blendedFuelCostEgpPerKm.isFinite() ||
                    vehicle.blendedFuelCostEgpPerKm !in 0.0..10_000.0)) ||
            !vehicle.maintenanceCostEgpPerKm.isFinite() || vehicle.maintenanceCostEgpPerKm < 0.0 ||
            !vehicle.timeValueEgpPerHour.isFinite() || vehicle.timeValueEgpPerHour < 0.0 ||
            !vehicle.rentalCostEgpPerMinute.isFinite() || vehicle.rentalCostEgpPerMinute !in 0.0..100_000.0
        ) return null

        val fuelLiters = if (vehicle.blendedFuelCostEgpPerKm == null) {
            distanceKm * requireNotNull(vehicle.fuelConsumptionLitersPer100Km) / 100.0
        } else null
        val fuelCost = vehicle.blendedFuelCostEgpPerKm?.let { distanceKm * it }
            ?: (requireNotNull(fuelLiters) * requireNotNull(vehicle.fuelPriceEgpPerLiter))
        val wearCost = distanceKm * vehicle.maintenanceCostEgpPerKm
        val timeCost = durationMinutes / 60.0 * vehicle.timeValueEgpPerHour
        val rentalCost = durationMinutes * vehicle.rentalCostEgpPerMinute
        val totalCost = fuelCost + wearCost + timeCost + rentalCost
        if (!listOfNotNull(fuelLiters, fuelCost, wearCost, timeCost, rentalCost, totalCost).all(Double::isFinite)) {
            return null
        }

        return VehicleOperatingCostBreakdown(
            distanceKm = distanceKm,
            durationMinutes = durationMinutes,
            fuelLiters = fuelLiters,
            fuelCostEgp = fuelCost,
            wearCostEgp = wearCost,
            timeCostEgp = timeCost,
            rentalCostEgp = rentalCost,
            totalCostEgp = totalCost,
        )
    }
}
