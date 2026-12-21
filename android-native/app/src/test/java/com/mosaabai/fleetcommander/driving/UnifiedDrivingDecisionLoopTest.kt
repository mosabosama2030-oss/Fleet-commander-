package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import com.mosaabai.fleetcommander.shift.InMotionAction
import com.mosaabai.fleetcommander.shift.InMotionDecision
import com.mosaabai.fleetcommander.shift.InMotionPhase
import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import com.mosaabai.fleetcommander.shift.ShiftGoalRisk
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedDrivingDecisionLoopTest {
    private val now = 500_000L
    private fun offer(at: Long = now) = RideOfferEvent(
        id = "offer-1", provider = RideProvider.UBER, sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = at, fareAmount = 120.0, currency = "EGP", distanceKm = 8.0,
        distanceMeaning = RideDistanceMeaning.TRIP, pickup = "A", destination = "B",
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
    )
    private fun card(
        recommendation: ShiftRecommendation = ShiftRecommendation.ACCEPT,
        offerId: String? = "offer-1",
        missing: List<String> = emptyList(),
        invalid: List<String> = emptyList(),
        net: Double? = 80.0,
        ratePerHour: Double? = 120.0,
        ratePerKm: Double? = 10.0,
    ) = ShiftDecisionCard(
        offerId = offerId, recommendation = recommendation, headlineArabic = "تقييم",
        explanationArabic = "حساب مكتمل", netEgp = net, netPerHourEgp = ratePerHour,
        netPerKmEgp = ratePerKm, totalDistanceKm = 8.0, missingFields = missing,
        invalidFields = invalid, provenance = emptyMap(),
    )
    private fun motion(action: InMotionAction = InMotionAction.REPOSITION_TO_BETTER_ZONE) = InMotionDecision(
        action = action, phase = InMotionPhase.SEARCHING_EMPTY, goalRisk = ShiftGoalRisk.ON_TRACK,
        interactionMode = DriverInteractionMode.VOICE_ONLY, headlineArabic = "حركة",
        spokenMessageArabic = "تحرك", reasonArabic = "مقارنة اقتصادية",
    )
    private fun frame(
        phase: DrivingPhase = DrivingPhase.SEARCHING_EMPTY,
        gps: GpsSignalFreshnessStatus = GpsSignalFreshnessStatus.FRESH,
        event: RideOfferEvent? = null,
        offerCard: ShiftDecisionCard? = null,
        movement: InMotionDecision? = motion(),
        speed: Double? = 12.0,
        zone: String? = "nasr-city",
    ) = UnifiedDrivingDecisionFrame(
        phase = phase, speedKmh = speed, gpsFreshness = gps, latestOffer = event,
        offerDecision = offerCard, motionDecision = movement, confirmedMovementZoneId = zone,
        nowEpochMillis = now,
    )

    @Test fun passengerPhaseOverridesFreshOfferAndMovement() {
        assertEquals(UnifiedDrivingAction.CONTINUE_PASSENGER_TRIP, UnifiedDrivingDecisionLoop.evaluate(
            frame(phase = DrivingPhase.PASSENGER_ONBOARD, event = offer(), offerCard = card()),
        ).action)
    }
    @Test fun unpaidPickupOverridesFreshOffer() {
        assertEquals(UnifiedDrivingAction.CONTINUE_TO_PICKUP, UnifiedDrivingDecisionLoop.evaluate(
            frame(phase = DrivingPhase.APPROACHING_PICKUP_UNPAID, event = offer(), offerCard = card()),
        ).action)
    }
    @Test fun unknownPhaseRequiresExplicitDriverSelection() {
        val result = UnifiedDrivingDecisionLoop.evaluate(frame(phase = DrivingPhase.UNKNOWN))
        assertEquals(UnifiedDrivingAction.NEEDS_DATA, result.action)
        assertEquals(UnifiedDrivingDecisionStatus.NEEDS_DATA, result.status)
    }
    @Test fun freshOfferWithoutMatchingEconomicsBlocksMovementAdvice() {
        val result = UnifiedDrivingDecisionLoop.evaluate(frame(event = offer()))
        assertEquals(UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, result.action)
        assertEquals("offer-1", result.sourceOfferId)
    }
    @Test fun mismatchedOfferDecisionCannotBeUsed() {
        assertEquals(UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionLoop.evaluate(
            frame(event = offer(), offerCard = card(offerId = "old-offer")),
        ).action)
    }
    @Test fun completeAcceptDecisionStillRequiresDriverConfirmation() {
        val result = UnifiedDrivingDecisionLoop.evaluate(frame(event = offer(), offerCard = card()))
        assertEquals(UnifiedDrivingAction.ACCEPT_OFFER, result.action)
        assertTrue(result.requiresDriverConfirmation)
        assertFalse(result.automaticRideActionPerformed)
    }
    @Test fun incompleteEconomicDecisionNeverBecomesAccept() {
        val result = UnifiedDrivingDecisionLoop.evaluate(
            frame(event = offer(), offerCard = card(missing = listOf("emptyReturnDistanceKm"))),
        )
        assertEquals(UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, result.action)
    }
    @Test fun invalidEconomicDecisionNeverBecomesAccept() {
        assertEquals(UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, UnifiedDrivingDecisionLoop.evaluate(
            frame(event = offer(), offerCard = card(invalid = listOf("fareBasis"))),
        ).action)
    }
    @Test fun nonFiniteOperatingRatesCannotAuthorizeAccept() {
        assertEquals(UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, UnifiedDrivingDecisionLoop.evaluate(
            frame(event = offer(), offerCard = card(ratePerHour = Double.NaN)),
        ).action)
    }
    @Test fun unboundMotionSkipCannotBecomeASkipForAnUnknownOffer() {
        assertEquals(UnifiedDrivingAction.NEEDS_DATA, UnifiedDrivingDecisionLoop.evaluate(
            frame(movement = motion(InMotionAction.SKIP_UNPROFITABLE_OFFER)),
        ).action)
    }
    @Test fun waitAndSkipRecommendationsRemainDistinct() {
        val wait = UnifiedDrivingDecisionLoop.evaluate(frame(event = offer(), offerCard = card(ShiftRecommendation.WAIT)))
        val skip = UnifiedDrivingDecisionLoop.evaluate(frame(event = offer(), offerCard = card(ShiftRecommendation.SKIP)))
        assertEquals(UnifiedDrivingAction.WAIT_FOR_OFFER, wait.action)
        assertEquals(UnifiedDrivingAction.SKIP_OFFER, skip.action)
    }
    @Test fun staleOfferFallsBackToCurrentMovementDecision() {
        assertEquals(UnifiedDrivingAction.MOVE_TO_ZONE, UnifiedDrivingDecisionLoop.evaluate(
            frame(event = offer(now - 90_001L)),
        ).action)
    }
    @Test fun staleGpsBlocksMovement() {
        val result = UnifiedDrivingDecisionLoop.evaluate(frame(gps = GpsSignalFreshnessStatus.STALE))
        assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.action)
        assertEquals(UnifiedDrivingDecisionStatus.STALE, result.status)
    }
    @Test fun safeStopAdviceRemainsAvailableWhenGpsIsStale() {
        assertEquals(UnifiedDrivingAction.STOP_AND_WAIT, UnifiedDrivingDecisionLoop.evaluate(
            frame(gps = GpsSignalFreshnessStatus.STALE, movement = motion(InMotionAction.STOP_MOVING_AND_WAIT_SAFELY)),
        ).action)
    }
    @Test fun safeStopAdviceIsPreservedWithFreshGps() {
        assertEquals(UnifiedDrivingAction.STOP_AND_WAIT, UnifiedDrivingDecisionLoop.evaluate(
            frame(movement = motion(InMotionAction.STOP_MOVING_AND_WAIT_SAFELY)),
        ).action)
    }
    @Test fun screenInteractionRequiresStoppedVehicleAndUsableGps() {
        val stopped = UnifiedDrivingDecisionLoop.evaluate(frame(speed = 0.0))
        val moving = UnifiedDrivingDecisionLoop.evaluate(frame(speed = 18.0))
        val stale = UnifiedDrivingDecisionLoop.evaluate(frame(speed = 0.0, gps = GpsSignalFreshnessStatus.STALE))
        assertEquals(DriverInteractionMode.SCREEN_ALLOWED, stopped.interactionMode)
        assertEquals(DriverInteractionMode.VOICE_ONLY, moving.interactionMode)
        assertEquals(DriverInteractionMode.VOICE_ONLY, stale.interactionMode)
    }
    @Test fun moveNeedsAnExplicitDestination() {
        assertEquals(UnifiedDrivingAction.HOLD_POSITION, UnifiedDrivingDecisionLoop.evaluate(frame(zone = null)).action)
    }
}
