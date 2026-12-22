package com.mosaabai.fleetcommander.notifications

/** Rate-limits noisy accessibility content-change events without delaying window transitions. */
internal class AccessibilityEventThrottle(
    private val minimumContentIntervalMillis: Long = DEFAULT_CONTENT_INTERVAL_MILLIS,
) {
    private var lastContentEventAtMillis: Long? = null

    init {
        require(minimumContentIntervalMillis >= 0L) { "minimumContentIntervalMillis cannot be negative" }
    }

    fun shouldProcess(signal: Signal, elapsedRealtimeMillis: Long): Boolean {
        if (elapsedRealtimeMillis < 0L) return false
        return when (signal) {
            Signal.WINDOW_STATE_CHANGED -> true
            Signal.OTHER -> false
            Signal.WINDOW_CONTENT_CHANGED -> {
                val previous = lastContentEventAtMillis
                if (previous == null || elapsedRealtimeMillis < previous ||
                    elapsedRealtimeMillis - previous >= minimumContentIntervalMillis
                ) {
                    lastContentEventAtMillis = elapsedRealtimeMillis
                    true
                } else false
            }
        }
    }

    enum class Signal { WINDOW_STATE_CHANGED, WINDOW_CONTENT_CHANGED, OTHER }

    companion object { const val DEFAULT_CONTENT_INTERVAL_MILLIS = 400L }
}
