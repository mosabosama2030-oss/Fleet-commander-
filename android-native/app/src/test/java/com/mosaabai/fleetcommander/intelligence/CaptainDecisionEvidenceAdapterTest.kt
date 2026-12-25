package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.driving.DrivingPhase
import com.mosaabai.fleetcommander.driving.DrivingTelemetrySnapshot
import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.shift.InMotionZoneEstimate
import com.mosaabai.fleetcommander.shift.ZonePerformanceEvidenceSource
import com.mosaabai.fleetcommander.shift.ZoneRepositionRouteInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class CaptainDecisionEvidenceAdapterTest {
    private val now = 1_000_000_000L

    private fun fullInput() = CaptainDecisionEvidenceInput(
        nowEpochMillis = now,
        telemetry = DrivingTelemetrySnapshot(
            phase = DrivingPhase.SEARCHING_EMPTY,
            shiftId = SHIFT_ID,
            speedKmh = 0.0,
            lastFixEpochMillis = now - 5_000L,
            zoneCellId = "88754e6499fffff",
        ),
        activeShift = ShiftSession(
            id = SHIFT_ID,
            startedAtEpochMillis = now - 60L * 60L * 1_000L,
            endedAtEpochMillis = null,
            accumulatedPauseMillis = 0L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = now - 1_000L,
        ),
        targetNetEgp = 1_000.0,
        actualNetEgp = 300.0,
        remainingMinutes = 240.0,
        remainingKilometers = 100.0,
        vehicleProfile = VehicleOperatingProfile(
            fuelConsumptionLitersPer100Km = 8.0,
            fuelPriceEgpPerLiter = 17.0,
            maintenanceCostEgpPerKm = 0.8,
            rentalMode = com.mosaabai.fleetcommander.operations.VehicleRentalMode.NO_RENT,
            updatedAtEpochMillis = now - 30_000L,
        ),
        timeValueEgpPerHour = 40.0,
        currentZone = InMotionZoneEstimate(
            zoneId = "88754e6499fffff",
            realizedNetPerHourEgp = 120.0,
            realizedNetPerKmEgp = 12.0,
            sampleCount = 5,
            observedAtEpochMillis = now - 30_000L,
            evidenceSource = ZonePerformanceEvidenceSource.OPERATING_WINDOWS,
        ),
        latestOffer = RideOfferEvent(
            id = "offer-1",
            provider = RideProvider.UBER,
            sourcePackage = RideProvider.UBER.packageName,
            receivedAtEpochMillis = now - 2_000L,
            fareAmount = 120.0,
            currency = "EGP",
            distanceKm = 12.0,
            distanceMeaning = RideDistanceMeaning.TRIP,
            pickup = "Nasr City",
            destination = "Heliopolis",
            parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
        ),
        confirmedRoutes = listOf(
            ZoneRepositionRouteInput(
                zoneId = "88754e649bfffff",
                travelDistanceKm = 3.2,
                travelDurationMinutes = 11.0,
                observedAtEpochMillis = now - 10_000L,
            ),
        ),
    )

    @Test
    fun completeCurrentLocalContextIsReadyForDriverReviewOnly() {
        val report = CaptainDecisionEvidenceAdapter.evaluate(fullInput())

        assertEquals(DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW, report.readiness)
        assertTrue(report.evidenceScore >= 0.60)
        assertTrue(report.missingRequiredDimensions.isEmpty())
        assertEquals(DecisionEvidenceSource.GPS_FOREGROUND_SERVICE, selected(report, DecisionEvidenceDimension.GPS_TELEMETRY))
        assertEquals(DecisionEvidenceSource.LOCAL_OPERATIONAL_CONTEXT, selected(report, DecisionEvidenceDimension.SHIFT_STATE))
        assertEquals(DecisionEvidenceSource.LOCAL_OPERATIONAL_CONTEXT, selected(report, DecisionEvidenceDimension.VEHICLE_PROFILE))
        assertEquals(DecisionEvidenceSource.ENCRYPTED_LOCAL_STORE, selected(report, DecisionEvidenceDimension.ZONE_HISTORY))
        assertEquals(DecisionEvidenceSource.DRIVER_CONFIRMED_ROUTE, selected(report, DecisionEvidenceDimension.CONFIRMED_ROUTE))
        assertEquals(DecisionEvidenceSource.LOCAL_OFFER_PIPELINE, selected(report, DecisionEvidenceDimension.OFFER))
    }

    @Test
    fun missingActiveShiftBlocksEvidenceReadiness() {
        val report = CaptainDecisionEvidenceAdapter.evaluate(fullInput().copy(activeShift = null))

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertTrue(DecisionEvidenceDimension.SHIFT_STATE in report.missingRequiredDimensions)
    }

    @Test
    fun staleGpsFixIsReportedAsStaleAndBlocksEvidenceReadiness() {
        val input = fullInput().copy(
            telemetry = fullInput().telemetry.copy(lastFixEpochMillis = now - 60_000L),
        )
        val report = CaptainDecisionEvidenceAdapter.evaluate(input)

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertEquals(
            DecisionEvidenceDimensionStatus.STALE,
            dimension(report, DecisionEvidenceDimension.GPS_TELEMETRY).status,
        )
    }

    @Test
    fun optionalMissingRouteDoesNotBlockButIsVisibleInReport() {
        val report = CaptainDecisionEvidenceAdapter.evaluate(fullInput().copy(confirmedRoutes = emptyList()))

        assertTrue(report.readiness != DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE)
        val route = dimension(report, DecisionEvidenceDimension.CONFIRMED_ROUTE)
        assertFalse(route.required)
        assertEquals(DecisionEvidenceDimensionStatus.MISSING, route.status)
    }

    @Test
    fun blendedFuelProfileIsAcceptedWithoutLiquidFuelConsumptionFields() {
        val dualFuelProfile = VehicleOperatingProfile(
            blendedFuelCostEgpPerKm = 1.50,
            maintenanceCostEgpPerKm = 0.8,
            rentalMode = com.mosaabai.fleetcommander.operations.VehicleRentalMode.NO_RENT,
            updatedAtEpochMillis = now - 30_000L,
        )
        val report = CaptainDecisionEvidenceAdapter.evaluate(
            fullInput().copy(vehicleProfile = dualFuelProfile),
        )

        assertEquals(DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW, report.readiness)
        assertEquals(
            DecisionEvidenceDimensionStatus.AVAILABLE,
            dimension(report, DecisionEvidenceDimension.VEHICLE_PROFILE).status,
        )
        assertEquals(
            DecisionEvidenceSource.LOCAL_OPERATIONAL_CONTEXT,
            selected(report, DecisionEvidenceDimension.VEHICLE_PROFILE),
        )
    }

    @Test
    fun invalidBlendedFuelCostCannotSatisfyVehicleEvidence() {
        val invalidDualFuelProfile = VehicleOperatingProfile(
            blendedFuelCostEgpPerKm = Double.NaN,
            maintenanceCostEgpPerKm = 0.8,
            rentalMode = com.mosaabai.fleetcommander.operations.VehicleRentalMode.NO_RENT,
            updatedAtEpochMillis = now - 30_000L,
        )
        val report = CaptainDecisionEvidenceAdapter.evaluate(
            fullInput().copy(vehicleProfile = invalidDualFuelProfile),
        )

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertEquals(
            DecisionEvidenceDimensionStatus.MISSING,
            dimension(report, DecisionEvidenceDimension.VEHICLE_PROFILE).status,
        )
    }

    @Test
    fun completeFuelAndMaintenanceWithoutExplicitRentalModeIsNotCompleteVehicleEvidence() {
        val profileWithoutRentalSelection = VehicleOperatingProfile(
            blendedFuelCostEgpPerKm = 1.50,
            maintenanceCostEgpPerKm = 0.8,
            updatedAtEpochMillis = now - 30_000L,
        )
        val report = CaptainDecisionEvidenceAdapter.evaluate(
            fullInput().copy(vehicleProfile = profileWithoutRentalSelection),
        )

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertEquals(
            DecisionEvidenceDimensionStatus.MISSING,
            dimension(report, DecisionEvidenceDimension.VEHICLE_PROFILE).status,
        )
    }

    @Test
    fun incompleteVehicleInputsDoNotPretendToBeZeroOrAvailable() {
        val incomplete = fullInput().copy(
            vehicleProfile = fullInput().vehicleProfile!!.copy(fuelPriceEgpPerLiter = null),
        )
        val report = CaptainDecisionEvidenceAdapter.evaluate(incomplete)

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertTrue(DecisionEvidenceDimension.VEHICLE_PROFILE in report.missingRequiredDimensions)
    }

    @Test
    fun expiredOfferAndRouteRemainStaleEvidenceRatherThanFreshSamples() {
        val input = fullInput().copy(
            latestOffer = fullInput().latestOffer!!.copy(receivedAtEpochMillis = now - 180_000L),
            confirmedRoutes = listOf(
                fullInput().confirmedRoutes.single().copy(observedAtEpochMillis = now - 180_000L),
            ),
        )
        val report = CaptainDecisionEvidenceAdapter.evaluate(input)

        assertEquals(DecisionEvidenceDimensionStatus.STALE, dimension(report, DecisionEvidenceDimension.OFFER).status)
        assertEquals(DecisionEvidenceDimensionStatus.STALE, dimension(report, DecisionEvidenceDimension.CONFIRMED_ROUTE).status)
    }

    private fun selected(
        report: DecisionEvidenceFusionReport,
        dimension: DecisionEvidenceDimension,
    ) = dimension(report, dimension).selectedSource

    private fun dimension(
        report: DecisionEvidenceFusionReport,
        dimension: DecisionEvidenceDimension,
    ) = report.dimensions.single { it.dimension == dimension }

    private companion object {
        const val SHIFT_ID = "11111111-1111-4111-8111-111111111111"
    }
}
