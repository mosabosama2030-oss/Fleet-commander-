package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class OfferFingerprintGateTest {
    @Test
    fun suppressesAnUnchangedOfferUntilItIsReleasedForRetry() {
        val gate = OfferFingerprintGate()

        assertTrue(gate.markIfChanged("offer-a"))
        assertFalse(gate.markIfChanged("offer-a"))

        assertTrue(gate.retryAfterFailure("offer-a"))
        assertTrue(gate.markIfChanged("offer-a"))
        assertFalse(gate.markIfChanged("offer-a"))
    }

    @Test
    fun delayedFailureCannotClearANewerOfferFingerprint() {
        val gate = OfferFingerprintGate()

        assertTrue(gate.markIfChanged("offer-a"))
        assertTrue(gate.markIfChanged("offer-b"))

        assertFalse(gate.retryAfterFailure("offer-a"))
        assertFalse(gate.markIfChanged("offer-b"))
        assertTrue(gate.retryAfterFailure("offer-b"))
        assertTrue(gate.markIfChanged("offer-b"))
    }

    @Test
    fun onlyOneConcurrentSnapshotCanClaimAnUnchangedFingerprint() {
        val gate = OfferFingerprintGate()
        val start = CountDownLatch(1)
        val accepted = AtomicInteger(0)
        val workers = List(8) {
            Thread {
                start.await()
                if (gate.markIfChanged("same-offer")) {
                    accepted.incrementAndGet()
                }
            }.apply { start() }
        }

        start.countDown()
        workers.forEach { it.join(2_000) }

        assertTrue(workers.none { it.isAlive })
        assertEquals(1, accepted.get())
    }

    @Test
    fun resetAllowsReprocessingAfterConsentOrServiceInterruption() {
        val gate = OfferFingerprintGate()

        assertTrue(gate.markIfChanged("offer-a"))
        gate.reset()

        assertTrue(gate.markIfChanged("offer-a"))
    }
}
