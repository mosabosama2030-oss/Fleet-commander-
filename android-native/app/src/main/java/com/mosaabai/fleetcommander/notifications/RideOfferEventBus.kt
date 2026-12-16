package com.mosaabai.fleetcommander.notifications

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object RideOfferEventBus {
    private val mutableEvents = MutableSharedFlow<RideOfferEvent>(
        replay = 1,
        extraBufferCapacity = 32,
        // The encrypted inbox is durable history; the live bus must never reject
        // a newer offer because a UI collector is briefly busy.
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val events = mutableEvents.asSharedFlow()

    fun publish(event: RideOfferEvent): Boolean =
        mutableEvents.tryEmit(event)
}
