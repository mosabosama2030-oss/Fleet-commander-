package com.mosaabai.fleetcommander.shift

enum class ZoneRouteFreshnessStatus {
    READY,
    MISSING,
    INVALID,
    FUTURE,
    STALE,
}

data class ZoneRouteFreshness(
    val status: ZoneRouteFreshnessStatus,
    val ageMillis: Long?,
) {
    val isUsable: Boolean
        get() = status == ZoneRouteFreshnessStatus.READY
}

/**
 * A driver-entered route is usable only after explicit confirmation and for
 * two minutes. Editing any route input must clear its confirmation timestamp.
 */
object ZoneRouteFreshnessPolicy {
    const val MAX_ROUTE_AGE_MILLIS = 2L * 60L * 1_000L

    fun evaluate(
        distanceKm: Double?,
        durationMinutes: Double?,
        confirmedAtEpochMillis: Long?,
        nowEpochMillis: Long,
        maximumAgeMillis: Long = MAX_ROUTE_AGE_MILLIS,
    ): ZoneRouteFreshness {
        if (distanceKm == null || durationMinutes == null || confirmedAtEpochMillis == null) {
            return ZoneRouteFreshness(ZoneRouteFreshnessStatus.MISSING, null)
        }
        if (nowEpochMillis <= 0L || confirmedAtEpochMillis <= 0L || maximumAgeMillis <= 0L ||
            !distanceKm.isFinite() || distanceKm <= 0.0 || distanceKm > 500.0 ||
            !durationMinutes.isFinite() || durationMinutes <= 0.0 || durationMinutes > 720.0
        ) return ZoneRouteFreshness(ZoneRouteFreshnessStatus.INVALID, null)

        if (confirmedAtEpochMillis > nowEpochMillis) {
            return ZoneRouteFreshness(ZoneRouteFreshnessStatus.FUTURE, null)
        }
        val age = nowEpochMillis - confirmedAtEpochMillis
        return if (age <= maximumAgeMillis) {
            ZoneRouteFreshness(ZoneRouteFreshnessStatus.READY, age)
        } else {
            ZoneRouteFreshness(ZoneRouteFreshnessStatus.STALE, age)
        }
    }
}
