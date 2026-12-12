package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent

/**
 * Converts the existing encrypted-inbox notification model into the shift
 * coordinator's typed facts without guessing currency or distance semantics.
 */
object RideOfferShiftFactMapper {

    fun map(event: RideOfferEvent): NotificationRideOfferFacts {
        val fare = if (event.currency.equals("EGP", ignoreCase = true)) {
            event.fareAmount?.let { amount ->
                SourcedValue(amount, ShiftInputSource.NOTIFICATION)
            } ?: SourcedValue(null, null)
        } else {
            SourcedValue(null, null)
        }

        val meaning = when (event.distanceMeaning) {
            RideDistanceMeaning.TO_PICKUP -> OfferDistanceMeaning.PICKUP_APPROACH
            RideDistanceMeaning.TRIP -> OfferDistanceMeaning.PAID_TRIP
            RideDistanceMeaning.UNKNOWN -> OfferDistanceMeaning.UNKNOWN
        }

        val distance = event.distanceKm?.let {
            SourcedValue(it, ShiftInputSource.NOTIFICATION)
        } ?: SourcedValue(null, null)

        return NotificationRideOfferFacts(
            offerId = SourcedValue(event.id, ShiftInputSource.NOTIFICATION),
            fareEgp = fare,
            singleDistanceKm = distance,
            distanceMeaning = SourcedValue(meaning, ShiftInputSource.NOTIFICATION),
            // The existing notification model/parser does not provide duration.
            estimatedDurationMinutes = SourcedValue(null, null)
        )
    }
}
