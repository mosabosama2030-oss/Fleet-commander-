package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import com.mosaabai.fleetcommander.shift.InMotionContext
import com.mosaabai.fleetcommander.shift.InMotionDecision
import com.mosaabai.fleetcommander.shift.InMotionDecisionEngine
import com.mosaabai.fleetcommander.shift.InMotionPhase
import com.mosaabai.fleetcommander.shift.InMotionShiftBudget
import com.mosaabai.fleetcommander.shift.InMotionVehicleCosts
import com.mosaabai.fleetcommander.shift.InMotionZoneEstimate

enum class DrivingPhase {
    UNKNOWN,
    SEARCHING_EMPTY,
    APPROACHING_PICKUP_UNPAID,
    PASSENGER_ONBOARD,
    EMPTY_RETURNING,
    REPOSITIONING
}

/**
 * A raw location fix exists only in memory while calculating distance.
 * Coordinates are intentionally absent from the persisted telemetry snapshot.
 */
data class LocationPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val speedMetersPerSecond: Double?,
    val timestampEpochMillis: Long
)

data class DrivingShiftBudget(
    val targetNetEgp: Double? = null,
    val plannedMinutes: Double? = null,
    val maximumShiftKilometers: Double? = null,
    val distanceBeforeTrackingKm: Double? = null,
    val timeValueEgpPerHour: Double? = null,
    val pickupRemainingKm: Double? = null,
    val pickupRemainingMinutes: Double? = null,
    /** Explicit driver-entered net earned before/within this shift when ride records are incomplete. */
    val actualNetOverrideEgp: Double? = null,
    /** Manually reconciled kilometres missed during GPS gaps, measured from the vehicle trip meter. */
    val gpsGapDistanceCorrectionKm: Double? = null
) {
    fun isValid(): Boolean =
        targetNetEgp?.let { it.isFinite() && it >= 0.0 } != false &&
            plannedMinutes?.let { it.isFinite() && it > 0.0 } != false &&
            maximumShiftKilometers?.let { it.isFinite() && it > 0.0 } != false &&
            distanceBeforeTrackingKm?.let { it.isFinite() && it >= 0.0 } != false &&
            timeValueEgpPerHour?.let { it.isFinite() && it > 0.0 } != false &&
            pickupRemainingKm?.let { it.isFinite() && it >= 0.0 } != false &&
            pickupRemainingMinutes?.let { it.isFinite() && it >= 0.0 } != false &&
            actualNetOverrideEgp?.let { it.isFinite() } != false &&
            gpsGapDistanceCorrectionKm?.let { it.isFinite() && it >= 0.0 } != false
}

data class DrivingTelemetrySnapshot(
    val phase: DrivingPhase = DrivingPhase.UNKNOWN,
    val shiftId: String? = null,
    val accumulatedDistanceMeters: Double = 0.0,
    val speedKmh: Double? = null,
    val lastFixEpochMillis: Long? = null,
    val rejectedFixCount: Int = 0,
    val updatedAtEpochMillis: Long = 0L,
    val shiftBudget: DrivingShiftBudget = DrivingShiftBudget(),
    /** Coarse H3 cell only; raw latitude/longitude are never persisted. */
    val zoneCellId: String? = null,
    val zoneResolution: Int = H3ZoneCellAdapter.DEFAULT_RESOLUTION,
    /** Time the current H3 cell became the active empty-search area. */
    val zoneEnteredAtEpochMillis: Long? = null,
    /** Phase-scoped distance; raw coordinates remain memory-only. */
    val emptySearchDistanceMeters: Double = 0.0,
    val unpaidPickupDistanceMeters: Double = 0.0,
    val passengerTripDistanceMeters: Double = 0.0,
    /** Accepted fixes separated by an unobserved interval. Each one invalidates the prior gap correction. */
    val unobservedGapCount: Int = 0,
    /** Persisted phase start; prevents charging from a guessed time after process restart. */
    val phaseStartedAtEpochMillis: Long? = null,
    /** GPS gap count at the beginning of this phase; mismatch disables automatic duration billing. */
    val phaseStartGapCountAtStart: Int? = null
) {
    val accumulatedDistanceKm: Double
        get() = accumulatedDistanceMeters / 1_000.0

    val emptySearchDistanceKm: Double
        get() = emptySearchDistanceMeters / 1_000.0

    val unpaidPickupDistanceKm: Double
        get() = unpaidPickupDistanceMeters / 1_000.0

    val passengerTripDistanceKm: Double
        get() = passengerTripDistanceMeters / 1_000.0
}

