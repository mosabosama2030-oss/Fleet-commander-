package com.mosaabai.fleetcommander.driving

enum class GpsSignalFreshnessStatus {
    NO_FIX,
    INVALID_TIME,
    FRESH,
    AGING,
    STALE,
}

data class GpsSignalFreshness(
    val status: GpsSignalFreshnessStatus,
    val ageMillis: Long?,
) {
    /** Only fresh/aging fixes may authorize a live movement recommendation. */
    val canAuthorizeMovementRecommendation: Boolean
        get() = status == GpsSignalFreshnessStatus.FRESH ||
            status == GpsSignalFreshnessStatus.AGING
}

/**
 * Describes only timestamp freshness. It does not claim horizontal accuracy,
 * provider availability, or road-position precision.
 *
 * The stale boundary matches the in-motion decision engine's 30-second telemetry gate.
 */
object GpsSignalFreshnessPolicy {
    const val FRESH_MAX_AGE_MILLIS = 15_000L
    const val ACCEPTABLE_MAX_AGE_MILLIS = 30_000L

    fun evaluate(lastFixEpochMillis: Long?, nowEpochMillis: Long): GpsSignalFreshness {
        if (nowEpochMillis <= 0L || lastFixEpochMillis != null && lastFixEpochMillis <= 0L) {
            return GpsSignalFreshness(GpsSignalFreshnessStatus.INVALID_TIME, null)
        }
        if (lastFixEpochMillis == null) {
            return GpsSignalFreshness(GpsSignalFreshnessStatus.NO_FIX, null)
        }
        if (lastFixEpochMillis > nowEpochMillis) {
            return GpsSignalFreshness(GpsSignalFreshnessStatus.INVALID_TIME, null)
        }

        val ageMillis = nowEpochMillis - lastFixEpochMillis
        val status = when {
            ageMillis <= FRESH_MAX_AGE_MILLIS -> GpsSignalFreshnessStatus.FRESH
            ageMillis <= ACCEPTABLE_MAX_AGE_MILLIS -> GpsSignalFreshnessStatus.AGING
            else -> GpsSignalFreshnessStatus.STALE
        }
        return GpsSignalFreshness(status, ageMillis)
    }
}
