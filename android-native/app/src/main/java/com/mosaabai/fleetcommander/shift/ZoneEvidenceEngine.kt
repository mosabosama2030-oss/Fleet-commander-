package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import com.mosaabai.fleetcommander.operations.ZoneOperatingSampleRules

/**
 * Converts driver-confirmed operating windows into comparable realized zone yields.
 *
 * A sample represents a complete zone operating window: waiting, empty circulation,
 * unpaid pickup, paid driving and the costs associated with the window. No GPS-derived
 * zone attribution is attempted. Only recent, valid, independently recorded windows
 * are included.
 */
data class ZoneEvidenceAssessment(
    val currentZone: InMotionZoneEstimate?,
    val bestAlternativeZone: InMotionZoneEstimate?,
    val currentSampleCount: Int,
    val bestAlternativeSampleCount: Int,
    val eligibleZoneCount: Int,
    val excludedSampleCount: Int,
)

class ZoneEvidenceEngine(
    private val minimumSamplesPerZone: Int = 5,
    private val maximumEvidenceAgeMillis: Long = 15L * 60L * 1000L,
    private val lookbackMillis: Long = 6L * 60L * 60L * 1000L,
) {
    init {
        require(minimumSamplesPerZone >= 1)
        require(maximumEvidenceAgeMillis > 0L)
        require(lookbackMillis >= maximumEvidenceAgeMillis)
    }

    fun assess(
        samples: List<ZoneOperatingSample>,
        currentZoneId: String?,
        nowEpochMillis: Long,
        remainingMinutes: Double?,
        remainingKilometers: Double?,
    ): ZoneEvidenceAssessment {
        if (nowEpochMillis <= 0L) {
            return ZoneEvidenceAssessment(null, null, 0, 0, 0, samples.size)
        }

        var excluded = 0
        val seenSampleIds = HashSet<String>(samples.size)
        val usable = samples.filter { sample ->
            val valid = runCatching { ZoneOperatingSampleRules.validate(sample) }.isSuccess
            val unique = valid && seenSampleIds.add(sample.id)
            val recent = sample.recordedAtEpochMillis in
                (nowEpochMillis - lookbackMillis).coerceAtLeast(0L)..nowEpochMillis
            if (!valid || !unique || !recent) excluded++
            valid && unique && recent
        }

        val estimates = usable
            .groupBy { ZoneOperatingSampleRules.key(it.zoneId) }
            .mapNotNull { (_, group) -> estimate(group, nowEpochMillis) }
            .filter { it.sampleCount >= minimumSamplesPerZone }
            .filter { nowEpochMillis - it.observedAtEpochMillis <= maximumEvidenceAgeMillis }

        val currentKey = currentZoneId
            ?.takeIf { it.isNotBlank() }
            ?.let(ZoneOperatingSampleRules::key)
        val current = estimates.firstOrNull {
            ZoneOperatingSampleRules.key(it.zoneId) == currentKey
        }

        val hasBudget = remainingMinutes?.let { it.isFinite() && it > 0.0 } == true &&
            remainingKilometers?.let { it.isFinite() && it > 0.0 } == true
        val alternative = if (hasBudget && currentKey != null) {
            estimates.asSequence()
                .filter { ZoneOperatingSampleRules.key(it.zoneId) != currentKey }
                .maxWithOrNull(
                    compareBy<InMotionZoneEstimate> {
                        feasibleNet(it, remainingMinutes!!, remainingKilometers!!)
                    }.thenBy { it.realizedNetPerHourEgp }
                     .thenBy { it.zoneId.lowercase() }
                )
        } else null

        return ZoneEvidenceAssessment(
            currentZone = current,
            bestAlternativeZone = alternative,
            currentSampleCount = current?.sampleCount ?: countSamples(usable, currentKey),
            bestAlternativeSampleCount = alternative?.sampleCount ?: 0,
            eligibleZoneCount = estimates.size,
            excludedSampleCount = excluded,
        )
    }

    private fun estimate(
        group: List<ZoneOperatingSample>,
        nowEpochMillis: Long,
    ): InMotionZoneEstimate? {
        if (group.isEmpty()) return null
        val minutes = group.sumOf { it.operatingMinutes }
        val kilometers = group.sumOf { it.operatingKilometers }
        val net = group.sumOf { it.actualNetEgp }
        if (!minutes.isFinite() || minutes <= 0.0 ||
            !kilometers.isFinite() || kilometers <= 0.0 ||
            !net.isFinite()
        ) return null
        val perHour = net / (minutes / 60.0)
        val perKm = net / kilometers
        val observedAt = group.maxOf { it.recordedAtEpochMillis }
        if (!perHour.isFinite() || !perKm.isFinite() ||
            observedAt <= 0L || observedAt > nowEpochMillis
        ) return null
        return InMotionZoneEstimate(
            zoneId = group.first().zoneId.trim(),
            realizedNetPerHourEgp = perHour,
            realizedNetPerKmEgp = perKm,
            sampleCount = group.size,
            observedAtEpochMillis = observedAt,
        )
    }

    private fun feasibleNet(
        zone: InMotionZoneEstimate,
        remainingMinutes: Double,
        remainingKilometers: Double,
    ): Double = minOf(
        zone.realizedNetPerHourEgp * remainingMinutes / 60.0,
        zone.realizedNetPerKmEgp * remainingKilometers,
    )

    private fun countSamples(
        samples: List<ZoneOperatingSample>,
        key: String?,
    ): Int = if (key == null) 0 else samples.count {
        ZoneOperatingSampleRules.key(it.zoneId) == key
    }
}
