package com.mosaabai.fleetcommander.notifications

import com.mosaabai.fleetcommander.shift.OfferVerdictCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process bridge from the offer verdict to whatever is showing it.
 *
 * The overlay and the heads-up notification both read this, so a new offer
 * replaces the previous verdict instead of stacking on top of it.
 */
object OfferVerdictBus {
    private val mutableCurrent = MutableStateFlow<OfferVerdictCard?>(null)
    val current: StateFlow<OfferVerdictCard?> = mutableCurrent.asStateFlow()

    @Synchronized
    fun publish(card: OfferVerdictCard?) {
        mutableCurrent.value = card
    }

    @Synchronized
    fun clear(offerId: String? = null) {
        if (offerId == null || mutableCurrent.value?.offerId == offerId) {
            mutableCurrent.value = null
        }
    }
}
