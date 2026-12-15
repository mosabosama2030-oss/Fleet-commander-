package com.mosaabai.fleetcommander.driving

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingScreenInteractionGateTest {
    private fun telemetry(
        phase: DrivingPhase = DrivingPhase.SEARCHING_EMPTY,
        fixAt: Long? = 100_000L,
        speed: Double? = 0.0,
    ) = DrivingTelemetrySnapshot(
        phase = phase,
        shiftId = "shift-1",
        speedKmh = speed,
        lastFixEpochMillis = fixAt,
        updatedAtEpochMillis = 100_000L,
    )

    @Test
    fun firstTimeSetupCanOpenTheGpsPermissionFlow() {
        assertTrue(
            DrivingScreenInteractionGate.canInteract(
                telemetry(phase = DrivingPhase.UNKNOWN, fixAt = null, speed = null),
                nowEpochMillis = 100_000L,
            )
        )
    }

    @Test
    fun freshKnownStationaryFixAllowsScreenInteraction() {
        assertTrue(DrivingScreenInteractionGate.canInteract(telemetry(speed = 0.0), 100_000L))
        assertTrue(DrivingScreenInteractionGate.canInteract(telemetry(speed = 4.99), 100_000L))
    }

    @Test
    fun fiveKilometersPerHourLocksScreenInteraction() {
        assertFalse(DrivingScreenInteractionGate.canInteract(telemetry(speed = 5.0), 100_000L))
    }

    @Test
    fun staleZeroSpeedCannotUnlockScreenInteraction() {
        assertFalse(
            DrivingScreenInteractionGate.canInteract(
                telemetry(fixAt = 60_000L, speed = 0.0),
                nowEpochMillis = 100_000L,
            )
        )
    }

    @Test
    fun futureFixCannotUnlockScreenInteraction() {
        assertFalse(
            DrivingScreenInteractionGate.canInteract(
                telemetry(fixAt = 100_001L, speed = 0.0),
                nowEpochMillis = 100_000L,
            )
        )
    }

    @Test
    fun missingFixOrUnknownSpeedLocksAfterDrivingPhaseStarts() {
        assertFalse(
            DrivingScreenInteractionGate.canInteract(
                telemetry(fixAt = null, speed = null),
                nowEpochMillis = 100_000L,
            )
        )
        assertFalse(
            DrivingScreenInteractionGate.canInteract(
                telemetry(fixAt = 100_000L, speed = null),
                nowEpochMillis = 100_000L,
            )
        )
    }

    @Test
    fun negativeOrNonFiniteSpeedCannotUnlockScreenInteraction() {
        assertFalse(DrivingScreenInteractionGate.canInteract(telemetry(speed = -1.0), 100_000L))
        assertFalse(DrivingScreenInteractionGate.canInteract(telemetry(speed = Double.NaN), 100_000L))
        assertFalse(DrivingScreenInteractionGate.canInteract(telemetry(speed = Double.POSITIVE_INFINITY), 100_000L))
    }

    @Test
    fun gpsMustBeNoOlderThanThirtySeconds() {
        assertTrue(
            DrivingScreenInteractionGate.canInteract(
                telemetry(fixAt = 70_000L, speed = 0.0),
                nowEpochMillis = 100_000L,
            )
        )
        assertFalse(
            DrivingScreenInteractionGate.canInteract(
                telemetry(fixAt = 69_999L, speed = 0.0),
                nowEpochMillis = 100_000L,
            )
        )
    }
}
