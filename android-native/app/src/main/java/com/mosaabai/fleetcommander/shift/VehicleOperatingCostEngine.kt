package com.mosaabai.fleetcommander.shift

data class VehicleOperatingCostBreakdown(
    val distanceKm: Double,
    val durationMinutes: Double,
    val fuelLiters: Double?,
    val fuelCostEgp: Double,
    val wearCostEgp: Double,
    val timeCostEgp: Double,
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
                (!vehicle.fuelConsumptionLitersPer100Km.isFinite() ||
                    vehicle.fuelConsumptionLitersPer100Km !in 1.0..50.0 ||
                    !vehicle.fuelPriceEgpPerLiter.isFinite() || vehicle.fuelPriceEgpPerLiter <= 0.0)) ||
            (vehicle.blendedFuelCostEgpPerKm != null &&
                (!vehicle.blendedFuelCostEgpPerKm.isFinite() ||
                    vehicle.blendedFuelCostEgpPerKm !in 0.0..10_000.0)) ||
            !vehicle.maintenanceCostEgpPerKm.isFinite() || vehicle.maintenanceCostEgpPerKm < 0.0 ||
            !vehicle.timeValueEgpPerHour.isFinite() || vehicle.timeValueEgpPerHour < 0.0
        ) return null

        val fuelLiters = vehicle.blendedFuelCostEgpPerKm?.let { null }
            ?: (distanceKm * vehicle.fuelConsumptionLitersPer100Km / 100.0)
                .takeIf { vehicle.blendedFuelCostEgpPerKm == null }
        val fuelCost = vehicle.blendedFuelCostEgpPerKm?.let { distanceKm * it }
            ?: (requireNotNull(fuelLiters) * vehicle.fuelPriceEgpPerLiter)
        val wearCost = distanceKm * vehicle.maintenanceCostEgpPerKm
        val timeCost = durationMinutes / 60.0 * vehicle.timeValueEgpPerHour
        val totalCost = fuelCost + wearCost + timeCost
        if (!listOfNotNull(fuelLiters, fuelCost, wearCost, timeCost, totalCost).all(Double::isFinite)) {
            return null
        }

        return VehicleOperatingCostBreakdown(
            distanceKm = distanceKm,
            durationMinutes = durationMinutes,
            fuelLiters = fuelLiters,
            fuelCostEgp = fuelCost,
            wearCostEgp = wearCost,
            timeCostEgp = timeCost,
            totalCostEgp = totalCost,
        )
    }
}
