package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.driving.DrivingPhase
import com.mosaabai.fleetcommander.driving.UnifiedDrivingAction
import com.mosaabai.fleetcommander.driving.UnifiedDrivingDecision
import com.mosaabai.fleetcommander.driving.UnifiedDrivingDecisionStatus
import com.mosaabai.fleetcommander.shift.ShiftForecastConstraint
import com.mosaabai.fleetcommander.shift.ShiftForecastStatus
import com.mosaabai.fleetcommander.shift.ShiftGoalForecast
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import com.mosaabai.fleetcommander.shift.ZoneOfferFlowBriefing
import com.mosaabai.fleetcommander.shift.ZoneOfferFlowBriefingStatus
import com.mosaabai.fleetcommander.shift.ZonePerformanceEvidenceSource
import com.mosaabai.fleetcommander.shift.ZoneRepositionAssessment
import com.mosaabai.fleetcommander.shift.ZoneRepositionReport
import com.mosaabai.fleetcommander.shift.ZoneRepositionStatus
import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptainIntelligenceOrchestratorTest {
    @Test
    fun coherentRankedMovePassesOnlyWhenAllMovementSignalsAgree() {
        val result = CaptainIntelligenceOrchestrator.reconcile(movementInput())

        assertEquals(CaptainIntelligenceStatus.COHERENT, result.status)
        assertEquals(UnifiedDrivingAction.MOVE_TO_ZONE, result.finalDecision?.action)
        assertFalse(result.guardApplied)
    }

    @Test
    fun missingEvidenceBlocksRepositionAndHoldsPosition() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(evidence = null),
        )

        assertEquals(CaptainIntelligenceStatus.BLOCKED, result.status)
        assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.finalDecision?.action)
        assertTrue(result.guardApplied)
        assertTrue(result.cautions.any { it.contains("دمج الأدلة") })
    }

    @Test
    fun movementRequiresDriverConfirmationAndMustNeverPerformAnAutomaticAction() {
        listOf(
            moveDecision().copy(requiresDriverConfirmation = false),
            moveDecision().copy(automaticRideActionPerformed = true),
        ).forEach { unsafeDecision ->
            val result = CaptainIntelligenceOrchestrator.reconcile(
                movementInput().copy(decision = unsafeDecision),
            )
            assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.finalDecision?.action)
            assertTrue(result.cautions.any { it.contains("تأكيد السائق إلزامي") })
        }
    }

    @Test
    fun aDifferentStableZoneCannotAuthorizeTheRankedDestination() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(stableMovementZoneId = "dokki"),
        )

        assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.finalDecision?.action)
        assertTrue(result.cautions.any { it.contains("محرك الاستقرار") })
    }

    @Test
    fun unrankedRouteCannotAuthorizeMovementWithoutManualConfirmation() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(
                zoneReposition = null,
                confirmedRouteZoneIds = setOf("nasr-city"),
                manualConfirmedRouteZoneId = null,
            ),
        )

        assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.finalDecision?.action)
        assertTrue(result.cautions.any { it.contains("ترتيب وجهات") })
    }

    @Test
    fun manuallyConfirmedFreshRouteCanUseTheExistingSingleAlternativePath() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(
                zoneReposition = null,
                confirmedRouteZoneIds = emptySet(),
                manualConfirmedRouteZoneId = "nasr-city",
            ),
        )

        assertEquals(UnifiedDrivingAction.MOVE_TO_ZONE, result.finalDecision?.action)
        assertFalse(result.guardApplied)
    }

    @Test
    fun rankingEngineMustRecommendTheExactDestination() {
        val mismatchedRanking = rankedZone("dokki")
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(zoneReposition = mismatchedRanking),
        )

        assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.finalDecision?.action)
        assertTrue(result.cautions.any { it.contains("لم يوصِ بالوجهة نفسها") })
    }

    @Test
    fun shiftForecastWithoutEvidenceBlocksMovement() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(
                shiftForecast = forecast(ShiftForecastStatus.NEEDS_EVIDENCE),
            ),
        )

        assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.finalDecision?.action)
        assertTrue(result.cautions.any { it.contains("عينة منطقة كافية") })
    }

    @Test
    fun goalReachedOrNoRemainingCapacityBlocksReposition() {
        listOf(ShiftForecastStatus.GOAL_REACHED, ShiftForecastStatus.NO_CAPACITY).forEach { status ->
            val result = CaptainIntelligenceOrchestrator.reconcile(
                movementInput().copy(shiftForecast = forecast(status)),
            )
            assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.finalDecision?.action)
            assertTrue(result.guardApplied)
        }
    }

    @Test
    fun passengerPhaseAlwaysOutranksAnalyticalMovementSignals() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(
                phase = DrivingPhase.PASSENGER_ONBOARD,
                evidence = null,
                shiftForecast = null,
                zoneReposition = null,
            ),
        )

        assertEquals(CaptainIntelligenceStatus.PRIORITY_PROTECTED, result.status)
        assertEquals(UnifiedDrivingAction.CONTINUE_PASSENGER_TRIP, result.finalDecision?.action)
        assertFalse(result.guardApplied)
    }

    @Test
    fun unpaidPickupPhaseCannotBeOverriddenByNewAnalysis() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(phase = DrivingPhase.APPROACHING_PICKUP_UNPAID),
        )

        assertEquals(UnifiedDrivingAction.CONTINUE_TO_PICKUP, result.finalDecision?.action)
        assertEquals(CaptainIntelligenceStatus.PRIORITY_PROTECTED, result.status)
    }

    @Test
    fun historicalLowQualityAreaFlowDoesNotVetoAnIndividuallyValidOffer() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            CaptainIntelligenceInput(
                nowEpochMillis = 1_000_000L,
                phase = DrivingPhase.SEARCHING_EMPTY,
                decision = offerDecision(),
                evidence = null,
                shiftForecast = null,
                zoneOfferFlow = ZoneOfferFlowBriefing(
                    status = ZoneOfferFlowBriefingStatus.LOW_QUALITY,
                    headlineArabic = "جودة العروض ضعيفة",
                    detailArabic = "عينة محلية صغيرة.",
                    observedDecisionCount = 5,
                    acceptCount = 0,
                    waitCount = 2,
                    skipCount = 3,
                ),
                zoneReposition = null,
                stableMovementZoneId = null,
                confirmedRouteZoneIds = emptySet(),
                latestOfferId = "offer-1",
            ),
        )

        assertEquals(UnifiedDrivingAction.ACCEPT_OFFER, result.finalDecision?.action)
        assertEquals(CaptainIntelligenceStatus.GUARDED, result.status)
        assertFalse(result.guardApplied)
        assertTrue(result.cautions.any { it.contains("عينة محلية") })
    }

    @Test
    fun oldOfferResultIsRejectedWhenLiveOfferIdChanges() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            CaptainIntelligenceInput(
                nowEpochMillis = 1_000_000L,
                phase = DrivingPhase.SEARCHING_EMPTY,
                decision = offerDecision(offerId = "old-offer"),
                evidence = readyEvidence(),
                shiftForecast = forecast(ShiftForecastStatus.ON_TRACK),
                zoneOfferFlow = null,
                zoneReposition = null,
                stableMovementZoneId = null,
                confirmedRouteZoneIds = emptySet(),
                latestOfferId = "new-offer",
            ),
        )

        assertEquals(CaptainIntelligenceStatus.BLOCKED, result.status)
        assertEquals(UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, result.finalDecision?.action)
        assertTrue(result.guardApplied)
        assertTrue(result.cautions.any { it.contains("معرّف بطاقة الاقتصاد") })
    }

    @Test
    fun movementWaitingForStabilityNeverBecomesAnImmediateMove() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(
                decision = moveDecision(status = UnifiedDrivingDecisionStatus.PENDING_STABILITY),
            ),
        )

        assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.finalDecision?.action)
        assertEquals(UnifiedDrivingDecisionStatus.PENDING_STABILITY, result.finalDecision?.status)
    }

    @Test
    fun absentDecisionProducesNoInventedRecommendation() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(decision = null),
        )

        assertEquals(CaptainIntelligenceStatus.WAITING_FOR_SIGNALS, result.status)
        assertEquals(null, result.finalDecision)
        assertNotNull(result.headlineArabic)
    }

    @Test
    fun waitRecommendationForTheCurrentOfferMustMatchTheLiveOfferId() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            CaptainIntelligenceInput(
                nowEpochMillis = 1_000_000L,
                phase = DrivingPhase.SEARCHING_EMPTY,
                decision = waitOfferDecision("old-offer"),
                evidence = null,
                shiftForecast = null,
                zoneOfferFlow = null,
                zoneReposition = null,
                stableMovementZoneId = null,
                confirmedRouteZoneIds = emptySet(),
                latestOfferId = "new-offer",
            ),
        )

        assertEquals(UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, result.finalDecision?.action)
        assertEquals(CaptainIntelligenceStatus.BLOCKED, result.status)
    }

    @Test
    fun genericWaitWithoutOfferIdIsNotMistakenForAStaleOffer() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            CaptainIntelligenceInput(
                nowEpochMillis = 1_000_000L,
                phase = DrivingPhase.SEARCHING_EMPTY,
                decision = UnifiedDrivingDecision(
                    action = UnifiedDrivingAction.WAIT_FOR_OFFER,
                    status = UnifiedDrivingDecisionStatus.READY,
                    interactionMode = DriverInteractionMode.SCREEN_ALLOWED,
                    headlineArabic = "انتظر",
                    spokenMessageArabic = "انتظر عرضًا أفضل",
                    reasonArabic = "لا يوجد عرض حالي.",
                ),
                evidence = null,
                shiftForecast = null,
                zoneOfferFlow = null,
                zoneReposition = null,
                stableMovementZoneId = null,
                confirmedRouteZoneIds = emptySet(),
                latestOfferId = null,
            ),
        )

        assertEquals(UnifiedDrivingAction.WAIT_FOR_OFFER, result.finalDecision?.action)
        assertFalse(result.guardApplied)
    }

    @Test
    fun unknownDrivingPhaseCannotKeepAZoneMovementRecommendation() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            movementInput().copy(phase = DrivingPhase.UNKNOWN),
        )

        assertEquals(CaptainIntelligenceStatus.BLOCKED, result.status)
        assertEquals(UnifiedDrivingAction.NEEDS_DATA, result.finalDecision?.action)
        assertTrue(result.guardApplied)
        assertTrue(result.cautions.any { it.contains("UNKNOWN") })
    }

    @Test
    fun conflictingEconomicRecommendationInvalidatesTheOfferActionAndAmounts() {
        val result = CaptainIntelligenceOrchestrator.reconcile(
            CaptainIntelligenceInput(
                nowEpochMillis = 1_000_000L,
                phase = DrivingPhase.SEARCHING_EMPTY,
                decision = offerDecision().copy(offerRecommendation = ShiftRecommendation.SKIP),
                evidence = readyEvidence(),
                shiftForecast = forecast(ShiftForecastStatus.ON_TRACK),
                zoneOfferFlow = null,
                zoneReposition = null,
                stableMovementZoneId = null,
                confirmedRouteZoneIds = emptySet(),
                latestOfferId = "offer-1",
            ),
        )

        assertEquals(CaptainIntelligenceStatus.BLOCKED, result.status)
        assertEquals(UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, result.finalDecision?.action)
        assertEquals(null, result.finalDecision?.offerRecommendation)
        assertEquals(null, result.finalDecision?.estimatedNetEgp)
        assertTrue(result.guardApplied)
    }

    @Test
    fun offerActionCannotPassWithoutDriverConfirmationOrAfterAnAutomaticAction() {
        listOf(
            offerDecision().copy(requiresDriverConfirmation = false),
            offerDecision().copy(automaticRideActionPerformed = true),
        ).forEach { unsafeDecision ->
            val result = CaptainIntelligenceOrchestrator.reconcile(
                CaptainIntelligenceInput(
                    nowEpochMillis = 1_000_000L,
                    phase = DrivingPhase.SEARCHING_EMPTY,
                    decision = unsafeDecision,
                    evidence = readyEvidence(),
                    shiftForecast = forecast(ShiftForecastStatus.ON_TRACK),
                    zoneOfferFlow = null,
                    zoneReposition = null,
                    stableMovementZoneId = null,
                    confirmedRouteZoneIds = emptySet(),
                    latestOfferId = "offer-1",
                ),
            )

            assertEquals(CaptainIntelligenceStatus.BLOCKED, result.status)
            assertEquals(UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, result.finalDecision?.action)
            assertEquals(null, result.finalDecision?.estimatedNetEgp)
            assertTrue(result.guardApplied)
        }
    }

    private fun waitOfferDecision(offerId: String) = UnifiedDrivingDecision(
        action = UnifiedDrivingAction.WAIT_FOR_OFFER,
        status = UnifiedDrivingDecisionStatus.READY,
        interactionMode = DriverInteractionMode.SCREEN_ALLOWED,
        headlineArabic = "انتظر",
        spokenMessageArabic = "انتظر عرضًا أفضل",
        reasonArabic = "توصية اقتصادية للعرض الحالي.",
        sourceOfferId = offerId,
        offerRecommendation = ShiftRecommendation.WAIT,
        requiresDriverConfirmation = true,
        automaticRideActionPerformed = false,
    )

    private fun movementInput() = CaptainIntelligenceInput(
        nowEpochMillis = 1_000_000L,
        phase = DrivingPhase.SEARCHING_EMPTY,
        decision = moveDecision(),
        evidence = readyEvidence(),
        shiftForecast = forecast(ShiftForecastStatus.AT_RISK),
        zoneOfferFlow = null,
        zoneReposition = rankedZone("nasr-city"),
        stableMovementZoneId = "nasr-city",
        confirmedRouteZoneIds = setOf("nasr-city"),
        manualConfirmedRouteZoneId = null,
        latestOfferId = null,
    )

    private fun moveDecision(
        status: UnifiedDrivingDecisionStatus = UnifiedDrivingDecisionStatus.READY,
    ) = UnifiedDrivingDecision(
        action = UnifiedDrivingAction.MOVE_TO_ZONE,
        status = status,
        interactionMode = DriverInteractionMode.SCREEN_ALLOWED,
        headlineArabic = "تحرك إلى منطقة أفضل",
        spokenMessageArabic = "تحرك بعد المراجعة",
        reasonArabic = "اختبار",
        destinationZoneId = "nasr-city",
    )

    private fun offerDecision(offerId: String = "offer-1") = UnifiedDrivingDecision(
        action = UnifiedDrivingAction.ACCEPT_OFFER,
        status = UnifiedDrivingDecisionStatus.READY,
        interactionMode = DriverInteractionMode.SCREEN_ALLOWED,
        headlineArabic = "اقبل",
        spokenMessageArabic = "راجع العرض",
        reasonArabic = "اختبار",
        sourceOfferId = offerId,
        offerRecommendation = ShiftRecommendation.ACCEPT,
        requiresDriverConfirmation = true,
        automaticRideActionPerformed = false,
    )

    private fun readyEvidence() = DecisionEvidenceFusionReport(
        readiness = DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW,
        evidenceScore = 0.85,
        minimumScoreForDriverReview = 0.60,
        dimensions = emptyList(),
        missingRequiredDimensions = emptyList(),
        ignoredObservationCount = 0,
    )

    private fun forecast(status: ShiftForecastStatus) = ShiftGoalForecast(
        status = status,
        goalGapEgp = 100.0,
        requiredNetPerHourEgp = 100.0,
        requiredNetPerKmEgp = 10.0,
        projectedAdditionalNetEgp = 80.0,
        capacityByTimeEgp = 90.0,
        capacityByDistanceEgp = 80.0,
        limitingConstraint = ShiftForecastConstraint.DISTANCE,
        evidenceSource = ZonePerformanceEvidenceSource.COMPLETED_RIDES,
        sampleCount = 5,
        reasonArabic = "توقع تجريبي.",
    )

    private fun rankedZone(zoneId: String) = ZoneRepositionReport(
        currentExpectedNetIfStayingEgp = 100.0,
        goalGapEgp = 150.0,
        recommendedZoneId = zoneId,
        assessments = listOf(
            ZoneRepositionAssessment(
                zoneId = zoneId,
                rank = 1,
                status = ZoneRepositionStatus.RECOMMEND_MOVE,
                expectedNetAfterMoveEgp = 150.0,
                repositionCostEgp = 10.0,
                expectedAdvantageEgp = 50.0,
                requiredAdvantageEgp = 20.0,
                reason = "ميزة انتقال موجبة.",
            ),
        ),
        blockingReason = null,
    )
}
