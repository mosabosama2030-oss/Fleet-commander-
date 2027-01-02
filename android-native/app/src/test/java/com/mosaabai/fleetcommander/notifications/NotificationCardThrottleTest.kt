package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationCardThrottleTest {

    @Test
    fun aCardWithAPriceAlwaysShows() {
        assertTrue(NotificationCardThrottle.shouldShow(1_000L, lastPriceLessCardAtMillis = 999L, isPriceLess = false))
        assertTrue(NotificationCardThrottle.shouldShow(1_000L, lastPriceLessCardAtMillis = null, isPriceLess = false))
    }

    @Test
    fun theFirstPriceLessCardShowsAndTheNextOneWaits() {
        val first = 10_000L
        assertTrue(NotificationCardThrottle.shouldShow(first, null, isPriceLess = true))
        assertFalse(NotificationCardThrottle.shouldShow(first + 5_000L, first, isPriceLess = true))
        assertFalse(NotificationCardThrottle.shouldShow(first + 29_999L, first, isPriceLess = true))
        assertTrue(NotificationCardThrottle.shouldShow(first + 30_000L, first, isPriceLess = true))
    }

    @Test
    fun aClockThatWentBackwardsDoesNotSilenceTheCard() {
        assertTrue(NotificationCardThrottle.shouldShow(1_000L, lastPriceLessCardAtMillis = 5_000L, isPriceLess = true))
        assertFalse(NotificationCardThrottle.shouldShow(0L, null, isPriceLess = false))
    }
}
