package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrivingDecisionStabilityGateTest {
    private val gate = DrivingDecisionStabilityGate()
    private val start = 100_000L
    private fun move(zone: String = "nasr-city") = UnifiedDrivingDecision(
        action = UnifiedDrivingAction.MOVE_TO_ZONE, status = UnifiedDrivingDecisionStatus.READY,
        interactionMode = DriverInteractionMode.VOICE_ONLY, headlineArabic = "تحرك",
        spokenMessageArabic = "تحرك", reasonArabic = "ميزة اقتصادية مثبتة", destinationZoneId = zone,
    )
    @Test fun movementWaitsForTwoSeparatedObservations() {
        val first = gate.apply(move(), start)
        assertEquals(UnifiedDrivingAction.HOLD_POSITION, first.action)
        assertEquals(UnifiedDrivingDecisionStatus.PENDING_STABILITY, first.status)
        assertEquals(UnifiedDrivingAction.MOVE_TO_ZONE, gate.apply(move(), start + 5_000L).action)
    }
    @Test fun rapidDuplicateDoesNotConfirm() {
        gate.apply(move(), start)
        assertEquals(UnifiedDrivingDecisionStatus.PENDING_STABILITY, gate.apply(move(), start + 1_000L).status)
        assertEquals(UnifiedDrivingAction.MOVE_TO_ZONE, gate.apply(move(), start + 5_000L).action)
    }
    @Test fun changedDestinationWithdrawsPreviousMove() {
        gate.apply(move("nasr-city"), start)
        val changed = gate.apply(move("maadi"), start + 5_000L)
        assertEquals(UnifiedDrivingAction.HOLD_POSITION, changed.action)
        assertEquals("maadi", changed.destinationZoneId)
    }
    @Test fun nonMoveDecisionCancelsPendingRecommendation() {
        gate.apply(move(), start)
        val wait = move().copy(action = UnifiedDrivingAction.WAIT_IN_ZONE)
        assertEquals(wait, gate.apply(wait, start + 1_000L))
        assertEquals(UnifiedDrivingDecisionStatus.PENDING_STABILITY, gate.apply(move(), start + 5_000L).status)
    }
    @Test fun longGapRestartsStabilityWindow() {
        gate.apply(move(), start)
        assertEquals(UnifiedDrivingDecisionStatus.PENDING_STABILITY, gate.apply(move(), start + 30_000L).status)
    }
    @Test fun clockRollbackWithdrawsAnAlreadyConfirmedMove() {
        gate.apply(move(), start)
        gate.apply(move(), start + 5_000L)
        val rollback = gate.apply(move(), start + 1_000L)
        assertEquals(UnifiedDrivingAction.HOLD_POSITION, rollback.action)
        assertEquals(UnifiedDrivingDecisionStatus.PENDING_STABILITY, rollback.status)
    }
    @Test fun missingDestinationCannotAuthorizeMovement() {
        val result = gate.apply(move().copy(destinationZoneId = null), start)
        assertEquals(UnifiedDrivingAction.HOLD_POSITION, result.action)
        assertEquals(UnifiedDrivingDecisionStatus.NEEDS_DATA, result.status)
        assertNull(result.destinationZoneId)
    }
}
