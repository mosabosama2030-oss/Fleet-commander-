package com.mosaabai.fleetcommander.notifications

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Monotonic live-offer publication gate.
 *
 * A durable inbox watermark must be loaded before the service publishes live events.
 * This prevents a process restart from resetting the ordering floor and allowing an
 * older notification still present in Android's notification shade to become "current".
 */
internal class MonotonicRideOfferPublisher(
    private val emit: (RideOfferEvent) -> Boolean,
    initiallyInitialized: Boolean = true,
) {
    private var latestPublishedAtEpochMillis: Long? = null
    private var initialized = initiallyInitialized

    /**
     * Seeds or advances the publication floor from durable inbox state.
     * Repeated service connections can never move this floor backwards.
     */
    @Synchronized
    fun initialize(latestPersistedAtEpochMillis: Long?) {
        if (latestPersistedAtEpochMillis != null &&
            (latestPublishedAtEpochMillis == null ||
                latestPersistedAtEpochMillis > latestPublishedAtEpochMillis!!)
        ) {
            latestPublishedAtEpochMillis = latestPersistedAtEpochMillis
        }
        initialized = true
    }

    @Synchronized
    fun publish(event: RideOfferEvent): Boolean {
        if (!initialized) return false
        val latest = latestPublishedAtEpochMillis
        // Same-millisecond timestamps are ambiguous; the durable inbox keeps both,
        // but the transient decision path does not replace its current offer.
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

    private val publisher = MonotonicRideOfferPublisher(
        emit = { event -> mutableEvents.tryEmit(event) },
        initiallyInitialized = false,
    )

    val events = mutableEvents.asSharedFlow()

    /** Seed from the encrypted inbox before the notification service publishes events. */
    internal fun initializeLatestTimestamp(latestPersistedAtEpochMillis: Long?) {
        publisher.initialize(latestPersistedAtEpochMillis)
    }

    /** Returns false for pre-hydration, duplicate, older, or same-millisecond events. */
    fun publish(event: RideOfferEvent): Boolean = publisher.publish(event)
}
