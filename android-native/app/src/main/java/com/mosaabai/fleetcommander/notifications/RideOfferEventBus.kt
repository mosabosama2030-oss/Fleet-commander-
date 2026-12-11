package com.mosaabai.fleetcommander.notifications

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object RideOfferEventBus {
    private val mutableEvents = MutableSharedFlow<RideOfferEvent>(
        replay = 1,
        extraBufferCapacity = 32,
    )

    val events = mutableEvents.asSharedFlow()

    fun publish(event: RideOfferEvent) {
        mutableEvents.tryEmit(event)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun clearReplayCache() {
        mutableEvents.resetReplayCache()
    }
}
