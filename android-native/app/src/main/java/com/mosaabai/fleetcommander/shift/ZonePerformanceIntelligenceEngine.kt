package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshotRules
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogStatus

/**
 * Sample maturity is a descriptive sample-size band, not a confidence interval.
 */
enum class ZoneEvidenceMaturity {
    EXPLORATORY,
    LIMITED,
    PROVISIONAL,
}

data class ZonePerformanceMetrics(
    val zoneId: String,
    val completedSampleCount: Int,
    val medianNetPerHourEgp: Double,
    val medianNetPerKmEgp: Double,
    val medianWaitBeforeRideMinutes: Double,
    val medianNetPerRideEgp: Double,
    val mostRecentObservedAtEpochMillis: Long,
    val evidenceMaturity: ZoneEvidenceMaturity,
)

data class ZonePerformanceReport(
    val completedRideCount: Int,
    val taggedCompletedRideCount: Int,
    val untaggedCompletedRideCount: Int,
    val zones: List<ZonePerformanceMetrics>,
)

/**
 * Retrospective, deterministic zone intelligence sourced from manually confirmed,
 * completed ride outcomes. A zone sample is usable only when the driver supplied both
 * a stable coarse area key and the wait spent searching there before accepting the ride.
 *
 * The hourly rate includes that recorded wait plus the ride's recorded duration.
 * It does not infer demand, traffic, or unobserved idle time, and it never mutates policy.
 */
object ZonePerformanceIntelligenceEngine {
    const val MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE = 5
    const val PROVISIONAL_SAMPLE_MINIMUM = 20
    const val DEFAULT_MAX_EVIDENCE_AGE_MILLIS = 15L * 60L * 1000L

    private data class Sample(
        val zoneId: String,
        val netEgp: Double,
        val netPerHourEgp: Double,
        val netPerKmEgp: Double,
        val waitMinutes: Double,
        val observedAtEpochMillis: Long,
    )

    fun analyze(
        records: List<RideHistoryRecord>,
        decisionSnapshots: List<RideDecisionSnapshot> = emptyList(),
    ): ZonePerformanceReport {
        records.forEach(DriverOperationsRules::validateRecord)
        decisionSnapshots.forEach(RideDecisionSnapshotRules::validate)
        val snapshotsByOfferId = decisionSnapshots.groupBy { it.offerId }
            .filterValues { it.size == 1 }
            .mapValues { it.value.single() }
        val completed = records.filter { it.status == RideLogStatus.COMPLETED }
        val tagged = completed.filter { it.zoneId != null && it.waitBeforeRideMinutes != null }
        val samples = tagged.mapNotNull { record ->
            val net = record.actualNetEgpOrNull() ?: return@mapNotNull null
            val distance = record.actualTotalDistanceKm ?: return@mapNotNull null
            val duration = record.actualDurationMinutes ?: return@mapNotNull null
            val wait = record.waitBeforeRideMinutes ?: return@mapNotNull null
            val totalMinutes = duration + wait
            if (!totalMinutes.isFinite() || totalMinutes <= 0.0 || distance <= 0.0) {
                return@mapNotNull null
            }
            val netPerHour = net / (totalMinutes / 60.0)
            val netPerKm = net / distance
            if (!netPerHour.isFinite() || !netPerKm.isFinite()) return@mapNotNull null
            val sourceSnapshot = record.sourceOfferId
                ?.let(snapshotsByOfferId::get)
                ?.takeIf { it.zoneId == record.zoneId }
            Sample(
                zoneId = requireNotNull(record.zoneId),
                netEgp = net,
                netPerHourEgp = netPerHour,
                netPerKmEgp = netPerKm,
                waitMinutes = wait,
                // The offer-time timestamp is the actual place observation; journal entry
                // may happen after the ride finishes or may be delayed by the driver.
                observedAtEpochMillis = sourceSnapshot?.capturedAtEpochMillis
                    ?: record.recordedAtEpochMillis,
            )
        }

        val zones = samples.groupBy { it.zoneId }.map { (zoneId, values) ->
            ZonePerformanceMetrics(
                zoneId = zoneId,
                completedSampleCount = values.size,
                medianNetPerHourEgp = median(values.map { it.netPerHourEgp }),
                medianNetPerKmEgp = median(values.map { it.netPerKmEgp }),
                medianWaitBeforeRideMinutes = median(values.map { it.waitMinutes }),
                medianNetPerRideEgp = median(values.map { it.netEgp }),
                mostRecentObservedAtEpochMillis = values.maxOf { it.observedAtEpochMillis },
                evidenceMaturity = maturity(values.size),
            )
        }.sortedWith(
            compareByDescending<ZonePerformanceMetrics> { it.medianNetPerHourEgp }
                .thenByDescending { it.medianNetPerKmEgp }
                .thenByDescending { it.completedSampleCount }
                .thenBy { it.zoneId },
        )

        return ZonePerformanceReport(
            completedRideCount = completed.size,
            taggedCompletedRideCount = samples.size,
            untaggedCompletedRideCount = completed.size - samples.size,
            zones = zones,
        )
    }