/** Starts a fresh shift while preserving the driver's H3 resolution preference. */
fun DrivingTelemetrySnapshot.forNewShift(
    shiftId: String,
    nowEpochMillis: Long,
): DrivingTelemetrySnapshot {
    require(shiftId.isNotBlank() && shiftId.length <= 128) { "Shift ID is invalid" }
    require(nowEpochMillis >= 0L) { "Shift timestamp cannot be negative" }
    return copy(
        phase = DrivingPhase.UNKNOWN,
        shiftId = shiftId,
        phaseStartedAtEpochMillis = null,
        phaseStartGapCountAtStart = null,
        accumulatedDistanceMeters = 0.0,
        emptySearchDistanceMeters = 0.0,
        unpaidPickupDistanceMeters = 0.0,
        passengerTripDistanceMeters = 0.0,
        unobservedGapCount = 0,
        speedKmh = null,
        lastFixEpochMillis = null,
        rejectedFixCount = 0,
        updatedAtEpochMillis = nowEpochMillis,
        shiftBudget = DrivingShiftBudget(),
        zoneCellId = null,
        zoneEnteredAtEpochMillis = null,
    )
}

enum class LocationFixDisposition {
    ACCEPTED_FIRST_FIX,
    ACCEPTED_AFTER_GAP,
    ACCEPTED_WITH_DISTANCE,
    ACCEPTED_WITHOUT_DISTANCE,
    REJECTED_INVALID,
    REJECTED_INACCURATE,
    REJECTED_NON_MONOTONIC,
    REJECTED_IMPLAUSIBLE_JUMP
}

data class LocationFixResult(
    val disposition: LocationFixDisposition,
    val snapshot: DrivingTelemetrySnapshot
)

/**
 * Filters poor GPS fixes and accumulates distance without persisting coordinates.
 * A new accumulator starts with no previous point, so a service restart can lose
 * at most the unpersisted gap; it never fabricates distance across that gap.
 */
