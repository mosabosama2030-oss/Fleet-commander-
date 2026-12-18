package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The current live offer and only the economics card belonging to that exact offer. */
data class LiveOfferDecisionSnapshot(
    val offer: RideOfferEvent,
    val decision: ShiftDecisionCard?,
)

/** In-process bridge from the live economics session to the unified driving arbiter. */
object DrivingDecisionEventBus {
    private val mutableCurrent = MutableStateFlow<LiveOfferDecisionSnapshot?>(null)
    val current: StateFlow<LiveOfferDecisionSnapshot?> = mutableCurrent.asStateFlow()

    /** Null clears historical/replayed offers; mismatched cards are never attached. */
    @Synchronized
    fun publish(offer: RideOfferEvent?, card: ShiftDecisionCard?) {
        if (offer == null) {
            mutableCurrent.value = null
            return
        }
        mutableCurrent.value = LiveOfferDecisionSnapshot(
            offer = offer,
            decision = card?.takeIf { it.offerId == offer.id },
        )
    }
}