    /**
     * Converts a historical aggregate into the live engine's contract only when it has
     * enough observations, is recent, and both profitability rates are non-negative.
     */
    fun toLiveEstimate(
        metrics: ZonePerformanceMetrics?,
        nowEpochMillis: Long,
        minimumSamples: Int = MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE,
        maximumAgeMillis: Long = DEFAULT_MAX_EVIDENCE_AGE_MILLIS,
    ): InMotionZoneEstimate? {
        require(nowEpochMillis >= 0L) { "nowEpochMillis cannot be negative" }
        require(minimumSamples > 0) { "minimumSamples must be positive" }
        require(maximumAgeMillis > 0L) { "maximumAgeMillis must be positive" }
        metrics ?: return null

        val observedAt = metrics.mostRecentObservedAtEpochMillis
        if (metrics.completedSampleCount < minimumSamples ||
            observedAt < 0L ||
            observedAt > nowEpochMillis ||
            nowEpochMillis - observedAt > maximumAgeMillis ||
            !metrics.medianNetPerHourEgp.isFinite() ||
            metrics.medianNetPerHourEgp < 0.0 ||
            !metrics.medianNetPerKmEgp.isFinite() ||
            metrics.medianNetPerKmEgp < 0.0
        ) return null

        return InMotionZoneEstimate(
            zoneId = metrics.zoneId,
            realizedNetPerHourEgp = metrics.medianNetPerHourEgp,
            realizedNetPerKmEgp = metrics.medianNetPerKmEgp,
            sampleCount = metrics.completedSampleCount,
            observedAtEpochMillis = observedAt,
        )
    }

    /** Best evidence-backed alternative; the caller must still supply route cost and time. */
    fun bestAlternative(
        report: ZonePerformanceReport,
        currentZoneId: String?,
        nowEpochMillis: Long,
        minimumSamples: Int = MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE,
        maximumAgeMillis: Long = DEFAULT_MAX_EVIDENCE_AGE_MILLIS,
    ): InMotionZoneEstimate? = report.zones.asSequence()
        .filter { it.zoneId != currentZoneId }
        .mapNotNull { toLiveEstimate(it, nowEpochMillis, minimumSamples, maximumAgeMillis) }
        .sortedWith(
            compareByDescending<InMotionZoneEstimate> { it.realizedNetPerHourEgp }
                .thenByDescending { it.realizedNetPerKmEgp }
                .thenByDescending { it.sampleCount }
                .thenBy { it.zoneId },
        )
        .firstOrNull()

    private fun maturity(count: Int): ZoneEvidenceMaturity = when {
        count >= PROVISIONAL_SAMPLE_MINIMUM -> ZoneEvidenceMaturity.PROVISIONAL
        count >= MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE -> ZoneEvidenceMaturity.LIMITED
        else -> ZoneEvidenceMaturity.EXPLORATORY
    }

    private fun median(values: List<Double>): Double {
        require(values.isNotEmpty())
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            sorted[middle - 1] / 2.0 + sorted[middle] / 2.0
        }
    }
}
