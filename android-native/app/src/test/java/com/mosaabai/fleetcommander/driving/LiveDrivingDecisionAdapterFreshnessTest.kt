package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.InMotionAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LiveDrivingDecisionAdapterFreshnessTest {
    private val now = 100_000L

    private fun decisionForFixAge(ageMillis: Long) =
        LiveDrivingDecisionAdapter().evaluate(
            telemetry = DrivingTelemetrySnapshot(
                phase = DrivingPhase.SEARCHING_EMPTY,
                speedKmh = 0.0,
                lastFixEpochMillis = now - ageMillis,
            ),
            inputs = LiveShiftDecisionInputs(
                targetNetEgp = 1_000.0,
                actualNetEgp = 500.0,
                remainingMinutes = 120.0,
                remainingKilometers = 100.0,
                vehicleCosts = null,
            ),
            nowEpochMillis = now,
        )

    @Test
    fun exactThirtySecondBoundaryRemainsUsable() {
        assertNotEquals(
            InMotionAction.STALE_TELEMETRY,
            decisionForFixAge(30_000L).action,
        )
    }

    @Test
    fun anyAgeBeyondThirtySecondsFailsTheDecisionFreshnessGate() {
        assertEquals(
            InMotionAction.STALE_TELEMETRY,
            decisionForFixAge(30_001L).action,
        )
        assertEquals(
            InMotionAction.STALE_TELEMETRY,
            decisionForFixAge(30_999L).action,
        )
    }
}
