package com.mosaabai.fleetcommander.shift

/**
 * Provenance for a value used by the local shift-decision engine.
 * Values without a source are deliberately treated as unknown.
 */
enum class ShiftInputSource {
    NOTIFICATION,
    MANUAL_ENTRY,
    VEHICLE_PROFILE,
    LOCAL_HISTORY,
    DERIVED
}

data class SourcedValue<T>(
    val value: T?,
    val source: ShiftInputSource?
)

enum class ShiftFareBasis {
    GROSS_BEFORE_PLATFORM_FEE,
    DRIVER_PAYOUT_AFTER_PLATFORM_FEE
}

enum class ShiftDecisionStatus {
    READY,
    NEEDS_DATA,
    INVALID_INPUT
}

enum class ShiftRecommendation {
    ACCEPT,
    WAIT,
    SKIP,
    NEEDS_DATA,
    INVALID_INPUT
}

/**
 * All monetary values are EGP. Distances are kilometres and time is minutes.
 *
 * fareEgp is interpreted only through fareBasis. For gross fares,
 * commissionPercent is mandatory; for post-fee driver payouts it is ignored.
 * Empty-return distance is mandatory: an unknown return is never assumed to be 0.
 */
data class ShiftDecisionInput(
    val fareEgp: SourcedValue<Double>,
    val fareBasis: SourcedValue<ShiftFareBasis>,
    val commissionPercent: SourcedValue<Double>,
    val pickupDistanceKm: SourcedValue<Double>,
    val tripDistanceKm: SourcedValue<Double>,
    val emptyReturnDistanceKm: SourcedValue<Double>,
    val totalDurationMinutes: SourcedValue<Double>,
    val fuelConsumptionLitersPer100Km: SourcedValue<Double>,
    val fuelPriceEgpPerLiter: SourcedValue<Double>,
    val maintenanceCostEgpPerKm: SourcedValue<Double>,
    val otherCostEgp: SourcedValue<Double>,
    val minimumNetPerHourEgp: SourcedValue<Double>,
    val minimumNetPerKmEgp: SourcedValue<Double>,
    val blendedFuelCostEgpPerKm: SourcedValue<Double> = SourcedValue(null, null),
    val allocatedRentalCostEgp: SourcedValue<Double> = SourcedValue(0.0, ShiftInputSource.DERIVED),
)

data class ShiftDecisionAssessment(
    val status: ShiftDecisionStatus,
    val recommendation: ShiftRecommendation,
    val driverPayoutEgp: Double? = null,
    val operatingCostEgp: Double? = null,
    val fuelCostEgp: Double? = null,
    val rentalCostEgp: Double? = null,
    val netEgp: Double? = null,
    val totalDistanceKm: Double? = null,
    val netPerHourEgp: Double? = null,
    val netPerKmEgp: Double? = null,
    val missingFields: List<String> = emptyList(),
    val invalidFields: List<String> = emptyList(),
    val provenance: Map<String, ShiftInputSource> = emptyMap()
)
