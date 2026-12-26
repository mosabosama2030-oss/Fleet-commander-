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

    @Volatile private var phaseChangeListener: ((DrivingTelemetrySnapshot, DrivingTelemetrySnapshot) -> Unit)? = null
    @Volatile private var shiftBudgetChangeListener: ((DrivingShiftBudget) -> Unit)? = null
    @Volatile private var zoneResolutionChangeListener: ((Int) -> Unit)? = null

    fun registerPhaseChangeListener(listener: ((DrivingTelemetrySnapshot, DrivingTelemetrySnapshot) -> Unit)?) {
        phaseChangeListener = listener
    }

    fun registerShiftBudgetChangeListener(listener: ((DrivingShiftBudget) -> Unit)?) {
        shiftBudgetChangeListener = listener
    }

    fun registerZoneResolutionChangeListener(listener: ((Int) -> Unit)?) {
        zoneResolutionChangeListener = listener
    }

    fun publish(snapshot: DrivingTelemetrySnapshot) {
        val previous = mutableSnapshots.value
        mutableSnapshots.value = snapshot
        if (
            snapshot.phase != previous.phase ||
            snapshot.phaseStartedAtEpochMillis != previous.phaseStartedAtEpochMillis ||
            snapshot.phaseStartGapCountAtStart != previous.phaseStartGapCountAtStart
        ) {
            phaseChangeListener?.invoke(previous, snapshot)
        }
        if (snapshot.shiftBudget != previous.shiftBudget) {
            shiftBudgetChangeListener?.invoke(snapshot.shiftBudget)
        }
        if (snapshot.zoneResolution != previous.zoneResolution) {
            zoneResolutionChangeListener?.invoke(snapshot.zoneResolution)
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
