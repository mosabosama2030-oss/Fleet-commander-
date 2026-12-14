package com.mosaabai.fleetcommander.operations

import java.util.Locale
import java.util.UUID

/**
 * Driver-confirmed operating window in one named zone.
 *
 * The window totals must include waiting, empty circulation, unpaid pickup approach,
 * passenger driving and all costs for that same window. This is a manual evidence
 * record; it is not inferred from GPS or from a ride's destination.
 */
data class ZoneOperatingSample(
    val id: String,
    val zoneId: String,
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

    fun validate(sample: ZoneOperatingSample) {
        val parsedId = try {
            UUID.fromString(sample.id)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Zone sample ID must be a canonical UUID")
        }
        require(parsedId.toString() == sample.id) { "Zone sample ID must be a canonical UUID" }
        require(sample.zoneId == sample.zoneId.trim() &&
            sample.zoneId.isNotBlank() &&
            sample.zoneId.length <= MAX_ZONE_ID_LENGTH
        ) { "Zone ID must be a non-blank trimmed label of at most $MAX_ZONE_ID_LENGTH characters" }
        require(sample.recordedAtEpochMillis > 0L) { "Zone sample timestamp must be positive" }
        require(sample.actualNetEgp.isFinite() &&
            kotlin.math.abs(sample.actualNetEgp) <= MAX_ABSOLUTE_NET_EGP
        ) { "Zone sample net must be finite and within the supported range" }
        require(sample.operatingMinutes.isFinite() &&
            sample.operatingMinutes in 1.0..MAX_OPERATING_MINUTES
        ) { "Zone operating time must be between 1 minute and 24 hours" }
        require(sample.operatingKilometers.isFinite() &&
            sample.operatingKilometers > 0.0 &&
            sample.operatingKilometers <= MAX_OPERATING_KILOMETERS
        ) { "Zone operating distance must be greater than zero and within the supported range" }
    }

    fun key(zoneId: String): String = zoneId.trim().lowercase(Locale.ROOT)
}
