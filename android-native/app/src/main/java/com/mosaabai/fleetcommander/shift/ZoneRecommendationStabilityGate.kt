package com.mosaabai.fleetcommander.shift

enum class ZoneRecommendationStabilityStatus {
    NONE,
    PENDING,
    CONFIRMED,
}

data class ZoneRecommendationStabilityState(
    val status: ZoneRecommendationStabilityStatus,
    val candidateZoneId: String?,
    val confirmedZoneId: String?,
    val observationCount: Int,
) {
    companion object {
        val EMPTY = ZoneRecommendationStabilityState(
            status = ZoneRecommendationStabilityStatus.NONE,
            candidateZoneId = null,
            confirmedZoneId = null,
            observationCount = 0,
        )
    }
}

/**
 * Hysteresis for a changing best-zone recommendation.
 *
 * A destination must be observed in at least two separated evaluations spanning
 * the stability window. A changed/missing candidate immediately withdraws the
 * previous recommendation; the gate never initiates movement.
 */
class ZoneRecommendationStabilityGate(
    private val minimumObservations: Int = 2,
    private val minimumObservationSpacingMillis: Long = 4_000L,
    private val minimumStableDurationMillis: Long = 5_000L,
    private val maximumObservationGapMillis: Long = 20_000L,
) {
    private var pendingZoneId: String? = null
    private var pendingSinceEpochMillis: Long = 0L
    private var lastObservedAtEpochMillis: Long = 0L
    private var observations: Int = 0
    private var confirmedZoneId: String? = null

    init {
        require(minimumObservations >= 2)
        require(minimumObservationSpacingMillis > 0L)
        require(minimumStableDurationMillis >= minimumObservationSpacingMillis)
        require(maximumObservationGapMillis >= minimumStableDurationMillis)
    }

    @Synchronized
    fun observe(candidateZoneId: String?, nowEpochMillis: Long): ZoneRecommendationStabilityState {
        if (nowEpochMillis <= 0L || candidateZoneId.isNullOrBlank()) return reset()
        val candidate = candidateZoneId.trim()

        if (pendingZoneId != null &&
            (nowEpochMillis < pendingSinceEpochMillis || nowEpochMillis < lastObservedAtEpochMillis)
        ) return reset()

        if (candidate == confirmedZoneId) {
            clearPending()
            return state(ZoneRecommendationStabilityStatus.CONFIRMED, confirmedZoneId)
        }

        if (candidate != pendingZoneId) {
            confirmedZoneId = null
            pendingZoneId = candidate
            pendingSinceEpochMillis = nowEpochMillis
            lastObservedAtEpochMillis = nowEpochMillis
            observations = 1
            return state(ZoneRecommendationStabilityStatus.PENDING, null)
        }

        val gap = nowEpochMillis - lastObservedAtEpochMillis
        if (gap < minimumObservationSpacingMillis) {
            return state(ZoneRecommendationStabilityStatus.PENDING, null)
        }
        if (gap > maximumObservationGapMillis) {
            pendingSinceEpochMillis = nowEpochMillis
            lastObservedAtEpochMillis = nowEpochMillis
            observations = 1
            return state(ZoneRecommendationStabilityStatus.PENDING, null)
        }

        lastObservedAtEpochMillis = nowEpochMillis
        if (observations < Int.MAX_VALUE) observations += 1

        val stableDuration = nowEpochMillis - pendingSinceEpochMillis
        if (observations >= minimumObservations && stableDuration >= minimumStableDurationMillis) {
            confirmedZoneId = candidate
            clearPending()
            return state(ZoneRecommendationStabilityStatus.CONFIRMED, confirmedZoneId)
        }
        return state(ZoneRecommendationStabilityStatus.PENDING, null)
    }

    @Synchronized
    fun reset(): ZoneRecommendationStabilityState {
        confirmedZoneId = null
        clearPending()
        return ZoneRecommendationStabilityState.EMPTY
    }

    private fun clearPending() {
        pendingZoneId = null
        pendingSinceEpochMillis = 0L
        lastObservedAtEpochMillis = 0L
        observations = 0
    }

    private fun state(
        status: ZoneRecommendationStabilityStatus,
        confirmed: String?,
    ) = ZoneRecommendationStabilityState(
        status = status,
        candidateZoneId = pendingZoneId ?: confirmed,
        confirmedZoneId = confirmed,
        observationCount = observations,
    )
}