class LocationAccumulator(
    initialSnapshot: DrivingTelemetrySnapshot = DrivingTelemetrySnapshot(),
    private val minimumAccuracyMeters: Double = 35.0,
    private val minimumMovementMeters: Double = 8.0,
    private val maximumPlausibleSpeedMetersPerSecond: Double = 44.44,
    private val maximumFixGapMillis: Long = 60_000L,
    private val minimumZoneTransitionObservations: Int = 2,
    private val zoneCellIndexer: (Double, Double, Int) -> String? = H3ZoneCellAdapter::cellAddress
) {
    var snapshot: DrivingTelemetrySnapshot = initialSnapshot
        private set

    private var previousPoint: LocationPoint? = null
    private var distanceAnchorPoint: LocationPoint? = null
    private var pendingZoneCellId: String? = null
    private var pendingZoneObservations: Int = 0

    init {
        require(minimumAccuracyMeters.isFinite() && minimumAccuracyMeters > 0.0)
        require(minimumMovementMeters.isFinite() && minimumMovementMeters >= 0.0)
        require(maximumPlausibleSpeedMetersPerSecond.isFinite() && maximumPlausibleSpeedMetersPerSecond > 0.0)
        require(maximumFixGapMillis > 0L)
        require(minimumZoneTransitionObservations >= 2)
    }

    @Synchronized
    fun setPhase(
        phase: DrivingPhase,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): DrivingTelemetrySnapshot {
        require(nowEpochMillis >= 0L) { "Phase transition time cannot be negative" }
        if (
            phase == snapshot.phase &&
            (phase == DrivingPhase.UNKNOWN ||
                (snapshot.phaseStartedAtEpochMillis != null &&
                    snapshot.phaseStartGapCountAtStart == snapshot.unobservedGapCount))
        ) return snapshot
        val now = nowEpochMillis
        val enteredAt = when {
            phase != DrivingPhase.SEARCHING_EMPTY -> null
            snapshot.phase != DrivingPhase.SEARCHING_EMPTY ->
                snapshot.zoneCellId?.let { now }
            else -> snapshot.zoneEnteredAtEpochMillis
        }
        if (phase != snapshot.phase) {
            clearPendingZoneTransition()
            // Do not charge displacement spanning two explicitly different operating phases.
            distanceAnchorPoint = previousPoint
        }
        snapshot = snapshot.copy(
            phase = phase,
            phaseStartedAtEpochMillis = if (phase == DrivingPhase.UNKNOWN) null else now,
            phaseStartGapCountAtStart = if (phase == DrivingPhase.UNKNOWN) null else snapshot.unobservedGapCount,
            zoneEnteredAtEpochMillis = enteredAt,
            updatedAtEpochMillis = now
        )
        return snapshot
    }

    /**
     * Starts a fresh billable observation window when GPS tracking begins or resumes.
     * Time before this call is not inferred as tracked activity.
     */
    @Synchronized
    fun rebaselineCurrentPhase(nowEpochMillis: Long = System.currentTimeMillis()): DrivingTelemetrySnapshot {
        require(nowEpochMillis >= 0L) { "Phase baseline time cannot be negative" }
        if (snapshot.phase == DrivingPhase.UNKNOWN) return snapshot
        snapshot = snapshot.copy(
            phaseStartedAtEpochMillis = nowEpochMillis,
            phaseStartGapCountAtStart = snapshot.unobservedGapCount,
            updatedAtEpochMillis = nowEpochMillis,
        )
        return snapshot
    }

    @Synchronized
    fun setZoneResolution(resolution: Int): DrivingTelemetrySnapshot {
        require(resolution in H3ZoneCellAdapter.MIN_RESOLUTION..H3ZoneCellAdapter.MAX_RESOLUTION) {
            "H3 resolution must be 7, 8, or 9"
        }
        if (snapshot.zoneResolution == resolution) return snapshot
        val now = System.currentTimeMillis()
        clearPendingZoneTransition()
        val point = previousPoint
        val cell = point?.let {
            zoneCellIndexer(it.latitude, it.longitude, resolution)
        }
        val changed = cell != snapshot.zoneCellId
        val enteredAt = if (snapshot.phase == DrivingPhase.SEARCHING_EMPTY && cell != null) {
            if (changed) now else snapshot.zoneEnteredAtEpochMillis ?: now
        } else null
        snapshot = snapshot.copy(
            zoneCellId = cell,
            zoneResolution = resolution,
            zoneEnteredAtEpochMillis = enteredAt,
            updatedAtEpochMillis = now
        )
        return snapshot
    }

    @Synchronized
    fun setShiftBudget(budget: DrivingShiftBudget): DrivingTelemetrySnapshot {
        require(budget.isValid()) { "Shift budget contains invalid values" }
        snapshot = snapshot.copy(
            shiftBudget = budget,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        return snapshot
    }

    @Synchronized
    fun accept(point: LocationPoint): LocationFixResult {
        if (!point.latitude.isFinite() || point.latitude !in -90.0..90.0 ||
            !point.longitude.isFinite() || point.longitude !in -180.0..180.0 ||
            !point.accuracyMeters.isFinite() || point.accuracyMeters <= 0.0 ||
            point.timestampEpochMillis <= 0L ||
            point.speedMetersPerSecond?.let { !it.isFinite() || it < 0.0 || it > 70.0 } == true
        ) return reject(LocationFixDisposition.REJECTED_INVALID)

        if (point.accuracyMeters > minimumAccuracyMeters) {
            return reject(LocationFixDisposition.REJECTED_INACCURATE)
        }

        val previous = previousPoint
        if (previous == null) {
            previousPoint = point
            distanceAnchorPoint = point
            val restartedAfterPersistedFix = snapshot.lastFixEpochMillis != null
            val zone = resolveZoneCell(point)
            snapshot = snapshot.copy(
                speedKmh = point.speedMetersPerSecond?.times(3.6)?.takeIf { it.isFinite() && it in 0.0..250.0 },
                lastFixEpochMillis = point.timestampEpochMillis,
                zoneCellId = zone.first,
                zoneEnteredAtEpochMillis = zone.second,
                unobservedGapCount = if (restartedAfterPersistedFix) incrementGapCount(snapshot.unobservedGapCount) else snapshot.unobservedGapCount,
                shiftBudget = if (restartedAfterPersistedFix) snapshot.shiftBudget.copy(gpsGapDistanceCorrectionKm = null) else snapshot.shiftBudget,
                updatedAtEpochMillis = maxOf(snapshot.updatedAtEpochMillis, point.timestampEpochMillis)
            )
            return LocationFixResult(
                if (restartedAfterPersistedFix) LocationFixDisposition.ACCEPTED_AFTER_GAP
                else LocationFixDisposition.ACCEPTED_FIRST_FIX,
                snapshot
            )
        }

        val elapsedMillis = point.timestampEpochMillis - previous.timestampEpochMillis
        if (elapsedMillis <= 0L) return reject(LocationFixDisposition.REJECTED_NON_MONOTONIC)

        // A long sampling gap cannot be represented by a straight-line chord: the
        // vehicle may have stopped, turned, or taken a different road in between.
        // Re-anchor without adding distance, then resume normal accumulation.
        if (elapsedMillis > maximumFixGapMillis) {
            previousPoint = point
            distanceAnchorPoint = point
            // A long gap breaks location continuity; a pre-gap candidate cannot
            // count as one of the consecutive observations for an H3 transition.
            clearPendingZoneTransition()
            val zone = resolveZoneCell(point)
            snapshot = snapshot.copy(
                speedKmh = point.speedMetersPerSecond
                    ?.times(3.6)
                    ?.takeIf { it.isFinite() && it in 0.0..250.0 },
                lastFixEpochMillis = point.timestampEpochMillis,
                zoneCellId = zone.first,
                zoneEnteredAtEpochMillis = zone.second,
                unobservedGapCount = incrementGapCount(snapshot.unobservedGapCount),
                shiftBudget = snapshot.shiftBudget.copy(gpsGapDistanceCorrectionKm = null),
                updatedAtEpochMillis = maxOf(snapshot.updatedAtEpochMillis, point.timestampEpochMillis)
            )
            return LocationFixResult(LocationFixDisposition.ACCEPTED_AFTER_GAP, snapshot)
        }

        val stepDistance = haversineMeters(previous.latitude, previous.longitude, point.latitude, point.longitude)
        val elapsedSeconds = elapsedMillis / 1_000.0
        val uncertaintyAllowance = maxOf(50.0, (previous.accuracyMeters + point.accuracyMeters) * 2.0)
        val maximumStepDistance = maximumPlausibleSpeedMetersPerSecond * elapsedSeconds + uncertaintyAllowance
        if (!stepDistance.isFinite() || stepDistance > maximumStepDistance) {
            return reject(LocationFixDisposition.REJECTED_IMPLAUSIBLE_JUMP)
        }

        // Compare against the last distance anchor, not the immediately previous fix.
        // This retains slow crawl distance across multiple sub-threshold GPS updates.
        previousPoint = point
        val anchor = distanceAnchorPoint ?: point
        val distanceFromAnchor = haversineMeters(
            anchor.latitude, anchor.longitude, point.latitude, point.longitude
        )
        val shouldAddDistance = distanceFromAnchor >= minimumMovementMeters
        if (shouldAddDistance) distanceAnchorPoint = point
        val acceptedSpeed = point.speedMetersPerSecond
            ?.times(3.6)
            ?.takeIf { it.isFinite() && it in 0.0..250.0 }
            ?: (stepDistance / elapsedSeconds * 3.6).takeIf { it.isFinite() && it in 0.0..250.0 }

        val zone = resolveZoneCell(point)
        val countedDistance = if (shouldAddDistance) distanceFromAnchor else 0.0
        snapshot = snapshot.copy(
            accumulatedDistanceMeters = snapshot.accumulatedDistanceMeters + countedDistance,
            emptySearchDistanceMeters = snapshot.emptySearchDistanceMeters +
                if (snapshot.phase == DrivingPhase.SEARCHING_EMPTY) countedDistance else 0.0,
            unpaidPickupDistanceMeters = snapshot.unpaidPickupDistanceMeters +
                if (snapshot.phase == DrivingPhase.APPROACHING_PICKUP_UNPAID) countedDistance else 0.0,
            passengerTripDistanceMeters = snapshot.passengerTripDistanceMeters +
                if (snapshot.phase == DrivingPhase.PASSENGER_ONBOARD) countedDistance else 0.0,
            speedKmh = acceptedSpeed,
            lastFixEpochMillis = point.timestampEpochMillis,
            zoneCellId = zone.first,
            zoneEnteredAtEpochMillis = zone.second,
            updatedAtEpochMillis = maxOf(snapshot.updatedAtEpochMillis, point.timestampEpochMillis)
        )
        return LocationFixResult(
            if (shouldAddDistance) LocationFixDisposition.ACCEPTED_WITH_DISTANCE
            else LocationFixDisposition.ACCEPTED_WITHOUT_DISTANCE,
            snapshot
        )
    }

    /**
     * A boundary crossing is committed only after consecutive accepted fixes agree.
     * This prevents a single noisy GPS sample from resetting the driver's zone dwell.
     * The first known cell is accepted immediately because there is no prior boundary
     * to validate against.
     */
    private fun resolveZoneCell(point: LocationPoint): Pair<String?, Long?> {
        val observedCell = runCatching {
            zoneCellIndexer(point.latitude, point.longitude, snapshot.zoneResolution)
        }.getOrNull() ?: return snapshot.zoneCellId to snapshot.zoneEnteredAtEpochMillis

        val currentCell = snapshot.zoneCellId
        if (currentCell == null) {
            clearPendingZoneTransition()
            return observedCell to if (snapshot.phase == DrivingPhase.SEARCHING_EMPTY) {
                point.timestampEpochMillis
            } else null
        }

        if (observedCell == currentCell) {
            clearPendingZoneTransition()
            val enteredAt = if (snapshot.phase == DrivingPhase.SEARCHING_EMPTY) {
                snapshot.zoneEnteredAtEpochMillis ?: point.timestampEpochMillis
            } else null
            return currentCell to enteredAt
        }

        if (pendingZoneCellId == observedCell) {
            if (pendingZoneObservations < Int.MAX_VALUE) pendingZoneObservations += 1
        } else {
            pendingZoneCellId = observedCell
            pendingZoneObservations = 1
        }

        if (pendingZoneObservations < minimumZoneTransitionObservations) {
            return currentCell to snapshot.zoneEnteredAtEpochMillis
        }

        clearPendingZoneTransition()
        return observedCell to if (snapshot.phase == DrivingPhase.SEARCHING_EMPTY) {
            point.timestampEpochMillis
        } else null
    }

    private fun clearPendingZoneTransition() {
        pendingZoneCellId = null
        pendingZoneObservations = 0
    }

    private fun incrementGapCount(current: Int): Int =
        if (current < Int.MAX_VALUE) current + 1 else Int.MAX_VALUE

    private fun reject(disposition: LocationFixDisposition): LocationFixResult {
        snapshot = snapshot.copy(
            rejectedFixCount = if (snapshot.rejectedFixCount < Int.MAX_VALUE) snapshot.rejectedFixCount + 1 else Int.MAX_VALUE,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        return LocationFixResult(disposition, snapshot)
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusMeters = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = kotlin.math.sin(dLat / 2.0) * kotlin.math.sin(dLat / 2.0) +
            kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
            kotlin.math.sin(dLon / 2.0) * kotlin.math.sin(dLon / 2.0)
        return earthRadiusMeters * 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1.0 - a))
    }
}

