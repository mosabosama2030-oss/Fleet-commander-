package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityEventThrottleTest {
    @Test fun windowTransitionsAreNeverDelayed() {
        val throttle = AccessibilityEventThrottle()
        assertTrue(throttle.shouldProcess(AccessibilityEventThrottle.Signal.WINDOW_STATE_CHANGED, 100L))
        assertTrue(throttle.shouldProcess(AccessibilityEventThrottle.Signal.WINDOW_STATE_CHANGED, 101L))
    }

    @Test fun contentChangesAreRateLimited() {
        val throttle = AccessibilityEventThrottle()
        assertTrue(throttle.shouldProcess(AccessibilityEventThrottle.Signal.WINDOW_CONTENT_CHANGED, 100L))
        assertFalse(throttle.shouldProcess(AccessibilityEventThrottle.Signal.WINDOW_CONTENT_CHANGED, 499L))
        assertTrue(throttle.shouldProcess(AccessibilityEventThrottle.Signal.WINDOW_CONTENT_CHANGED, 500L))
    }

    @Test fun clockReversalResetsTheContentWindowAndInvalidTimeIsRejected() {
        val throttle = AccessibilityEventThrottle()
        assertFalse(throttle.shouldProcess(AccessibilityEventThrottle.Signal.WINDOW_CONTENT_CHANGED, -1L))
        assertTrue(throttle.shouldProcess(AccessibilityEventThrottle.Signal.WINDOW_CONTENT_CHANGED, 1_000L))
        assertTrue(throttle.shouldProcess(AccessibilityEventThrottle.Signal.WINDOW_CONTENT_CHANGED, 900L))
    }

    @Test fun unrelatedSignalsAreIgnored() {
        assertFalse(AccessibilityEventThrottle().shouldProcess(AccessibilityEventThrottle.Signal.OTHER, 1_000L))
    }
}
