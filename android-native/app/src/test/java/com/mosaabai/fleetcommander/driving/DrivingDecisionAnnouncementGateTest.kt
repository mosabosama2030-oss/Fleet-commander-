package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrivingDecisionAnnouncementGateTest {
    private val gate = DrivingDecisionAnnouncementGate()
    private val start = 100_000L
    private fun decision(
        status: UnifiedDrivingDecisionStatus = UnifiedDrivingDecisionStatus.READY,
        interaction: DriverInteractionMode = DriverInteractionMode.VOICE_ONLY,
    ) = UnifiedDrivingDecision(
        action = UnifiedDrivingAction.MOVE_TO_ZONE, status = status, interactionMode = interaction,
        headlineArabic = "تحرك", spokenMessageArabic = "تحرك بأمان", reasonArabic = "الوجهة مثبتة",
        destinationZoneId = "nasr-city",
    )
    @Test fun ordinaryAdviceRequiresRepeatedStableObservation() {
        assertNull(gate.nextMessage(decision(), true, start))
        assertEquals("تحرك بأمان", gate.nextMessage(decision(), true, start + 5_000L))
    }
    @Test fun staleWarningIsImmediateAndDeduplicated() {
        assertEquals("تحرك بأمان", gate.nextMessage(decision(UnifiedDrivingDecisionStatus.STALE), true, start))
        assertNull(gate.nextMessage(decision(UnifiedDrivingDecisionStatus.STALE), true, start + 1_000L))
    }
    @Test fun screenOnlyDecisionIsNotSpoken() {
        assertNull(gate.nextMessage(decision(interaction = DriverInteractionMode.SCREEN_ALLOWED), true, start))
    }
    @Test fun disabledVoiceAndPendingMovementAreSilent() {
        assertNull(gate.nextMessage(decision(), false, start))
        assertNull(gate.nextMessage(decision(UnifiedDrivingDecisionStatus.PENDING_STABILITY), true, start + 1_000L))
    }
}
