package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.ShiftSessionRules
import com.mosaabai.fleetcommander.driving.DrivingTelemetrySnapshot
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationEngine
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationStatus
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.shift.InMotionZoneEstimate
import com.mosaabai.fleetcommander.shift.ZoneRepositionRouteInput

/**
 * Current, local-only evidence inputs assembled by the driving screen.
 *
 * This adapter describes the evidence available to the captain; it does not replace
 * economics, GPS, phase-priority, or reposition safety gates.
 */
data class CaptainDecisionEvidenceInput(
    val nowEpochMillis: Long,
    val telemetry: DrivingTelemetrySnapshot,
    val activeShift: ShiftSession?,
    val targetNetEgp: Double?,
    val actualNetEgp: Double?,
    val remainingMinutes: Double?,
    val remainingKilometers: Double?,
    val vehicleProfile: VehicleOperatingProfile?,
    val timeValueEgpPerHour: Double?,
    val currentZone: InMotionZoneEstimate?,
    val latestOffer: RideOfferEvent?,
    val confirmedRoutes: List<ZoneRepositionRouteInput>,
)

object CaptainDecisionEvidenceAdapter {
    const val MAX_GPS_AGE_MILLIS = 30_000L
    const val MAX_SHIFT_STATE_AGE_MILLIS = 12L * 60L * 60L * 1_000L
    const val MAX_VEHICLE_PROFILE_AGE_MILLIS = 365L * 24L * 60L * 60L * 1_000L
    const val MAX_ZONE_HISTORY_AGE_MILLIS = 15L * 60L * 1_000L
    const val MAX_ROUTE_AGE_MILLIS = 2L * 60L * 1_000L
    const val MAX_OFFER_AGE_MILLIS = 90_000L