data class LiveShiftDecisionInputs(
    val targetNetEgp: Double,
    val actualNetEgp: Double,
    val remainingMinutes: Double,
    val remainingKilometers: Double,
    val vehicleCosts: InMotionVehicleCosts?,
    val currentZone: InMotionZoneEstimate? = null,
    val alternativeZone: InMotionZoneEstimate? = null,
    val alternativeTravelKm: Double? = null,
    val alternativeTravelMinutes: Double? = null,
    val pickupRemainingKm: Double? = null,
    val pickupRemainingMinutes: Double? = null
)

/** Adapter from measured telemetry and explicitly entered shift state into the existing deterministic engine. */
class LiveDrivingDecisionAdapter(
    private val engine: InMotionDecisionEngine = InMotionDecisionEngine()
) {
    fun evaluate(
        telemetry: DrivingTelemetrySnapshot,
        inputs: LiveShiftDecisionInputs,
        nowEpochMillis: Long
    ): InMotionDecision {
        val phase = when (telemetry.phase) {
            DrivingPhase.UNKNOWN -> InMotionPhase.UNKNOWN
            DrivingPhase.SEARCHING_EMPTY -> InMotionPhase.SEARCHING_EMPTY
            DrivingPhase.APPROACHING_PICKUP_UNPAID -> InMotionPhase.APPROACHING_PICKUP_UNPAID
            DrivingPhase.PASSENGER_ONBOARD -> InMotionPhase.PASSENGER_ONBOARD
            DrivingPhase.EMPTY_RETURNING, DrivingPhase.REPOSITIONING -> InMotionPhase.SEARCHING_EMPTY
        }
        val lastFix = telemetry.lastFixEpochMillis
        val ageSeconds = if (lastFix == null || lastFix <= 0L || nowEpochMillis < lastFix || nowEpochMillis <= 0L) {
            Long.MAX_VALUE / 1_000L
        } else {
            // Round upward so 30.001 seconds is 31, not 30. This keeps the
            // engine's 30-second gate aligned with millisecond freshness policy.
            val ageMillis = nowEpochMillis - lastFix
            ageMillis / 1_000L + if (ageMillis % 1_000L == 0L) 0L else 1L
        }
        return engine.evaluate(
            InMotionContext(
                phase = phase,
                speedKmh = telemetry.speedKmh,
                telemetryAgeSeconds = ageSeconds,
                nowEpochMillis = nowEpochMillis,
                shift = InMotionShiftBudget(
                    inputs.targetNetEgp,
                    inputs.actualNetEgp,
                    inputs.remainingMinutes,
                    inputs.remainingKilometers
                ),
                vehicleCosts = inputs.vehicleCosts,
                currentZone = inputs.currentZone,
                alternativeZone = inputs.alternativeZone,
                alternativeTravelKm = inputs.alternativeTravelKm,
                alternativeTravelMinutes = inputs.alternativeTravelMinutes,
                pickupRemainingKm = inputs.pickupRemainingKm,
                pickupRemainingMinutes = inputs.pickupRemainingMinutes
            )
        )
    }
}
