package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.economics.RideOfferEconomicsInput
import com.mosaabai.fleetcommander.economics.RideOfferFareBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InMotionDecisionEngineTest {
    private val now = 1_800_000_000_000L
    private val engine = InMotionDecisionEngine()

    private fun context(
        phase: InMotionPhase = InMotionPhase.SEARCHING_EMPTY,
        speed: Double? = 0.0,
        remainingMinutes: Double = 120.0,
        remainingKm: Double = 100.0,
        target: Double = 1_000.0,
        actual: Double = 500.0,
        current: InMotionZoneEstimate? = null,
        alternative: InMotionZoneEstimate? = null,
        travelKm: Double? = null,
        travelMinutes: Double? = null,
        telemetryAge: Long = 1L,
        pickupKm: Double? = null,
        pickupMinutes: Double? = null,
        vehicle: InMotionVehicleCosts? = vehicleCosts()
    ) = InMotionContext(
        phase = phase,
        speedKmh = speed,
        telemetryAgeSeconds = telemetryAge,
        nowEpochMillis = now,
        shift = InMotionShiftBudget(target, actual, remainingMinutes, remainingKm),
        vehicleCosts = vehicle,
        currentZone = current,
        alternativeZone = alternative,
        alternativeTravelKm = travelKm,
        alternativeTravelMinutes = travelMinutes,
        pickupRemainingKm = pickupKm,
        pickupRemainingMinutes = pickupMinutes
    )

    private fun vehicleCosts() = InMotionVehicleCosts(
        fuelConsumptionLitersPer100Km = 10.0,
        fuelPriceEgpPerLiter = 20.0,
        maintenanceCostEgpPerKm = 1.0,
        timeValueEgpPerHour = 70.0
    )

    private fun zone(
        id: String,
        rate: Double,
        netPerKm: Double = 15.0,
        samples: Int = 8,
        ageMinutes: Long = 2,
    ) = InMotionZoneEstimate(id, rate, netPerKm, samples, now - ageMinutes * 60_000L)

    private fun candidateSources() = mapOf(
        "fareEgp" to ShiftInputSource.NOTIFICATION,
        "fareBasis" to ShiftInputSource.MANUAL_ENTRY,
        "pickupDistanceKm" to ShiftInputSource.NOTIFICATION,
        "tripDistanceKm" to ShiftInputSource.NOTIFICATION,
        "estimatedMinutes" to ShiftInputSource.NOTIFICATION,
        "pickupApproachDurationMinutes" to ShiftInputSource.MANUAL_ENTRY,
        "emptyReturnDistanceKm" to ShiftInputSource.MANUAL_ENTRY,
        "emptyReturnDurationMinutes" to ShiftInputSource.MANUAL_ENTRY,
        "otherCostEgp" to ShiftInputSource.MANUAL_ENTRY,
        "minimumNetPerHourEgp" to ShiftInputSource.VEHICLE_PROFILE,
        "minimumNetPerKmEgp" to ShiftInputSource.VEHICLE_PROFILE,
    )

    private fun offer(
        fare: Double = 200.0,
        pickupKm: Double = 2.0,
        tripKm: Double = 8.0,
        minutes: Double = 60.0,
        minimumPerHour: Double = 150.0,
        minimumPerKm: Double = 15.0,
        emptyReturnKm: Double? = 0.0,
        emptyReturnMinutes: Double? = 0.0,
        pickupApproachMinutes: Double? = 0.0,
        inputSources: Map<String, ShiftInputSource> = candidateSources(),
    ) = InMotionOfferCandidate(
        economics = RideOfferEconomicsInput(
            fareEgp = fare,
            fareBasis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
            pickupDistanceKm = pickupKm,
            tripDistanceKm = tripKm,
            emptyReturnDistanceKm = emptyReturnKm,
            estimatedMinutes = minutes,
            fuelConsumptionLitersPer100Km = 10.0,
            fuelPriceEgpPerLiter = 20.0,
            platformFeePercent = null,
            maintenanceCostEgpPerKm = 1.0,
            otherCostsEgp = 0.0,
            minimumNetPerHourEgp = minimumPerHour,
            minimumNetPerKmEgp = minimumPerKm,
        ),
        pickupApproachDurationMinutes = pickupApproachMinutes,
        emptyReturnDurationMinutes = emptyReturnMinutes,
        inputSources = inputSources,
    )

    @Test
    fun passengerOnboardAlwaysContinuesCurrentRideAndNeverSuggestsStopping() {
        val result = engine.evaluate(context(phase = InMotionPhase.PASSENGER_ONBOARD), offer())

        assertEquals(InMotionAction.CONTINUE_PASSENGER_TRIP, result.action)
        assertFalse(result.automaticRideActionPerformed)
        assertTrue(result.requiresDriverConfirmation)
        assertEquals(DriverInteractionMode.VOICE_ONLY, result.interactionMode)
    }

    @Test
    fun pickupApproachReportsUnpaidFuelWearAndTimeCostSeparately() {
        val result = engine.evaluate(
            context(
                phase = InMotionPhase.APPROACHING_PICKUP_UNPAID,
                speed = 25.0,
                pickupKm = 5.0,
                pickupMinutes = 10.0,
                vehicle = vehicleCosts().copy(rentalCostEgpPerMinute = 0.5)
            )
        )

        assertEquals(InMotionAction.CONTINUE_TO_PICKUP, result.action)
        assertEquals(15.0, result.unpaidPickupFuelAndWearCostEgp!!, 0.0001)
        assertEquals(11.6666667, result.unpaidPickupTimeCostEgp!!, 0.0001)
        assertEquals(5.0, result.unpaidPickupRentalCostEgp!!, 0.0001)
        assertEquals(DriverInteractionMode.VOICE_ONLY, result.interactionMode)
    }

    @Test
    fun unpaidPickupCostOverflowContinuesAcceptedPickupWithoutShowingInfinity() {
        val result = engine.evaluate(
            context(
                phase = InMotionPhase.APPROACHING_PICKUP_UNPAID,
                speed = 25.0,
                pickupKm = Double.MAX_VALUE,
                pickupMinutes = Double.MAX_VALUE,
                vehicle = vehicleCosts().copy(
                    fuelPriceEgpPerLiter = Double.MAX_VALUE,
                    maintenanceCostEgpPerKm = Double.MAX_VALUE,
                    timeValueEgpPerHour = Double.MAX_VALUE,
                ),
            )
        )

        assertEquals(InMotionAction.CONTINUE_TO_PICKUP, result.action)
        assertEquals(listOf("pickupEconomicsOverflow"), result.validationErrors)
        assertEquals(null, result.unpaidPickupFuelAndWearCostEgp)
        assertEquals(null, result.unpaidPickupTimeCostEgp)
        assertFalse(result.spokenMessageArabic.contains("Infinity"))
        assertFalse(result.automaticRideActionPerformed)
    }

    @Test
    fun unpaidPickupTimeCostOverflowDoesNotCancelOrInterruptAcceptedRide() {
        val result = engine.evaluate(
            context(
                phase = InMotionPhase.APPROACHING_PICKUP_UNPAID,
                speed = 25.0,
                pickupKm = 1.0,
                pickupMinutes = Double.MAX_VALUE,
                vehicle = vehicleCosts().copy(timeValueEgpPerHour = Double.MAX_VALUE),
            )
        )

        assertEquals(InMotionAction.CONTINUE_TO_PICKUP, result.action)
        assertTrue(result.validationErrors.contains("pickupEconomicsOverflow"))
        assertEquals(null, result.unpaidPickupFuelAndWearCostEgp)
        assertEquals(null, result.unpaidPickupTimeCostEgp)
    }

    @Test
    fun staleTelemetryNeverTriggersRepositionOrOfferDecision() {
        val result = engine.evaluate(
            context(telemetryAge = 90L, current = zone("A", 80.0), alternative = zone("B", 150.0),
                travelKm = 5.0, travelMinutes = 10.0),
            offer()
        )

        assertEquals(InMotionAction.STALE_TELEMETRY, result.action)
    }

    @Test
    fun acceptsOfferThatMeetsRemainingShiftTargetPace() {
        val result = engine.evaluate(
            context(target = 800.0, actual = 500.0, remainingMinutes = 120.0),
            offer()
        )

        assertEquals(InMotionAction.ACCEPT_OFFER_TO_KEEP_GOAL_ON_TRACK, result.action)
        assertEquals(150.0, result.requiredNetPerHourEgp!!, 0.0001)
        assertEquals(170.0, result.estimatedNetPerHourEgp!!, 0.0001)
        assertEquals(3.0, result.requiredNetPerKmEgp!!, 0.0001)
        assertEquals(ShiftGoalRisk.ON_TRACK, result.goalRisk)
    }

    @Test
    fun remainingDistanceCreatesAnIndependentRequiredNetPerKmPace() {
        val result = engine.evaluate(
            context(target = 800.0, actual = 500.0, remainingMinutes = 120.0, remainingKm = 10.0),
            offer()
        )

        assertEquals(150.0, result.requiredNetPerHourEgp!!, 0.0001)
        assertEquals(30.0, result.requiredNetPerKmEgp!!, 0.0001)
        assertEquals(ShiftGoalRisk.AT_RISK, result.goalRisk)
        assertEquals(InMotionAction.WAIT_FOR_BETTER_OFFER, result.action)
    }

    @Test
    fun missingEmptyReturnDistanceBlocksInMotionOfferDecision() {
        val result = engine.evaluate(context(), offer(emptyReturnKm = null))

        assertEquals(InMotionAction.NEEDS_DATA, result.action)
        assertTrue(result.missingFields.contains("emptyReturnDistanceKm"))
    }

    @Test
    fun missingEmptyReturnDurationBlocksOfferAssessment() {
        val result = engine.evaluate(
            context(),
            offer(emptyReturnMinutes = null),
        )

        assertEquals(InMotionAction.NEEDS_DATA, result.action)
        assertTrue(result.missingFields.contains("emptyReturnDurationMinutes"))
        assertEquals(null, result.estimatedNetEgp)
        assertEquals(null, result.estimatedNetPerHourEgp)
    }

    @Test
    fun missingPickupApproachDurationBlocksCandidateDecision() {
        val result = engine.evaluate(
            context(),
            offer(pickupApproachMinutes = null),
        )
        assertEquals(InMotionAction.NEEDS_DATA, result.action)
        assertTrue(result.missingFields.contains("pickupApproachDurationMinutes"))
        assertEquals(null, result.estimatedNetEgp)
    }

    @Test
    fun candidateUsesBlendedFuelAndRentalAcrossPickupRideAndReturnTime() {
        val blendedVehicle = vehicleCosts().copy(
            blendedFuelCostEgpPerKm = 1.50,
            rentalCostEgpPerMinute = 0.50,
        )
        val corrected = engine.evaluate(
            context(vehicle = blendedVehicle),
            offer(
                fare = 200.0,
                pickupKm = 2.0,
                tripKm = 8.0,
                minutes = 60.0,
                emptyReturnKm = 5.0,
                emptyReturnMinutes = 15.0,
                pickupApproachMinutes = 5.0,
                minimumPerHour = 0.0,
                minimumPerKm = 0.0,
            ),
        )
        assertEquals(InMotionAction.WAIT_FOR_BETTER_OFFER, corrected.action)
        assertEquals(122.5, corrected.estimatedNetEgp!!, 0.0001)
        assertEquals(91.875, corrected.estimatedNetPerHourEgp!!, 0.0001)
        assertEquals(22.5, corrected.estimatedFuelCostEgp!!, 0.0001)
        assertEquals(40.0, corrected.estimatedRentalCostEgp!!, 0.0001)
        assertFalse(corrected.automaticRideActionPerformed)
    }

    @Test
    fun missingPickupApproachDurationBlocksCandidateDecision() {
        val result = engine.evaluate(
            context(),
            offer(pickupApproachMinutes = null),
        )
        assertEquals(InMotionAction.NEEDS_DATA, result.action)
        assertTrue(result.missingFields.contains("pickupApproachDurationMinutes"))
        assertEquals(null, result.estimatedNetEgp)
    }

    @Test
    fun fullCycleTimeAndDistanceAreUsedByTheUnifiedEconomicsKernel() {
        val result = engine.evaluate(
            context(target = 800.0, actual = 500.0, remainingMinutes = 120.0),
            offer(
                fare = 200.0,
                pickupKm = 2.0,
                tripKm = 8.0,
                minutes = 60.0,
                emptyReturnKm = 5.0,
                emptyReturnMinutes = 15.0,
                minimumPerHour = 100.0,
                minimumPerKm = 5.0,
            ),
        )

        assertEquals(InMotionAction.WAIT_FOR_BETTER_OFFER, result.action)
        assertEquals(155.0, result.estimatedNetEgp!!, 0.0001)
        assertEquals(124.0, result.estimatedNetPerHourEgp!!, 0.0001)
        assertEquals(155.0 / 15.0, result.estimatedNetPerKmEgp!!, 0.0001)
    }

    @Test
    fun fullCycleTimeConsumesRemainingShiftMinutes() {
        val result = engine.evaluate(
            context(remainingMinutes = 70.0),
            offer(emptyReturnMinutes = 15.0),
        )

        assertEquals(InMotionAction.SKIP_UNPROFITABLE_OFFER, result.action)
        assertEquals(null, result.estimatedNetEgp)
    }

    @Test
    fun offerWithoutFareProvenanceFailsClosed() {
        val result = engine.evaluate(
            context(),
            offer(inputSources = candidateSources() - "fareEgp"),
        )

        assertEquals(InMotionAction.NEEDS_DATA, result.action)
        assertTrue(result.missingFields.contains("fareEgp"))
        assertEquals(null, result.estimatedNetEgp)
    }

    @Test
    fun candidateEconomicsIncludesConfirmedEmptyReturnDistance() {
        val result = engine.evaluate(
            context(target = 800.0, actual = 500.0, remainingMinutes = 120.0),
            offer(
                fare = 200.0,
                pickupKm = 2.0,
                tripKm = 8.0,
                emptyReturnKm = 4.0,
                minimumPerHour = 150.0,
                minimumPerKm = 10.0,
            )
        )

        assertEquals(InMotionAction.ACCEPT_OFFER_TO_KEEP_GOAL_ON_TRACK, result.action)
        assertEquals(158.0, result.estimatedNetEgp!!, 0.0001)
        assertEquals(14.0, result.estimatedNetPerKmEgp?.let { result.estimatedNetEgp!! / it } ?: 0.0, 0.0001)
        assertTrue(result.estimatedNetEgp!! < 200.0)
    }

    @Test
    fun emptyReturnDistanceConsumesRemainingShiftKilometerBudget() {
        val result = engine.evaluate(
            context(remainingKm = 13.0),
            offer(pickupKm = 2.0, tripKm = 8.0, emptyReturnKm = 4.0)
        )

        assertEquals(InMotionAction.SKIP_UNPROFITABLE_OFFER, result.action)
        assertTrue(result.spokenMessageArabic.contains("الرجوع الفارغ"))
    }

    @Test
    fun staleZeroSpeedDoesNotUnlockScreenInteraction() {
        val result = engine.evaluate(
            context(speed = 0.0, telemetryAge = 90L),
            offer()
        )

        assertEquals(InMotionAction.STALE_TELEMETRY, result.action)
        assertEquals(DriverInteractionMode.VOICE_ONLY, result.interactionMode)
    }

    @Test
    fun lowFareCanBeAcceptedAsProgressOnlyWhenBetterThanEvidenceBackedWaitRate() {
        val result = engine.evaluate(
            context(
                target = 1_000.0, actual = 500.0, remainingMinutes = 120.0,
                current = zone("current", 60.0)
            ),
            offer(fare = 150.0, tripKm = 6.0, minimumPerHour = 150.0)
        )

        assertEquals(InMotionAction.ACCEPT_LOW_FARE_AS_BETTER_THAN_WAIT, result.action)
        assertEquals(ShiftGoalRisk.AT_RISK, result.goalRisk)
        assertTrue(result.estimatedNetEgp!! > 0.0)
        assertTrue(result.estimatedNetPerKmEgp!! >= 15.0)
        assertTrue(result.spokenMessageArabic.contains("لا يضمن بلوغ الهدف"))
    }

    @Test
    fun lowFareBelowVehicleNetPerKmFloorIsSkippedEvenWithoutZoneComparison() {
        val result = engine.evaluate(context(), offer(fare = 110.0, minimumPerHour = 150.0))

        assertEquals(InMotionAction.SKIP_UNPROFITABLE_OFFER, result.action)
        assertTrue(result.estimatedNetEgp!! > 0.0)
        assertTrue(result.estimatedNetPerKmEgp!! < 15.0)
    }

    @Test
    fun lowFareIsNotAcceptedWhenZoneWaitBaselineIsMissing() {
        val result = engine.evaluate(
            context(target = 1_000.0, actual = 500.0, remainingMinutes = 120.0),
            offer(fare = 150.0, tripKm = 6.0, minimumPerHour = 150.0)
        )

        assertEquals(InMotionAction.WAIT_FOR_BETTER_OFFER, result.action)
    }

    @Test
    fun reachingShiftTargetStopsNewOfferAcceptance() {
        val result = engine.evaluate(
            context(target = 500.0, actual = 500.0),
            offer()
        )

        assertEquals(InMotionAction.STOP_SHIFT_GOAL_REACHED, result.action)
        assertEquals(ShiftGoalRisk.REACHED, result.goalRisk)
        assertFalse(result.automaticRideActionPerformed)
    }

    @Test
    fun offerExceedingRemainingDistanceOrTimeIsRejected() {
        val result = engine.evaluate(
            context(remainingKm = 8.0),
            offer(pickupKm = 2.0, tripKm = 8.0)
        )

        assertEquals(InMotionAction.SKIP_UNPROFITABLE_OFFER, result.action)
    }

    @Test
    fun zeroDistanceOrTimeCannotAuthorizeAReposition() {
        val zeroDistance = engine.evaluate(
            context(
                current = zone("current", 100.0),
                alternative = zone("better", 250.0),
                travelKm = 0.0,
                travelMinutes = 10.0,
            ),
        )
        val zeroTime = engine.evaluate(
            context(
                current = zone("current", 100.0),
                alternative = zone("better", 250.0),
                travelKm = 3.0,
                travelMinutes = 0.0,
            ),
        )

        assertEquals(InMotionAction.WAIT_IN_CURRENT_ZONE, zeroDistance.action)
        assertEquals(InMotionAction.WAIT_IN_CURRENT_ZONE, zeroTime.action)
    }

    @Test
    fun negativeCurrentZoneYieldIsComparedAsAnActualLossAgainstAlternative() {
        val result = engine.evaluate(
            context(
                current = zone("loss-making", -20.0, netPerKm = -2.0),
                alternative = zone("stronger", 150.0, netPerKm = 20.0),
                travelKm = 1.0,
                travelMinutes = 5.0,
            ),
        )

        assertEquals(InMotionAction.REPOSITION_TO_BETTER_ZONE, result.action)
        assertTrue(result.expectedAdvantageEgp!! > 20.0)
        assertTrue(result.repositionCostEgp!! > 0.0)
    }

    @Test
    fun repositionsOnlyWhenAlternativeYieldCoversUnpaidTravelCostsAndRequiredMargin() {
        val result = engine.evaluate(
            context(
                current = zone("current", 100.0),
                alternative = zone("better", 200.0),
                travelKm = 10.0,
                travelMinutes = 30.0
            )
        )

        assertEquals(InMotionAction.REPOSITION_TO_BETTER_ZONE, result.action)
        assertNotNull(result.repositionCostEgp)
        assertTrue(result.expectedAdvantageEgp!! >= 20.0)
    }

    @Test
    fun repositioningDoesNotChaseEarningsBeyondTheRemainingShiftGoal() {
        val result = engine.evaluate(
            context(
                target = 1_000.0,
                actual = 500.0,
                remainingMinutes = 120.0,
                current = zone("current", 300.0, netPerKm = 100.0),
                alternative = zone("stronger", 500.0, netPerKm = 100.0),
                travelKm = 10.0,
                travelMinutes = 30.0,
            )
        )

        assertEquals(InMotionAction.STOP_MOVING_AND_WAIT_SAFELY, result.action)
        assertEquals(-65.0, result.expectedAdvantageEgp!!, 0.0001)
        assertTrue(result.repositionCostEgp!! > 0.0)
    }

    @Test
    fun hugeZoneRatesAreCappedAtGoalWithoutOverflowingTheMovementEstimate() {
        val result = engine.evaluate(
            context(
                current = zone("current", Double.MAX_VALUE, netPerKm = Double.MAX_VALUE),
                alternative = zone("alternative", 1_000.0),
                travelKm = 1.0,
                travelMinutes = 1.0,
            )
        )

        assertEquals(InMotionAction.STOP_MOVING_AND_WAIT_SAFELY, result.action)
        assertTrue(result.expectedAdvantageEgp!! < 0.0)
        assertTrue(result.validationErrors.isEmpty())
    }

    @Test
    fun overflowInRepositionCostFailsClosedInsteadOfRecommendingMovement() {
        val result = engine.evaluate(
            context(
                remainingMinutes = 300.0,
                vehicle = vehicleCosts().copy(timeValueEgpPerHour = Double.MAX_VALUE),
                current = zone("current", 100.0),
                alternative = zone("alternative", 300.0),
                travelKm = 1.0,
                travelMinutes = 120.0,
            )
        )

        assertEquals(InMotionAction.NEEDS_DATA, result.action)
        assertTrue(result.validationErrors.contains("repositionEconomicsOverflow"))
        assertFalse(result.automaticRideActionPerformed)
    }

    @Test
    fun overflowInRequiredShiftPaceFailsClosed() {
        val result = engine.evaluate(
            context(
                target = Double.MAX_VALUE,
                actual = -Double.MAX_VALUE,
                remainingMinutes = 1e-320,
            ),
            offer()
        )

        assertEquals(InMotionAction.NEEDS_DATA, result.action)
        assertTrue(result.validationErrors.contains("shiftPaceOverflow"))
    }

    @Test
    fun zoneRepositioningRespectsRemainingKilometerEarningCapacity() {
        val result = engine.evaluate(
            context(
                current = zone("current", 100.0, netPerKm = 20.0),
                alternative = zone("better-hourly-but-poor-per-km", 300.0, netPerKm = 1.0),
                travelKm = 10.0,
                travelMinutes = 10.0,
            )
        )

        assertEquals(InMotionAction.STOP_MOVING_AND_WAIT_SAFELY, result.action)
        assertTrue(result.expectedAdvantageEgp!! < 0.0)
    }

    @Test
    fun waitsWhenAlternativeZoneAdvantageDoesNotCoverTravelCosts() {
        val result = engine.evaluate(
            context(
                current = zone("current", 150.0),
                alternative = zone("slightly-better", 155.0),
                travelKm = 20.0,
                travelMinutes = 40.0
            )
        )

        assertEquals(InMotionAction.STOP_MOVING_AND_WAIT_SAFELY, result.action)
    }

    @Test
    fun insufficientOrStaleZoneEvidenceDoesNotCauseMovement() {
        val insufficient = engine.evaluate(
            context(current = zone("current", 50.0), alternative = zone("other", 250.0, samples = 2),
                travelKm = 3.0, travelMinutes = 10.0)
        )
        val stale = engine.evaluate(
            context(current = zone("current", 50.0), alternative = zone("other", 250.0, ageMinutes = 40),
                travelKm = 3.0, travelMinutes = 10.0)
        )

        assertEquals(InMotionAction.STOP_MOVING_AND_WAIT_SAFELY, insufficient.action)
        assertEquals(InMotionAction.STOP_MOVING_AND_WAIT_SAFELY, stale.action)
    }

    @Test
    fun movingDriverReceivesVoiceOnlyInteractionMode() {
        val result = engine.evaluate(context(speed = 35.0))

        assertEquals(DriverInteractionMode.VOICE_ONLY, result.interactionMode)
    }

    @Test
    fun unknownSpeedDefaultsToVoiceOnly() {
        val result = engine.evaluate(context(speed = null))

        assertEquals(DriverInteractionMode.VOICE_ONLY, result.interactionMode)
    }
}
