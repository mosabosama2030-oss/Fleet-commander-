package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun resetAllowsReprocessingAfterConsentOrServiceInterruption() {
        val gate = OfferFingerprintGate()

        assertTrue(gate.markIfChanged("offer-a"))
        gate.reset()

        assertTrue(gate.markIfChanged("offer-a"))
    }
}
