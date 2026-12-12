package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile

/**
 * Manual overrides collected by the live decision UI. A non-empty but
 * unparsable value must be represented as (null, MANUAL_ENTRY) so it blocks
 * notification fallback and fails closed.
 */
data class LiveShiftManualInputs(
    val fareOverrideEgp: SourcedValue<Double> = SourcedValue(null, null),
    val fareBasis: SourcedValue<ShiftFareBasis> = SourcedValue(null, null),
    val commissionPercent: SourcedValue<Double> = SourcedValue(null, null),
    val pickupDistanceKm: SourcedValue<Double> = SourcedValue(null, null),
    val tripDistanceKm: SourcedValue<Double> = SourcedValue(null, null),
    val emptyReturnDistanceKm: SourcedValue<Double> = SourcedValue(null, null),
    val durationMinutes: SourcedValue<Double> = SourcedValue(null, null),
    val otherCostEgp: SourcedValue<Double> = SourcedValue(null, null)
)

/**
 * Converts the actual Android notification and encrypted vehicle profile
 * models into the stable shift-domain contract.
 */
object RideOfferShiftAdapter {

    fun notificationFacts(event: RideOfferEvent): NotificationRideOfferFacts {
        val source = ShiftInputSource.NOTIFICATION
        val distanceMeaning = when (event.distanceMeaning) {
            RideDistanceMeaning.TO_PICKUP -> OfferDistanceMeaning.PICKUP_APPROACH
            RideDistanceMeaning.TRIP -> OfferDistanceMeaning.PAID_TRIP
            RideDistanceMeaning.UNKNOWN -> OfferDistanceMeaning.UNKNOWN
        }
        val knownEgpFare = event.fareAmount?.takeIf {
            event.currency == "EGP" && it.isFinite() && it > 0.0
        }
        val knownDistance = event.distanceKm?.takeIf { it.isFinite() && it > 0.0 }

        return NotificationRideOfferFacts(
            offerId = SourcedValue(event.id, source),
            fareEgp = SourcedValue(knownEgpFare, if (knownEgpFare != null) source else null),
            singleDistanceKm = SourcedValue(knownDistance, if (knownDistance != null) source else null),
            distanceMeaning = SourcedValue(distanceMeaning, source),
            // The current notification parser does not extract a reliable duration.
            estimatedDurationMinutes = SourcedValue(null, null)
        )
    }

    fun operationalFacts(
        profile: VehicleOperatingProfile?,
        manual: LiveShiftManualInputs
    ): ShiftOperationalFacts {
        fun profileValue(value: Double?): SourcedValue<Double> =
            SourcedValue(value, if (value != null) ShiftInputSource.VEHICLE_PROFILE else null)

        return ShiftOperationalFacts(
            fareManualOverrideEgp = manual.fareOverrideEgp,
            fareBasis = manual.fareBasis,
            commissionPercent = manual.commissionPercent,
            pickupDistanceManualKm = manual.pickupDistanceKm,
            tripDistanceManualKm = manual.tripDistanceKm,
            emptyReturnDistanceKm = manual.emptyReturnDistanceKm,
            durationManualMinutes = manual.durationMinutes,
            fuelConsumptionLitersPer100Km = profileValue(profile?.fuelConsumptionLitersPer100Km),
            fuelPriceEgpPerLiter = profileValue(profile?.fuelPriceEgpPerLiter),
            maintenanceCostEgpPerKm = profileValue(profile?.maintenanceCostEgpPerKm),
            otherCostEgp = manual.otherCostEgp,
            minimumNetPerHourEgp = profileValue(profile?.minimumNetPerHourEgp),
            minimumNetPerKmEgp = profileValue(profile?.minimumNetPerKmEgp)
        )
    }
}
