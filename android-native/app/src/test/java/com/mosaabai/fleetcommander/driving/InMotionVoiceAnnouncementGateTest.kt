package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import com.mosaabai.fleetcommander.shift.InMotionAction
import com.mosaabai.fleetcommander.shift.InMotionDecision
import com.mosaabai.fleetcommander.shift.InMotionPhase
import com.mosaabai.fleetcommander.shift.ShiftGoalRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InMotionVoiceAnnouncementGateTest {
    private val now = 1_800_000_000_000L

    private fun decision(
        action: InMotionAction = InMotionAction.WAIT_IN_CURRENT_ZONE,
        phase: InMotionPhase = InMotionPhase.SEARCHING_EMPTY,
        message: String = "ابقَ في منطقتك الحالية وانتظر.",
    ) = InMotionDecision(
        action = action,
        phase = phase,
        goalRisk = ShiftGoalRisk.AT_RISK,
        interactionMode = DriverInteractionMode.VOICE_ONLY,
        headlineArabic = "توصية تشغيلية",
        spokenMessageArabic = message,
        reasonArabic = "اختبار",
    )

    private fun input(
        phase: DrivingPhase = DrivingPhase.SEARCHING_EMPTY,
        speed: Double? = 25.0,
        fixAt: Long? = now - 1_000L,
        timestamp: Long = now,
        voiceEnabled: Boolean = true,
        currentDecision: InMotionDecision? = decision(),
    ) = InMotionVoiceAnnouncementInput(
        phase = phase,
        speedKmh = speed,
        lastLocationFixEpochMillis = fixAt,
        nowEpochMillis = timestamp,
        voiceEnabled = voiceEnabled,
        decision = currentDecision,
    )

    private fun stable(gate: InMotionVoiceAnnouncementGate, value: InMotionVoiceAnnouncementInput = input()): String? {
        assertNull(gate.nextMessage(value))
        return gate.nextMessage(value.copy(nowEpochMillis = value.nowEpochMillis + 5_000L))
    }

    @Test
    fun ordinaryAdviceRequiresTwoConsistentObservationsAcrossTheStabilityWindow() {
        val gate = InMotionVoiceAnnouncementGate()

        assertNull(gate.nextMessage(input()))
        assertEquals("ابقَ في منطقتك الحالية وانتظر.", gate.nextMessage(input(timestamp = now + 5_000L)))
    }

    @Test
    fun transientRecommendationFlipDoesNotGetAnnounced() {
        val gate = InMotionVoiceAnnouncementGate()
        assertNull(gate.nextMessage(input()))
        assertNull(gate.nextMessage(input(
            timestamp = now + 5_000L,
            currentDecision = decision(InMotionAction.REPOSITION_TO_BETTER_ZONE, message = "تحرك إلى المنطقة البديلة."),
        )))
        assertNull(gate.nextMessage(input(
            timestamp = now + 10_000L,
            currentDecision = decision(InMotionAction.WAIT_IN_CURRENT_ZONE),
        )))
        assertEquals("ابقَ في منطقتك الحالية وانتظر.", gate.nextMessage(input(timestamp = now + 15_000L)))
    }

    @Test
    fun staleTelemetryWarningIsImmediateAndDeduplicated() {
        val gate = InMotionVoiceAnnouncementGate()
        val stale = decision(
            action = InMotionAction.STALE_TELEMETRY,
            message = "إشارة الموقع قديمة؛ لا تعتمد عليها.",
        )

        assertEquals(
            "إشارة الموقع قديمة؛ لا تعتمد عليها.",
            gate.nextMessage(input(fixAt = now - 45_000L, currentDecision = stale)),
        )
        assertNull(gate.nextMessage(input(
            timestamp = now + 5_000L,
            fixAt = now - 40_000L,
            currentDecision = stale,
        )))
    }

    @Test
    fun veryOldTelemetryCannotReplayAStaleWarning() {
        val gate = InMotionVoiceAnnouncementGate()
        val stale = decision(action = InMotionAction.STALE_TELEMETRY)

        assertNull(gate.nextMessage(input(fixAt = now - 121_000L, currentDecision = stale)))
    }

    @Test
    fun silenceWhenVoiceIsDisabledStationaryOrSpeedIsUnknown() {
        val gate = InMotionVoiceAnnouncementGate()

        assertNull(gate.nextMessage(input(voiceEnabled = false)))
        assertNull(gate.nextMessage(input(speed = 0.0)))
        assertNull(gate.nextMessage(input(speed = null)))
        assertNull(gate.nextMessage(input(speed = Double.NaN)))
    }

    @Test
    fun unknownOrMismatchedOperationalPhaseNeverProducesSpeech() {
        val gate = InMotionVoiceAnnouncementGate()

        assertNull(gate.nextMessage(input(phase = DrivingPhase.UNKNOWN)))
        assertNull(gate.nextMessage(input(
            phase = DrivingPhase.PASSENGER_ONBOARD,
            currentDecision = decision(phase = InMotionPhase.SEARCHING_EMPTY),
        )))
    }

    @Test
    fun otherPhaseGuidanceCanBeSpokenOnceWhenConsistentlyMoving() {
        val gate = InMotionVoiceAnnouncementGate()
        val passenger = decision(
            action = InMotionAction.CONTINUE_PASSENGER_TRIP,
            phase = InMotionPhase.PASSENGER_ONBOARD,
            message = "أكمل الرحلة الحالية بأمان.",
        )

        assertNull(gate.nextMessage(input(phase = DrivingPhase.PASSENGER_ONBOARD, currentDecision = passenger)))
        assertEquals(
            "أكمل الرحلة الحالية بأمان.",
            gate.nextMessage(input(
                phase = DrivingPhase.PASSENGER_ONBOARD,
                timestamp = now + 5_000L,
                currentDecision = passenger,
            )),
        )
    }

    @Test
    fun cooldownPreventsRapidSpeechWhenTheDecisionChanges() {
        val gate = InMotionVoiceAnnouncementGate()
        assertNotNull(stable(gate))

        val changed = input(
            timestamp = now + 10_000L,
            currentDecision = decision(InMotionAction.REPOSITION_TO_BETTER_ZONE, message = "تحرك الآن."),
        )
        assertNull(gate.nextMessage(changed))
        assertNull(gate.nextMessage(changed.copy(nowEpochMillis = now + 15_000L)))
        assertEquals("تحرك الآن.", gate.nextMessage(changed.copy(nowEpochMillis = now + 25_000L)))
    }

    @Test
    fun resetClearsDeduplicationAndClockRollbackFailsClosed() {
        val gate = InMotionVoiceAnnouncementGate()
        assertNotNull(stable(gate))
        assertNull(gate.nextMessage(input(timestamp = now - 1L)))
        gate.reset()
        assertNotNull(stable(gate))
    }

    @Test
    fun screenAllowedDecisionDoesNotReachTheVoiceChannel() {
        val gate = InMotionVoiceAnnouncementGate()
        val screenDecision = decision().copy(interactionMode = DriverInteractionMode.SCREEN_ALLOWED)

        assertNull(gate.nextMessage(input(currentDecision = screenDecision)))
    }
}
