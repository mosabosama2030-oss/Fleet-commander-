package com.mosaabai.fleetcommander.driving

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class DrivingTelemetryStoreDeviceTest {
    @Test
    fun encryptedPhaseStartAndReturnPhasesRoundTripThroughKeystore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedId = "phase-" + UUID.randomUUID().toString().replace("-", "").take(20)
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
    @Test
    fun concurrentTelemetryStoreInstancesPreserveIndependentFieldUpdates() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedId = "r" + UUID.randomUUID().toString().replace("-", "").take(20)
        val first = DrivingTelemetryStore(context, isolatedId)
        val second = DrivingTelemetryStore(context, isolatedId)
        val start = CountDownLatch(1)
        val finished = CountDownLatch(2)
        val failure = AtomicReference<Throwable?>(null)
        val executor = Executors.newFixedThreadPool(2)

        try {
            first.startShift("concurrent-shift")
            executor.execute {
                try {
                    start.await()
                    first.updatePhase(DrivingPhase.EMPTY_RETURNING)
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                } finally {
                    finished.countDown()
                }
            }
            executor.execute {
                try {
                    start.await()
                    second.updateZoneResolution(9)
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                } finally {
                    finished.countDown()
                }
            }

            start.countDown()
            assertTrue("Concurrent telemetry writes did not finish", finished.await(30, TimeUnit.SECONDS))
            failure.get()?.let { throw AssertionError("Concurrent telemetry update failed", it) }

            val reloaded = first.load()
            assertEquals(DrivingPhase.EMPTY_RETURNING, reloaded.phase)
            assertEquals(9, reloaded.zoneResolution)
        } finally {
            executor.shutdownNow()
            first.clear()
        }
    }

}
