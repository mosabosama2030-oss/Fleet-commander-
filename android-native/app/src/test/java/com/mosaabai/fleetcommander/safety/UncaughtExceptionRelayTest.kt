package com.mosaabai.fleetcommander.safety

import org.junit.Assert.assertEquals
import org.junit.Test

class UncaughtExceptionRelayTest {

    private class RecorderFailure : RuntimeException("recorder broke")

    @Test
    fun recordsTheFailureBeforeHandingOver() {
        val events = mutableListOf<String>()
        val relay = UncaughtExceptionRelay(
            recorder = { screen, error -> events.add("record:$screen:${error.message}") },
            screenProvider = { "screen:offers" },
            delegate = { _, _ -> events.add("delegate") },
        )

        relay.uncaughtException(Thread.currentThread(), IllegalStateException("boom"))

        assertEquals(listOf("record:screen:offers:boom", "delegate"), events)
    }

    @Test
    fun recorderFailureNeverBlocksTheHandOver() {
        val events = mutableListOf<String>()
        val relay = UncaughtExceptionRelay(
            recorder = { _, _ -> throw RecorderFailure() },
            screenProvider = { "screen:shift" },
            delegate = { _, _ -> events.add("delegate") },
        )

        relay.uncaughtException(Thread.currentThread(), IllegalStateException("boom"))

        assertEquals(listOf("delegate"), events)
    }

    @Test
    fun handOverKeepsTheOriginalThreadAndError() {
        var handedThread: Thread? = null
        var handedError: Throwable? = null
        val relay = UncaughtExceptionRelay(
            recorder = { _, _ -> },
            screenProvider = { CrashScreenTracker.current() },
            delegate = { thread, error ->
                handedThread = thread
                handedError = error
            },
        )
        val thread = Thread("worker")
        val error = IllegalStateException("boom")

        relay.uncaughtException(thread, error)

        assertEquals(thread, handedThread)
        assertEquals(error, handedError)
    }
}
