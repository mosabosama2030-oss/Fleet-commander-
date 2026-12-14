package com.mosaabai.fleetcommander.driving

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-process, read-only telemetry stream. It carries no raw location coordinates. */
object DrivingTelemetryEventBus {
    private val mutableSnapshots = MutableStateFlow(DrivingTelemetrySnapshot())
    val snapshots = mutableSnapshots.asStateFlow()

    fun publish(snapshot: DrivingTelemetrySnapshot) {
        mutableSnapshots.value = snapshot
    }
}
