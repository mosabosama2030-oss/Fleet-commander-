package com.mosaabai.fleetcommander.notifications

/**
 * How long a parsed offer stays in the encrypted inbox: the last
 * [MAX_EVENTS] offers, and nothing older than [MAX_AGE_MILLIS].
 *
 * Retention is applied on every write, so the file cannot quietly grow into a
 * history of the driver's working day. A shift is at most a day long, and the
 * inbox exists to survive a process restart, not to keep records.
 */
object RideOfferRetentionPolicy {
    const val MAX_EVENTS = 30
    const val MAX_AGE_MILLIS = 24L * 60L * 60L * 1000L

    fun retain(events: List<RideOfferEvent>, nowEpochMillis: Long): List<RideOfferEvent> =
        events
            .asSequence()
            .filter { isFreshEnough(it.receivedAtEpochMillis, nowEpochMillis) }
            .sortedBy { it.receivedAtEpochMillis }
            .toList()
            .takeLast(MAX_EVENTS)

    private fun isFreshEnough(receivedAtEpochMillis: Long, nowEpochMillis: Long): Boolean {
        if (receivedAtEpochMillis <= 0L) return false
        // A timestamp ahead of the clock is kept: the device clock moved, the offer did not.
        if (receivedAtEpochMillis > nowEpochMillis) return true
        return nowEpochMillis - receivedAtEpochMillis <= MAX_AGE_MILLIS
    }
}
