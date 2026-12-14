package com.mosaabai.fleetcommander.driving

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-process, read-only telemetry stream. It carries no raw location coordinates. */
object DrivingTelemetryEventBus {
    private val mutableSnapshots = MutableStateFlow(DrivingTelemetrySnapshot())
    val snapshots = mutableSnapshots.asStateFlow()
    @Volatile private var phaseChangeListener: ((DrivingPhase) -> Unit)? = null

    fun registerPhaseChangeListener(listener: ((DrivingPhase) -> Unit)?) {
        phaseChangeListener = listener
    }

    fun publish(snapshot: DrivingTelemetrySnapshot) {
        val previousPhase = mutableSnapshots.value.phase
        mutableSnapshots.value = snapshot
        if (snapshot.phase != previousPhase) phaseChangeListener?.invoke(snapshot.phase)
    }
}
