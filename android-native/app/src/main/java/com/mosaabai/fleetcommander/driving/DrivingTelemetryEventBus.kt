package com.mosaabai.fleetcommander.driving

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class DrivingTelemetryClearAcknowledgement(
    val requestId: String,
    val success: Boolean
)

/** In-process, read-only telemetry stream. It carries no raw location coordinates. */
object DrivingTelemetryEventBus {
    private val mutableSnapshots = MutableStateFlow(DrivingTelemetrySnapshot())
    val snapshots = mutableSnapshots.asStateFlow()
    private val mutableClearAcknowledgements =
        MutableSharedFlow<DrivingTelemetryClearAcknowledgement>(extraBufferCapacity = 8)
    val clearAcknowledgements = mutableClearAcknowledgements.asSharedFlow()

    @Volatile private var phaseChangeListener: ((DrivingPhase) -> Unit)? = null

    fun registerPhaseChangeListener(listener: ((DrivingPhase) -> Unit)?) {
        phaseChangeListener = listener
    }

    fun publish(snapshot: DrivingTelemetrySnapshot) {
        val previousPhase = mutableSnapshots.value.phase
        mutableSnapshots.value = snapshot
        if (snapshot.phase != previousPhase) phaseChangeListener?.invoke(snapshot.phase)
    }

    fun publishClearAcknowledgement(requestId: String, success: Boolean) {
        if (requestId.isNotBlank()) {
            mutableClearAcknowledgements.tryEmit(
                DrivingTelemetryClearAcknowledgement(requestId, success)
            )
        }
    }
}
