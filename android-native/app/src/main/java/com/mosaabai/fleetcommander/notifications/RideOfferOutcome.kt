package com.mosaabai.fleetcommander.notifications

/**
 * Manual outcome of an offer, recorded after the driver has acted in the provider app.
 * No accept/skip/cancel action is ever issued by Fleet Commander.
 */
enum class RideOfferOutcomeStatus {
    COMPLETED,
    SKIPPED,
    CANCELLED,
    EXPIRED,
}

data class RideOfferOutcome(
    val offerId: String,
    val provider: RideProvider,
    val offerReceivedAtEpochMillis: Long,
    val status: RideOfferOutcomeStatus,
    val recordedAtEpochMillis: Long,
    /** Actual amount paid to the driver after all platform deductions. */
    val actualDriverPayoutEgp: Double? = null,
    /** Total odometer-equivalent distance for the work, including pickup and any deadhead. */
    val actualTotalDistanceKm: Double? = null,
    /** Actual elapsed minutes from accepting the offer through completion. */
    val actualDurationMinutes: Double? = null,
    val actualOtherCostsEgp: Double? = null,
    /** Cost assumptions captured when this outcome was recorded; historical results never change with later settings edits. */
    val fuelPriceEgpPerLiterSnapshot: Double? = null,
    val fuelEfficiencyKmPerLiterSnapshot: Double? = null,
    val vehicleReserveEgpPerKmSnapshot: Double? = null,
    /** Estimate snapshot at the time the driver records the outcome. */
    val estimatedNetEgp: Double? = null,
    val estimatedNetPerHourEgp: Double? = null,
)
