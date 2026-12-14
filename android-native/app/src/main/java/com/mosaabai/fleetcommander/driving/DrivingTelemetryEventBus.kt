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
    @Volatile private var shiftBudgetChangeListener: ((DrivingShiftBudget) -> Unit)? = null

    fun registerPhaseChangeListener(listener: ((DrivingPhase) -> Unit)?) {
        phaseChangeListener = listener
    }

    fun registerShiftBudgetChangeListener(listener: ((DrivingShiftBudget) -> Unit)?) {
        shiftBudgetChangeListener = listener
    }

    fun publish(snapshot: DrivingTelemetrySnapshot) {
        val previous = mutableSnapshots.value
        mutableSnapshots.value = snapshot
        if (snapshot.phase != previous.phase) phaseChangeListener?.invoke(snapshot.phase)
        if (snapshot.shiftBudget != previous.shiftBudget) {
            shiftBudgetChangeListener?.invoke(snapshot.shiftBudget)
        }
    }

    fun publishClearAcknowledgement(requestId: String, success: Boolean) {
        if (requestId.isNotBlank()) {
            mutableClearAcknowledgements.tryEmit(
                DrivingTelemetryClearAcknowledgement(requestId, success)
            )
        }
    }
}