    fun evaluate(input: CaptainDecisionEvidenceInput): DecisionEvidenceFusionReport {
        require(input.nowEpochMillis > 0L) { "nowEpochMillis must be positive" }
        val observations = buildList {
            addGpsEvidence(input)?.let { add(it) }
            addShiftEvidence(input)?.let { add(it) }
            addVehicleEvidence(input)?.let { add(it) }
            addZoneEvidence(input)?.let { add(it) }
            addAll(routeEvidence(input))
            addOfferEvidence(input)?.let(::add)
        }

        val requirements = listOf(
            DecisionEvidenceRequirement(
                dimension = DecisionEvidenceDimension.GPS_TELEMETRY,
                maximumAgeMillis = MAX_GPS_AGE_MILLIS,
                minimumSamples = 1,
                weight = 1.5,
            ),
            DecisionEvidenceRequirement(
                dimension = DecisionEvidenceDimension.SHIFT_STATE,
                maximumAgeMillis = MAX_SHIFT_STATE_AGE_MILLIS,
                minimumSamples = 1,
                weight = 1.5,
            ),
            DecisionEvidenceRequirement(
                dimension = DecisionEvidenceDimension.VEHICLE_PROFILE,
                maximumAgeMillis = MAX_VEHICLE_PROFILE_AGE_MILLIS,
                minimumSamples = 1,
                weight = 1.0,
            ),
            DecisionEvidenceRequirement(
                dimension = DecisionEvidenceDimension.ZONE_HISTORY,
                maximumAgeMillis = MAX_ZONE_HISTORY_AGE_MILLIS,
                minimumSamples = MINIMUM_ZONE_SAMPLES,
                weight = 1.5,
            ),
            DecisionEvidenceRequirement(
                dimension = DecisionEvidenceDimension.CONFIRMED_ROUTE,
                maximumAgeMillis = MAX_ROUTE_AGE_MILLIS,
                minimumSamples = 1,
                weight = 0.8,
                required = false,
            ),
            DecisionEvidenceRequirement(
                dimension = DecisionEvidenceDimension.OFFER,
                maximumAgeMillis = MAX_OFFER_AGE_MILLIS,
                minimumSamples = 1,
                weight = 0.7,
                required = false,
            ),
        )

        return DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = input.nowEpochMillis,
            observations = observations,
            requirements = requirements,
            minimumScoreForDriverReview = MINIMUM_SCORE_FOR_DRIVER_REVIEW,
        )
    }

    private fun addGpsEvidence(input: CaptainDecisionEvidenceInput): DecisionEvidenceObservation? {
        val telemetry = input.telemetry
        val fixAt = telemetry.lastFixEpochMillis ?: return null
        if (telemetry.zoneCellId.isNullOrBlank()) return null
        // The fusion engine classifies stale/future timestamps so the UI can explain
        // the exact blocker instead of collapsing every rejected fix into "missing".
        val speed = telemetry.speedKmh
        val speedKnown = speed != null && speed.isFinite() && speed >= 0.0
        return DecisionEvidenceObservation(
            dimension = DecisionEvidenceDimension.GPS_TELEMETRY,
            source = DecisionEvidenceSource.GPS_FOREGROUND_SERVICE,
            observedAtEpochMillis = fixAt,
            completeness = if (speedKnown) 1.0 else 0.8,
            sampleCount = 1,
        )
    }

    private fun addShiftEvidence(input: CaptainDecisionEvidenceInput): DecisionEvidenceObservation? {
        val shift = input.activeShift ?: return null
        val isCurrentAndActive = runCatching {
            ShiftSessionRules.validate(shift)
            shift.endedAtEpochMillis == null && shift.pauseStartedAtEpochMillis == null
        }.getOrDefault(false)
        if (!isCurrentAndActive) return null

        val target = input.targetNetEgp ?: return null
        val actual = input.actualNetEgp ?: return null
        val minutes = input.remainingMinutes ?: return null
        val kilometers = input.remainingKilometers ?: return null
        if (!target.isFinite() || target < 0.0 || !actual.isFinite() ||
            !minutes.isFinite() || minutes <= 0.0 ||
            !kilometers.isFinite() || kilometers <= 0.0
        ) return null

        return DecisionEvidenceObservation(
            dimension = DecisionEvidenceDimension.SHIFT_STATE,
            source = DecisionEvidenceSource.LOCAL_OPERATIONAL_CONTEXT,
            observedAtEpochMillis = shift.lastTransitionAtEpochMillis,
            completeness = 1.0,
            sampleCount = 1,
        )
    }

    private fun addVehicleEvidence(input: CaptainDecisionEvidenceInput): DecisionEvidenceObservation? {
        val profile = input.vehicleProfile ?: return null
        val blendedFuelCost = profile.blendedFuelCostEgpPerKm
        val fuelConsumption = profile.fuelConsumptionLitersPer100Km
        val fuelPrice = profile.fuelPriceEgpPerLiter
        val maintenance = profile.maintenanceCostEgpPerKm
        val timeValue = input.timeValueEgpPerHour

        // A measured/planned blended EGP-per-km value is a complete fuel basis
        // for dual-fuel vehicles; do not require a fictitious litres/100-km pair.
        // When no blended value exists, both legacy liquid-fuel fields are required.
        val fuelEvidenceValid = if (blendedFuelCost != null) {
            blendedFuelCost.isFinite() && blendedFuelCost in 0.0..10_000.0
        } else {
            fuelConsumption?.let { it.isFinite() && it in 1.0..50.0 } == true &&
                fuelPrice?.let { it.isFinite() && it in 0.01..10_000.0 } == true
        }
        val maintenanceEvidenceValid = maintenance?.let { it.isFinite() && it in 0.0..1_000.0 } == true
        val timeValueEvidenceValid = timeValue?.let { it.isFinite() && it in 0.0..100_000.0 } == true
        // Match the rental gate used by offer and in-motion economics. An unset
        // mode is missing evidence; zero rent needs an explicit NO_RENT declaration.
        val rentalEvidenceValid = VehicleRentalAllocationEngine.rate(profile).status in setOf(
            VehicleRentalAllocationStatus.READY,
            VehicleRentalAllocationStatus.NO_RENT_CONFIRMED,
        )
        if (profile.updatedAtEpochMillis <= 0L ||
            !fuelEvidenceValid ||
            !maintenanceEvidenceValid ||
            !timeValueEvidenceValid ||
            !rentalEvidenceValid
        ) return null

        return DecisionEvidenceObservation(
            dimension = DecisionEvidenceDimension.VEHICLE_PROFILE,
            source = DecisionEvidenceSource.LOCAL_OPERATIONAL_CONTEXT,
            observedAtEpochMillis = profile.updatedAtEpochMillis,
            completeness = 1.0,
            sampleCount = 1,
        )
    }

    private fun addZoneEvidence(input: CaptainDecisionEvidenceInput): DecisionEvidenceObservation? {
        val zone = input.currentZone ?: return null
        if (zone.zoneId.isBlank() || zone.observedAtEpochMillis <= 0L ||
            !zone.realizedNetPerHourEgp.isFinite() ||
            !zone.realizedNetPerKmEgp.isFinite() ||
            zone.sampleCount <= 0
        ) return null

        return DecisionEvidenceObservation(
            dimension = DecisionEvidenceDimension.ZONE_HISTORY,
            source = DecisionEvidenceSource.ENCRYPTED_LOCAL_STORE,
            observedAtEpochMillis = zone.observedAtEpochMillis,
            completeness = 1.0,
            sampleCount = zone.sampleCount,
        )
    }

    private fun routeEvidence(input: CaptainDecisionEvidenceInput): List<DecisionEvidenceObservation> =
        input.confirmedRoutes.mapNotNull { route ->
            val observedAt = route.observedAtEpochMillis ?: return@mapNotNull null
            val distance = route.travelDistanceKm ?: return@mapNotNull null
            val duration = route.travelDurationMinutes ?: return@mapNotNull null
            if (route.zoneId.isBlank() || !distance.isFinite() || distance <= 0.0 ||
                !duration.isFinite() || duration <= 0.0 ||
                observedAt <= 0L
            ) return@mapNotNull null

            DecisionEvidenceObservation(
                dimension = DecisionEvidenceDimension.CONFIRMED_ROUTE,
                source = DecisionEvidenceSource.DRIVER_CONFIRMED_ROUTE,
                observedAtEpochMillis = observedAt,
                completeness = 1.0,
                sampleCount = 1,
            )
        }

    private fun addOfferEvidence(input: CaptainDecisionEvidenceInput): DecisionEvidenceObservation? {
        val offer = input.latestOffer ?: return null
        if (offer.id.isBlank() || offer.sourcePackage != offer.provider.packageName ||
            offer.receivedAtEpochMillis < 0L
        ) return null

        val completenessFields = listOf(
            offer.fareAmount?.let { it.isFinite() && it > 0.0 } == true,
            offer.currency?.isNotBlank() == true,
            offer.distanceKm?.let { it.isFinite() && it > 0.0 } == true,
            offer.distanceMeaning != com.mosaabai.fleetcommander.notifications.RideDistanceMeaning.UNKNOWN,
            !offer.pickup.isNullOrBlank(),
            !offer.destination.isNullOrBlank(),
        )
        val completeness = completenessFields.count { it }.toDouble() / completenessFields.size
        return DecisionEvidenceObservation(
            dimension = DecisionEvidenceDimension.OFFER,
            source = DecisionEvidenceSource.LOCAL_OFFER_PIPELINE,
            observedAtEpochMillis = offer.receivedAtEpochMillis,
            completeness = completeness,
            sampleCount = 1,
        )
    }

    private const val MINIMUM_ZONE_SAMPLES = 5
    private const val MINIMUM_SCORE_FOR_DRIVER_REVIEW = 0.60
}
