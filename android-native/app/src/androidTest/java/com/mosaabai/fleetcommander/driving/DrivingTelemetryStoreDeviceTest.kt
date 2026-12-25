package com.mosaabai.fleetcommander.driving

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DrivingTelemetryStoreDeviceTest {
    @Test
    fun encryptedPhaseStartAndReturnPhasesRoundTripThroughKeystore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedId = "phase-" + UUID.randomUUID()
        val store = DrivingTelemetryStore(context, isolatedId)
        try {
            val saved = DrivingTelemetrySnapshot(
                phase = DrivingPhase.EMPTY_RETURNING,
                shiftId = "shift-phase-1",
                lastFixEpochMillis = 2_000_000L,
                updatedAtEpochMillis = 2_000_000L,
                phaseStartedAtEpochMillis = 1_900_000L,
                phaseStartGapCountAtStart = 0,
                unobservedGapCount = 0,
            )
            store.save(saved)
            val loaded = DrivingTelemetryStore(context, isolatedId).load()
            assertEquals(DrivingPhase.EMPTY_RETURNING, loaded.phase)
            assertEquals(1_900_000L, loaded.phaseStartedAtEpochMillis)
            assertEquals(0, loaded.phaseStartGapCountAtStart)

            val reposition = store.updatePhase(DrivingPhase.REPOSITIONING)
            assertEquals(DrivingPhase.REPOSITIONING, reposition.phase)
            assertTrue(reposition.phaseStartedAtEpochMillis!! >= 1_900_000L)
            val again = DrivingTelemetryStore(context, isolatedId).load()
            assertEquals(DrivingPhase.REPOSITIONING, again.phase)
            assertEquals(reposition.phaseStartedAtEpochMillis, again.phaseStartedAtEpochMillis)
            assertEquals(reposition.phaseStartGapCountAtStart, again.phaseStartGapCountAtStart)
        } finally {
            store.clear()
        }
    }
}
