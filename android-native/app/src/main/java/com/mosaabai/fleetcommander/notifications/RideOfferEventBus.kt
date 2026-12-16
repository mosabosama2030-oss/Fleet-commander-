package com.mosaabai.fleetcommander.notifications

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Serializes publication and rejects stale or timestamp-ambiguous offers.
 *
 * Notification callbacks may persist events concurrently. A coroutine that finishes
 * persisting an older notification after a newer one must not move live UI state back
 * to that older offer. Equal timestamps are ambiguous at millisecond precision, so
 * the first published event wins; both events remain available in the encrypted inbox.
 */
internal class MonotonicRideOfferPublisher(
    private val emit: (RideOfferEvent) -> Boolean,
) {
    private var latestPublishedAtEpochMillis: Long? = null

    @Synchronized
    fun publish(event: RideOfferEvent): Boolean {
        val latest = latestPublishedAtEpochMillis
        if (latest != null && event.receivedAtEpochMillis <= latest) return false

        val emitted = emit(event)
        if (emitted) latestPublishedAtEpochMillis = event.receivedAtEpochMillis
        return emitted
    }
}

object RideOfferEventBus {
    private val mutableEvents = MutableSharedFlow<RideOfferEvent>(
        replay = 1,
        extraBufferCapacity = 32,
        // The encrypted inbox is durable history; the live bus must never reject
        // a newer offer because a UI collector is briefly busy.
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val publisher = MonotonicRideOfferPublisher { event ->
        mutableEvents.tryEmit(event)
    }

    val events = mutableEvents.asSharedFlow()

    /** Returns false for duplicate, older, or same-millisecond ambiguous events. */
    fun publish(event: RideOfferEvent): Boolean = publisher.publish(event)
}
