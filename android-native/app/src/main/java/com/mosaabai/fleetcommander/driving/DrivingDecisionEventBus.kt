package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-process bridge from the live economics session to the unified driving arbiter. */
object DrivingDecisionEventBus {
    private val mutableCurrent = MutableStateFlow<ShiftDecisionCard?>(null)
    val current: StateFlow<ShiftDecisionCard?> = mutableCurrent.asStateFlow()

    /** The caller must publish only a card linked to the currently live offer ID. */
    @Synchronized
    fun publish(card: ShiftDecisionCard?) {
        mutableCurrent.value = card
    }
}
