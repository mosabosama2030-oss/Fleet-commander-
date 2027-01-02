package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent

/**
 * Converts the existing encrypted-inbox notification model into the shift
 * coordinator's typed facts without guessing currency or distance semantics.
 */
object RideOfferShiftFactMapper {

    fun map(event: RideOfferEvent): NotificationRideOfferFacts {
        val fare: SourcedValue<Double> = if (event.currency.equals("EGP", ignoreCase = true)) {
            event.fareAmount?.let { amount ->
                SourcedValue<Double>(amount, ShiftInputSource.NOTIFICATION)
            } ?: SourcedValue<Double>(null, null)
        } else {
            SourcedValue<Double>(null, null)
        }

        val meaning = when (event.distanceMeaning) {
            RideDistanceMeaning.TO_PICKUP -> OfferDistanceMeaning.PICKUP_APPROACH
            RideDistanceMeaning.TRIP -> OfferDistanceMeaning.PAID_TRIP
            RideDistanceMeaning.UNKNOWN -> OfferDistanceMeaning.UNKNOWN
        }

        val distance: SourcedValue<Double> = event.distanceKm?.let {
            SourcedValue<Double>(it, ShiftInputSource.NOTIFICATION)
        } ?: SourcedValue<Double>(null, null)

        return NotificationRideOfferFacts(
            offerId = SourcedValue(event.id, ShiftInputSource.NOTIFICATION),
            fareEgp = fare,
            singleDistanceKm = distance,
            distanceMeaning = SourcedValue(meaning, ShiftInputSource.NOTIFICATION),
            // The parser now reads the trip duration from the offer card itself.
            estimatedDurationMinutes = event.tripDurationMinutes
                ?.let { SourcedValue(it, ShiftInputSource.NOTIFICATION) }
                ?: SourcedValue(null, null),
            pickupEtaMinutes = event.pickupEtaMinutes
                ?.let { SourcedValue(it, ShiftInputSource.NOTIFICATION) }
                ?: SourcedValue(null, null),
            tripDistanceKm = event.tripDistanceKm
                ?.let { SourcedValue(it, ShiftInputSource.NOTIFICATION) }
                ?: SourcedValue(null, null),
            pickupDistanceKm = event.pickupDistanceKm
                ?.let { SourcedValue(it, ShiftInputSource.NOTIFICATION) }
                ?: SourcedValue(null, null),
        )
    }
}
