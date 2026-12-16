package com.mosaabai.fleetcommander.operations

import java.util.UUID

/**
 * Driver-confirmed completed operating window. observedAtEpochMillis is the real
 * end time of the measured window; recordedAtEpochMillis is when it was entered.
 * The two timestamps are deliberately distinct so delayed entry cannot refresh evidence.
 */
data class ZoneOperatingSample(
    val id: String,
    val zoneId: String,
    val observedAtEpochMillis: Long,
    val recordedAtEpochMillis: Long,
    val actualNetEgp: Double,
    val operatingMinutes: Double,
    val operatingKilometers: Double,
)

object ZoneOperatingSampleRules {
    const val MAX_ZONE_ID_LENGTH = 64
    private const val MAX_ABSOLUTE_NET_EGP = 1_000_000.0
    private const val MAX_OPERATING_MINUTES = 24.0 * 60.0
    private const val MAX_OPERATING_KILOMETERS = 10_000.0
    private const val MAX_FUTURE_SKEW_MILLIS = 60_000L

    fun validate(sample: ZoneOperatingSample, nowEpochMillis: Long = System.currentTimeMillis()) {
        val parsedId = try {
            UUID.fromString(sample.id)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Zone sample ID must be a canonical UUID")
        }
        require(parsedId.toString() == sample.id) { "Zone sample ID must be a canonical UUID" }
        require(sample.zoneId == sample.zoneId.trim() &&
            sample.zoneId.matches(Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}:_-]{0,63}"))
        ) { "Zone ID must be a stable coarse area key without spaces, addresses, or coordinates" }
        require(nowEpochMillis > 0L) { "Current timestamp must be positive" }
        require(sample.observedAtEpochMillis > 0L && sample.recordedAtEpochMillis > 0L) {
            "Zone sample timestamps must be positive"
        }
        require(sample.observedAtEpochMillis <= nowEpochMillis + MAX_FUTURE_SKEW_MILLIS) {
            "Zone sample observation cannot be in the future"
        }
        require(sample.recordedAtEpochMillis >= sample.observedAtEpochMillis) {
            "A zone sample cannot be recorded before its observation ended"
        }
        require(sample.recordedAtEpochMillis <= nowEpochMillis + MAX_FUTURE_SKEW_MILLIS) {
            "Zone sample recording timestamp cannot be in the future"
        }
        require(sample.actualNetEgp.isFinite() &&
            kotlin.math.abs(sample.actualNetEgp) <= MAX_ABSOLUTE_NET_EGP
        ) { "Zone sample net must be finite and within the supported range" }
        require(sample.operatingMinutes.isFinite() &&
            sample.operatingMinutes in 1.0..MAX_OPERATING_MINUTES
        ) { "Zone operating time must be between 1 minute and 24 hours" }
        require(sample.operatingKilometers.isFinite() &&
            sample.operatingKilometers in 0.1..MAX_OPERATING_KILOMETERS
        ) { "Zone operating distance must be between 0.1 km and 10,000 km" }
    }

    /**
     * Detects intersecting measured time intervals. End time is observedAtEpochMillis;
     * start time is derived from the window's full operating duration. Adjacent windows
     * that meet at one endpoint are allowed.
     */
    fun overlaps(first: ZoneOperatingSample, second: ZoneOperatingSample): Boolean {
        validate(first, first.recordedAtEpochMillis)
        validate(second, second.recordedAtEpochMillis)
        val firstDuration = kotlin.math.ceil(first.operatingMinutes * 60_000.0).toLong()
        val secondDuration = kotlin.math.ceil(second.operatingMinutes * 60_000.0).toLong()
        val firstStart = first.observedAtEpochMillis - firstDuration
        val secondStart = second.observedAtEpochMillis - secondDuration
        return firstStart < second.observedAtEpochMillis &&
            secondStart < first.observedAtEpochMillis
    }

    fun key(zoneId: String): String = zoneId.trim().lowercase(java.util.Locale.ROOT)
}
