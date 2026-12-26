package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.InMotionAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingTelemetryCoreTest {
    private fun fakeCellIndexer(
        latitude: Double,
        longitude: Double,
        resolution: Int,
    ): String = resolution.toString() + "a".repeat(14)

    @Test
    fun newShiftPreservesH3ResolutionButClearsPreviousCellAndDwell() {
        val previous = DrivingTelemetrySnapshot(
            phase = DrivingPhase.SEARCHING_EMPTY,
            shiftId = "old-shift",
            zoneCellId = "8" + "a".repeat(14),
            zoneResolution = 9,
            zoneEnteredAtEpochMillis = 1_000L,
        )

        val reset = previous.forNewShift("new-shift", 2_000L)

        assertEquals("new-shift", reset.shiftId)
        assertEquals(9, reset.zoneResolution)
        assertEquals(null, reset.zoneCellId)
        assertEquals(null, reset.zoneEnteredAtEpochMillis)
        assertEquals(0.0, reset.accumulatedDistanceMeters, 0.0)
        assertEquals(DrivingPhase.UNKNOWN, reset.phase)
    }

    @Test
    fun firstFixEstablishesAnchorWithoutInventingDistance() {
        val accumulator = LocationAccumulator()
        val result = accumulator.accept(point(30.0, 31.0, 1_000L))

        assertEquals(LocationFixDisposition.ACCEPTED_FIRST_FIX, result.disposition)
        assertEquals(0.0, result.snapshot.accumulatedDistanceMeters, 0.0)
        assertEquals(1_000L, result.snapshot.lastFixEpochMillis)
    }

    @Test
    fun accurateSequentialFixesAccumulatePlausibleDistance() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 1_000L))
        val result = accumulator.accept(point(30.0, 31.00104, 6_000L))

        assertEquals(LocationFixDisposition.ACCEPTED_WITH_DISTANCE, result.disposition)
        assertTrue(result.snapshot.accumulatedDistanceMeters in 90.0..110.0)
        assertEquals(36.0, result.snapshot.speedKmh!!, 0.01)
    }

    @Test
    fun poorAccuracyFixIsRejectedWithoutChangingTheDistanceAnchor() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 1_000L))
        val inaccurate = accumulator.accept(point(30.0, 31.001, 6_000L, accuracy = 80.0))

        assertEquals(LocationFixDisposition.REJECTED_INACCURATE, inaccurate.disposition)
        assertEquals(0.0, inaccurate.snapshot.accumulatedDistanceMeters, 0.0)
        assertEquals(1_000L, inaccurate.snapshot.lastFixEpochMillis)
    }

    @Test
    fun nonMonotonicTimestampIsRejected() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 2_000L))
        val result = accumulator.accept(point(30.0, 31.0001, 1_500L))

        assertEquals(LocationFixDisposition.REJECTED_NON_MONOTONIC, result.disposition)
        assertEquals(2_000L, result.snapshot.lastFixEpochMillis)
    }

    @Test
    fun implausibleGpsJumpIsRejected() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 1_000L))
        val result = accumulator.accept(point(30.1, 31.1, 2_000L))

        assertEquals(LocationFixDisposition.REJECTED_IMPLAUSIBLE_JUMP, result.disposition)
        assertEquals(0.0, result.snapshot.accumulatedDistanceMeters, 0.0)
    }

    @Test
    fun repeatedSlowMovementAccumulatesAcrossSmallGpsSteps() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 1_000L))
        accumulator.accept(point(30.0, 31.00005, 6_000L))
        val result = accumulator.accept(point(30.0, 31.00010, 11_000L))

        assertEquals(LocationFixDisposition.ACCEPTED_WITH_DISTANCE, result.disposition)
        assertTrue(result.snapshot.accumulatedDistanceMeters in 9.0..12.0)
    }

    @Test
    fun derivesSpeedFromGpsWhenProviderDoesNotSupplySpeed() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 1_000L, speedMetersPerSecond = null))
        val result = accumulator.accept(
            point(30.0, 31.00104, 6_000L, speedMetersPerSecond = null)
        )

        assertTrue(result.snapshot.speedKmh != null)
        assertTrue(result.snapshot.speedKmh!! in 65.0..80.0)
    }

    @Test
    fun smallGpsJitterDoesNotAccumulateDistance() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 1_000L))
        val result = accumulator.accept(point(30.0, 31.00003, 6_000L))

        assertEquals(LocationFixDisposition.ACCEPTED_WITHOUT_DISTANCE, result.disposition)
        assertEquals(0.0, result.snapshot.accumulatedDistanceMeters, 0.0)
    }

    @Test
    fun updatedShiftBudgetSurvivesSubsequentGpsFixes() {
        val accumulator = LocationAccumulator()
        val budget = DrivingShiftBudget(
            targetNetEgp = 1_000.0,
            plannedMinutes = 360.0,
            maximumShiftKilometers = 180.0,
            distanceBeforeTrackingKm = 5.0,
            actualNetOverrideEgp = 250.0
        )
        accumulator.setShiftBudget(budget)
        accumulator.accept(point(30.0, 31.0, 1_000L))
        val result = accumulator.accept(point(30.0, 31.00104, 6_000L))

        assertEquals(budget, result.snapshot.shiftBudget)
    }

    @Test
    fun acceptedGpsFixProducesOnlyAValidH3CellToken() {
        val accumulator = LocationAccumulator(zoneCellIndexer = ::fakeCellIndexer)
        val result = accumulator.accept(point(30.0444, 31.2357, System.currentTimeMillis()))

        assertTrue(H3ZoneCellAdapter.isCellAddress(result.snapshot.zoneCellId))
        assertEquals(H3ZoneCellAdapter.DEFAULT_RESOLUTION, result.snapshot.zoneResolution)
        assertEquals(null, result.snapshot.zoneEnteredAtEpochMillis)
    }

    @Test
    fun searchDwellStartsOnFirstCellFixAndPersistsWhileCellIsUnchanged() {
        val now = System.currentTimeMillis()
        val accumulator = LocationAccumulator(zoneCellIndexer = ::fakeCellIndexer)
        accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY)
        val first = accumulator.accept(point(30.0444, 31.2357, now))
        val cell = first.snapshot.zoneCellId
        assertTrue(H3ZoneCellAdapter.isCellAddress(cell))
        assertEquals(now, first.snapshot.zoneEnteredAtEpochMillis)

        val second = accumulator.accept(point(30.0444, 31.2357, now + 5_000L))
        assertEquals(cell, second.snapshot.zoneCellId)
        assertEquals(now, second.snapshot.zoneEnteredAtEpochMillis)
    }

    @Test
    fun changingH3ResolutionRecalculatesCellAndClearsPriorSearchDwell() {
        val now = System.currentTimeMillis()
        val accumulator = LocationAccumulator(zoneCellIndexer = ::fakeCellIndexer)
        accumulator.accept(point(30.0444, 31.2357, now))
        val changed = accumulator.setZoneResolution(9)

        assertEquals(9, changed.zoneResolution)
        assertTrue(H3ZoneCellAdapter.isCellAddress(changed.zoneCellId))
        assertEquals(null, changed.zoneEnteredAtEpochMillis)

        val next = accumulator.accept(point(30.0444, 31.2357, now + 5_000L))
        assertTrue(H3ZoneCellAdapter.isCellAddress(next.snapshot.zoneCellId))
        assertEquals(9, next.snapshot.zoneResolution)
    }

    @Test
    fun h3AdapterSupportsConfiguredResolutionsSevenThroughNine() {
        val cells = (7..9).mapNotNull { resolution ->
            H3ZoneCellAdapter.cellAddress(30.0444, 31.2357, resolution, ::fakeCellIndexer)
        }
        assertEquals(3, cells.size)
        assertTrue(cells.all(H3ZoneCellAdapter::isCellAddress))
        assertEquals(3, cells.distinct().size)
    }

    @Test
    fun h3AdapterRejectsInvalidCoordinatesAndUnsupportedResolutions() {
        assertEquals(null, H3ZoneCellAdapter.cellAddress(91.0, 31.0, 8, ::fakeCellIndexer))
        assertEquals(null, H3ZoneCellAdapter.cellAddress(30.0, 181.0, 8, ::fakeCellIndexer))
        assertEquals(null, H3ZoneCellAdapter.cellAddress(30.0, 31.0, 6, ::fakeCellIndexer))
    }

    @Test
    fun passengerPhaseIsExplicitAndAlwaysContinuesCurrentRide() {
        val telemetry = DrivingTelemetrySnapshot(
            phase = DrivingPhase.PASSENGER_ONBOARD,
            speedKmh = 22.0,
            lastFixEpochMillis = 10_000L
        )
        val decision = LiveDrivingDecisionAdapter().evaluate(
            telemetry,
            LiveShiftDecisionInputs(
                targetNetEgp = 1_000.0,
                actualNetEgp = 400.0,
                remainingMinutes = 90.0,
                remainingKilometers = 60.0,
                vehicleCosts = null
            ),
            nowEpochMillis = 15_000L
        )

        assertEquals(InMotionAction.CONTINUE_PASSENGER_TRIP, decision.action)
        assertFalse(decision.automaticRideActionPerformed)
    }

    @Test
    fun unknownPhaseIsNotGuessedFromSpeed() {
        val telemetry = DrivingTelemetrySnapshot(
            phase = DrivingPhase.UNKNOWN,
            speedKmh = 0.0,
            lastFixEpochMillis = 10_000L
        )
        val decision = LiveDrivingDecisionAdapter().evaluate(
            telemetry,
            LiveShiftDecisionInputs(1_000.0, 200.0, 90.0, 60.0, null),
            nowEpochMillis = 15_000L
        )

        assertEquals(InMotionAction.NEEDS_DATA, decision.action)
        assertEquals(DrivingPhase.UNKNOWN.name, decision.phase.name)
    }

    @Test
    fun shiftBudgetAcceptsExplicitZeroActualNetAndOptionalValues() {
        val budget = DrivingShiftBudget(
            targetNetEgp = 1_000.0,
            plannedMinutes = 360.0,
            maximumShiftKilometers = 180.0,
            distanceBeforeTrackingKm = 0.0,
            actualNetOverrideEgp = 0.0
        )

        assertTrue(budget.isValid())
    }

    @Test
    fun shiftBudgetAllowsRealizedNetLossButRejectsInvalidTargetsAndValues() {
        assertTrue(
            DrivingShiftBudget(
                targetNetEgp = 1_000.0,
                plannedMinutes = 360.0,
                maximumShiftKilometers = 180.0,
                distanceBeforeTrackingKm = 0.0,
                actualNetOverrideEgp = -1.0
            ).isValid()
        )
        assertFalse(
            DrivingShiftBudget(
                targetNetEgp = -1.0,
                plannedMinutes = 360.0,
                maximumShiftKilometers = 180.0,
                distanceBeforeTrackingKm = 0.0
            ).isValid()
        )
        assertFalse(
            DrivingShiftBudget(
                targetNetEgp = Double.NaN,
                plannedMinutes = 360.0,
                maximumShiftKilometers = 180.0,
                distanceBeforeTrackingKm = 0.0
            ).isValid()
        )
        assertFalse(
            DrivingShiftBudget(
                targetNetEgp = 1_000.0,
                plannedMinutes = 0.0,
                maximumShiftKilometers = 180.0,
                distanceBeforeTrackingKm = 0.0
            ).isValid()
        )
        assertFalse(
            DrivingShiftBudget(
                targetNetEgp = 1_000.0,
                plannedMinutes = 360.0,
                maximumShiftKilometers = -2.0,
                distanceBeforeTrackingKm = 0.0
            ).isValid()
        )
    }

    @Test
    fun shiftBudgetRejectsNegativeDistanceAndInvalidOptionalTimeOrPickupValues() {
        assertFalse(
            DrivingShiftBudget(
                targetNetEgp = 1_000.0,
                plannedMinutes = 360.0,
                maximumShiftKilometers = 180.0,
                distanceBeforeTrackingKm = -0.1
            ).isValid()
        )
        assertFalse(
            DrivingShiftBudget(
                targetNetEgp = 1_000.0,
                plannedMinutes = 360.0,
                maximumShiftKilometers = 180.0,
                distanceBeforeTrackingKm = 0.0,
                timeValueEgpPerHour = 0.0
            ).isValid()
        )
        assertFalse(
            DrivingShiftBudget(
                targetNetEgp = 1_000.0,
                plannedMinutes = 360.0,
                maximumShiftKilometers = 180.0,
                distanceBeforeTrackingKm = 0.0,
                pickupRemainingKm = -1.0
            ).isValid()
        )
    }

    @Test
    fun longSamplingGapReanchorsWithoutInventingStraightLineDistance() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 1_000L))

        val afterGap = accumulator.accept(point(30.0, 31.001, 121_000L))

        assertEquals(LocationFixDisposition.ACCEPTED_AFTER_GAP, afterGap.disposition)
        assertEquals(0.0, afterGap.snapshot.accumulatedDistanceMeters, 0.0)
        assertEquals(1, afterGap.snapshot.unobservedGapCount)
        assertEquals(null, afterGap.snapshot.shiftBudget.gpsGapDistanceCorrectionKm)
        assertEquals(121_000L, afterGap.snapshot.lastFixEpochMillis)

        val resumed = accumulator.accept(point(30.0, 31.0015, 126_000L))
        assertEquals(LocationFixDisposition.ACCEPTED_WITH_DISTANCE, resumed.disposition)
        assertTrue(resumed.snapshot.accumulatedDistanceMeters in 40.0..60.0)
    }

    @Test
    fun longSamplingGapDoesNotDeriveSpeedFromAnUnobservedInterval() {
        val accumulator = LocationAccumulator()
        accumulator.accept(point(30.0, 31.0, 1_000L, speedMetersPerSecond = null))

        val result = accumulator.accept(
            point(30.0, 31.001, 121_000L, speedMetersPerSecond = null)
        )

        assertEquals(LocationFixDisposition.ACCEPTED_AFTER_GAP, result.disposition)
        assertEquals(null, result.snapshot.speedKmh)
    }

    @Test
    fun h3ZoneTransitionRequiresConsecutiveAgreementAndPreservesDwellDuringBoundaryJitter() {
        val cellA = "8" + "a".repeat(14)
        val cellB = "8" + "b".repeat(14)
        val now = System.currentTimeMillis()
        val indexer: (Double, Double, Int) -> String? = { _, longitude, _ ->
            if (longitude >= 31.00015) cellB else cellA
        }
        val accumulator = LocationAccumulator(zoneCellIndexer = indexer)
        accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY)

        val first = accumulator.accept(point(30.0, 31.0, now))
        assertEquals(cellA, first.snapshot.zoneCellId)
        assertEquals(now, first.snapshot.zoneEnteredAtEpochMillis)

        val boundaryNoise = accumulator.accept(point(30.0, 31.0002, now + 5_000L))
        assertEquals(cellA, boundaryNoise.snapshot.zoneCellId)
        assertEquals(now, boundaryNoise.snapshot.zoneEnteredAtEpochMillis)

        val returnedToCurrentCell = accumulator.accept(point(30.0, 31.0, now + 10_000L))
        assertEquals(cellA, returnedToCurrentCell.snapshot.zoneCellId)
        assertEquals(now, returnedToCurrentCell.snapshot.zoneEnteredAtEpochMillis)

        val firstConfirmedCandidate = accumulator.accept(point(30.0, 31.0002, now + 15_000L))
        assertEquals(cellA, firstConfirmedCandidate.snapshot.zoneCellId)
        assertEquals(now, firstConfirmedCandidate.snapshot.zoneEnteredAtEpochMillis)

        val confirmedTransition = accumulator.accept(point(30.0, 31.0002, now + 20_000L))
        assertEquals(cellB, confirmedTransition.snapshot.zoneCellId)
        assertEquals(now + 20_000L, confirmedTransition.snapshot.zoneEnteredAtEpochMillis)
    }

    @Test
    fun longSamplingGapResetsPendingH3TransitionConfirmation() {
        val cellA = "8" + "a".repeat(14)
        val cellB = "8" + "b".repeat(14)
        val indexer: (Double, Double, Int) -> String? = { _, longitude, _ ->
            if (longitude >= 31.00015) cellB else cellA
        }
        val now = System.currentTimeMillis()
        val accumulator = LocationAccumulator(zoneCellIndexer = indexer)
        accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY)

        val first = accumulator.accept(point(30.0, 31.0, now))
        assertEquals(cellA, first.snapshot.zoneCellId)

        val candidateBeforeGap = accumulator.accept(point(30.0, 31.0002, now + 5_000L))
        assertEquals(cellA, candidateBeforeGap.snapshot.zoneCellId)

        val firstFixAfterGap = accumulator.accept(point(30.0, 31.0002, now + 90_000L))
        assertEquals(LocationFixDisposition.ACCEPTED_AFTER_GAP, firstFixAfterGap.disposition)
        assertEquals(cellA, firstFixAfterGap.snapshot.zoneCellId)

        val secondFixAfterGap = accumulator.accept(point(30.0, 31.0002, now + 95_000L))
        assertEquals(cellB, secondFixAfterGap.snapshot.zoneCellId)
        assertEquals(now + 95_000L, secondFixAfterGap.snapshot.zoneEnteredAtEpochMillis)
    }

    @Test
    fun phaseStartIsStableUntilTransitionAndGpsGapBaselineIsCaptured() {
        val accumulator = LocationAccumulator(
            initialSnapshot = DrivingTelemetrySnapshot(shiftId = "phase-shift"),
            zoneCellIndexer = ::fakeCellIndexer,
        )
        val first = accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY, 10_000L)
        assertEquals(10_000L, first.phaseStartedAtEpochMillis)
        assertEquals(0, first.phaseStartGapCountAtStart)
        val same = accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY, 20_000L)
        assertEquals(10_000L, same.phaseStartedAtEpochMillis)
        val returning = accumulator.setPhase(DrivingPhase.EMPTY_RETURNING, 30_000L)
        assertEquals(30_000L, returning.phaseStartedAtEpochMillis)
        val unknown = accumulator.setPhase(DrivingPhase.UNKNOWN, 40_000L)
        assertNull(unknown.phaseStartedAtEpochMillis)
        assertNull(unknown.phaseStartGapCountAtStart)
    }

    @Test
    fun phaseStartAndGpsGapBaselineRemainStableUntilTheNextTransition() {
        val accumulator = LocationAccumulator(zoneCellIndexer = ::fakeCellIndexer)
        val first = accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY, 10_000L)
        assertEquals(10_000L, first.phaseStartedAtEpochMillis)
        assertEquals(0, first.phaseStartGapCountAtStart)

        val repeated = accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY, 20_000L)
        assertEquals(10_000L, repeated.phaseStartedAtEpochMillis)
        assertEquals(0, repeated.phaseStartGapCountAtStart)

        val returning = accumulator.setPhase(DrivingPhase.EMPTY_RETURNING, 30_000L)
        assertEquals(30_000L, returning.phaseStartedAtEpochMillis)
        assertEquals(0, returning.phaseStartGapCountAtStart)

        val unknown = accumulator.setPhase(DrivingPhase.UNKNOWN, 40_000L)
        assertNull(unknown.phaseStartedAtEpochMillis)
        assertNull(unknown.phaseStartGapCountAtStart)
    }

    @Test
    fun startingGpsTrackingRebaselinesAnAlreadySelectedPhase() {
        val initial = DrivingTelemetrySnapshot(
            phase = DrivingPhase.APPROACHING_PICKUP_UNPAID,
            shiftId = "tracking-start",
            updatedAtEpochMillis = 20_000L,
            phaseStartedAtEpochMillis = 5_000L,
            phaseStartGapCountAtStart = 0,
            unobservedGapCount = 0,
        )
        val accumulator = LocationAccumulator(
            initialSnapshot = initial,
            zoneCellIndexer = ::fakeCellIndexer,
        )
        val trackingStarted = accumulator.rebaselineCurrentPhase(50_000L)
        assertEquals(DrivingPhase.APPROACHING_PICKUP_UNPAID, trackingStarted.phase)
        assertEquals(50_000L, trackingStarted.phaseStartedAtEpochMillis)
        assertEquals(0, trackingStarted.phaseStartGapCountAtStart)
        assertEquals(50_000L, trackingStarted.updatedAtEpochMillis)
    }

    @Test
    fun reselectingSamePhaseAfterGpsGapStartsANewSafeBillingWindow() {
        val initial = DrivingTelemetrySnapshot(
            phase = DrivingPhase.SEARCHING_EMPTY,
            shiftId = "rebase-shift",
            updatedAtEpochMillis = 20_000L,
            phaseStartedAtEpochMillis = 10_000L,
            phaseStartGapCountAtStart = 0,
            unobservedGapCount = 1,
        )
        val accumulator = LocationAccumulator(
            initialSnapshot = initial,
            zoneCellIndexer = ::fakeCellIndexer,
        )
        val refreshed = accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY, 50_000L)
        assertEquals(50_000L, refreshed.phaseStartedAtEpochMillis)
        assertEquals(1, refreshed.phaseStartGapCountAtStart)
        assertEquals(1, refreshed.unobservedGapCount)
    }

    @Test
    fun aGpsGapWithinAnActivePhaseInvalidatesAutomaticPhaseBillingBaseline() {
        val accumulator = LocationAccumulator(
            maximumFixGapMillis = 10_000L,
            zoneCellIndexer = ::fakeCellIndexer,
        )
        accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY, 1_000L)
        accumulator.accept(point(30.0, 31.0, 2_000L))
        val afterGap = accumulator.accept(point(30.0, 31.0001, 20_000L))
        assertEquals(LocationFixDisposition.ACCEPTED_AFTER_GAP, afterGap.disposition)
        assertEquals(1, afterGap.snapshot.unobservedGapCount)
        assertEquals(0, afterGap.snapshot.phaseStartGapCountAtStart)
    }

    @Test
    fun phaseDistancesAreAttributedOnlyToTheCurrentExplicitDrivingPhase() {
        val base = System.currentTimeMillis() + 10_000L
        val accumulator = LocationAccumulator()
        accumulator.setPhase(DrivingPhase.SEARCHING_EMPTY)
        accumulator.accept(point(30.0, 31.0, base))
        val searchMovement = accumulator.accept(point(30.0, 31.00104, base + 5_000L))
        assertTrue(searchMovement.snapshot.emptySearchDistanceMeters in 90.0..110.0)
        assertEquals(0.0, searchMovement.snapshot.unpaidPickupDistanceMeters, 0.0)

        accumulator.setPhase(DrivingPhase.APPROACHING_PICKUP_UNPAID)
        val pickupMovement = accumulator.accept(point(30.0, 31.00208, base + 10_000L))
        assertTrue(pickupMovement.snapshot.unpaidPickupDistanceMeters in 90.0..110.0)
        assertEquals(searchMovement.snapshot.emptySearchDistanceMeters,
            pickupMovement.snapshot.emptySearchDistanceMeters, 0.001)

        accumulator.setPhase(DrivingPhase.PASSENGER_ONBOARD)
        val passengerMovement = accumulator.accept(point(30.0, 31.00312, base + 15_000L))
        assertTrue(passengerMovement.snapshot.passengerTripDistanceMeters in 90.0..110.0)
        assertEquals(pickupMovement.snapshot.unpaidPickupDistanceMeters,
            passengerMovement.snapshot.unpaidPickupDistanceMeters, 0.001)
    }

    @Test
    fun processRestartCreatesUnobservedGapAndInvalidatesOldTripMeterCorrection() {
        val saved = DrivingTelemetrySnapshot(
            phase = DrivingPhase.SEARCHING_EMPTY,
            accumulatedDistanceMeters = 750.0,
            lastFixEpochMillis = 1_000L,
            shiftBudget = DrivingShiftBudget(gpsGapDistanceCorrectionKm = 3.5),
        )
        val accumulator = LocationAccumulator(initialSnapshot = saved)

        val firstAfterRestart = accumulator.accept(point(30.0, 31.0, 6_000L))

        assertEquals(LocationFixDisposition.ACCEPTED_AFTER_GAP, firstAfterRestart.disposition)
        assertEquals(750.0, firstAfterRestart.snapshot.accumulatedDistanceMeters, 0.0)
        assertEquals(1, firstAfterRestart.snapshot.unobservedGapCount)
        assertEquals(null, firstAfterRestart.snapshot.shiftBudget.gpsGapDistanceCorrectionKm)
    }

    private fun point(
        latitude: Double,
        longitude: Double,
        timestamp: Long,
        accuracy: Double = 5.0,
        speedMetersPerSecond: Double? = 10.0
    ) = LocationPoint(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = accuracy,
        speedMetersPerSecond = speedMetersPerSecond,
        timestampEpochMillis = timestamp
    )
}
