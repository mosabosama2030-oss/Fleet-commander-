package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile

/**
 * Optional manual overrides for one currently displayed offer.
 * Null means "not entered"; zero must be entered explicitly when appropriate.
 */
data class ShiftManualEntry(
    val fareOverrideEgp: Double? = null,
    val fareBasis: ShiftFareBasis? = null,
    val commissionPercent: Double? = null,
    val pickupDistanceKm: Double? = null,
    val tripDistanceKm: Double? = null,
    val emptyReturnDistanceKm: Double? = null,
    val durationMinutes: Double? = null,
    val otherCostEgp: Double? = null
)

/**
 * Maps the repository's real notification and vehicle-profile models into the
 * decision coordinator. Only explicit EGP fares and semantically labelled
 * distances are trusted as notification-derived inputs.
 */
object RideOfferShiftAdapter {

    fun evaluate(
        event: RideOfferEvent,
        vehicleProfile: VehicleOperatingProfile?,
        manual: ShiftManualEntry
    ): ShiftDecisionCard {
        val notificationFare: SourcedValue<Double> = if (
            event.currency.equals("EGP", ignoreCase = true) && event.fareAmount != null
        ) {
            SourcedValue<Double>(event.fareAmount, ShiftInputSource.NOTIFICATION)
        } else {
            SourcedValue<Double>(null, null)
        }

        val notificationDistance = event.distanceKm
            ?.takeIf { it.isFinite() && it > 0.0 }
        val distanceMeaning = when (event.distanceMeaning) {
            RideDistanceMeaning.TO_PICKUP -> OfferDistanceMeaning.PICKUP_APPROACH
            RideDistanceMeaning.TRIP -> OfferDistanceMeaning.PAID_TRIP
            RideDistanceMeaning.UNKNOWN -> OfferDistanceMeaning.UNKNOWN
        }

        val notificationDistanceValue: SourcedValue<Double> = notificationDistance?.let {
            SourcedValue<Double>(it, ShiftInputSource.NOTIFICATION)
        } ?: SourcedValue<Double>(null, null)

        val notification = NotificationRideOfferFacts(
            offerId = SourcedValue(event.id, ShiftInputSource.NOTIFICATION),
            fareEgp = notificationFare,
            singleDistanceKm = notificationDistanceValue,
            distanceMeaning = SourcedValue(distanceMeaning, ShiftInputSource.NOTIFICATION),
            // The current parser does not extract a reliable duration.
            estimatedDurationMinutes = SourcedValue(null, null)
        )

        fun manualValue(value: Double?): SourcedValue<Double> = value?.let {
            SourcedValue(it, ShiftInputSource.MANUAL_ENTRY)
        } ?: SourcedValue<Double>(null, null)

        fun profile(value: Double?): SourcedValue<Double> = value?.let {
            SourcedValue(it, ShiftInputSource.VEHICLE_PROFILE)
        } ?: SourcedValue<Double>(null, null)

        val operations = ShiftOperationalFacts(
            fareManualOverrideEgp = manualValue(manual.fareOverrideEgp),
            fareBasis = manual.fareBasis?.let { SourcedValue(it, ShiftInputSource.MANUAL_ENTRY) } ?: SourcedValue(null, null),
            commissionPercent = manualValue(manual.commissionPercent),
            pickupDistanceManualKm = manualValue(manual.pickupDistanceKm),
            tripDistanceManualKm = manualValue(manual.tripDistanceKm),
            emptyReturnDistanceKm = manualValue(manual.emptyReturnDistanceKm),
            durationManualMinutes = manualValue(manual.durationMinutes),
            fuelConsumptionLitersPer100Km = profile(vehicleProfile?.fuelConsumptionLitersPer100Km),
            fuelPriceEgpPerLiter = profile(vehicleProfile?.fuelPriceEgpPerLiter),
            maintenanceCostEgpPerKm = profile(vehicleProfile?.maintenanceCostEgpPerKm),
            otherCostEgp = manualValue(manual.otherCostEgp),
            minimumNetPerHourEgp = profile(vehicleProfile?.minimumNetPerHourEgp),
            minimumNetPerKmEgp = profile(vehicleProfile?.minimumNetPerKmEgp)
        )

        return ShiftDecisionCoordinator().evaluate(notification, operations)
    }
}
