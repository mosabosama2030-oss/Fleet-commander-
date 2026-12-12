package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile

/**
 * Explicit values entered in the live decision panel.
 * Null means the driver has not supplied that value.
 */
data class ShiftManualDecisionInputs(
    val fareOverrideEgp: Double? = null,
    val fareBasis: ShiftFareBasis? = null,
    val commissionPercent: Double? = null,
    val pickupDistanceOverrideKm: Double? = null,
    val tripDistanceOverrideKm: Double? = null,
    val emptyReturnDistanceKm: Double? = null,
    val durationMinutes: Double? = null,
    val otherCostsEgp: Double? = null
)

data class ShiftDecisionFacts(
    val notification: NotificationRideOfferFacts,
    val operations: ShiftOperationalFacts
)

/**
 * Maps the repository's concrete parsed notification and local vehicle profile
 * into the typed domain contract. No values are guessed or defaulted to zero.
 */
object ShiftDecisionFactsMapper {

    fun map(
        offer: RideOfferEvent,
        profile: VehicleOperatingProfile?,
        manual: ShiftManualDecisionInputs
    ): ShiftDecisionFacts {
        val fareFromNotification: SourcedValue<Double> = if (offer.currency == "EGP") {
            sourced(offer.fareAmount, ShiftInputSource.NOTIFICATION)
        } else {
            SourcedValue(null, null)
        }

        val notificationDistanceMeaning = when (offer.distanceMeaning) {
            RideDistanceMeaning.UNKNOWN -> OfferDistanceMeaning.UNKNOWN
            RideDistanceMeaning.TO_PICKUP -> OfferDistanceMeaning.PICKUP_APPROACH
            RideDistanceMeaning.TRIP -> OfferDistanceMeaning.PAID_TRIP
        }

        val notificationFacts = NotificationRideOfferFacts(
            offerId = sourced(offer.id, ShiftInputSource.NOTIFICATION),
            fareEgp = fareFromNotification,
            singleDistanceKm = sourced(offer.distanceKm, ShiftInputSource.NOTIFICATION),
            distanceMeaning = sourced(
                notificationDistanceMeaning,
                ShiftInputSource.NOTIFICATION
            ),
            // Current RideOfferEvent schema does not carry a duration estimate.
            estimatedDurationMinutes = SourcedValue(null, null)
        )

        val profileSource = ShiftInputSource.VEHICLE_PROFILE
        val manualSource = ShiftInputSource.MANUAL_ENTRY
        val operationsFacts = ShiftOperationalFacts(
            fareManualOverrideEgp = sourced(manual.fareOverrideEgp, manualSource),
            fareBasis = sourced(manual.fareBasis, manualSource),
            commissionPercent = sourced(manual.commissionPercent, manualSource),
            pickupDistanceManualKm = sourced(manual.pickupDistanceOverrideKm, manualSource),
            tripDistanceManualKm = sourced(manual.tripDistanceOverrideKm, manualSource),
            emptyReturnDistanceKm = sourced(manual.emptyReturnDistanceKm, manualSource),
            durationManualMinutes = sourced(manual.durationMinutes, manualSource),
            fuelConsumptionLitersPer100Km = sourced(
                profile?.fuelConsumptionLitersPer100Km,
                profileSource
            ),
            fuelPriceEgpPerLiter = sourced(profile?.fuelPriceEgpPerLiter, profileSource),
            maintenanceCostEgpPerKm = sourced(
                profile?.maintenanceCostEgpPerKm,
                profileSource
            ),
            otherCostEgp = sourced(manual.otherCostsEgp, manualSource),
            minimumNetPerHourEgp = sourced(
                profile?.minimumNetPerHourEgp,
                profileSource
            ),
            minimumNetPerKmEgp = sourced(
                profile?.minimumNetPerKmEgp,
                profileSource
            )
        )

        return ShiftDecisionFacts(notificationFacts, operationsFacts)
    }

    private fun <T> sourced(value: T?, source: ShiftInputSource): SourcedValue<T> =
        SourcedValue(value = value, source = if (value == null) null else source)
}
