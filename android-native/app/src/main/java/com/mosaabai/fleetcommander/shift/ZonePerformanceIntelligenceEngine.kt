package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshotRules
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogStatus
import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import com.mosaabai.fleetcommander.operations.ZoneOperatingSampleRules

/**
 * Sample maturity is a descriptive sample-size band, not a confidence interval.
 */
enum class ZoneEvidenceMaturity {
    EXPLORATORY,
    LIMITED,
    PROVISIONAL,
}

data class ZonePerformanceObservation(
    val netPerHourEgp: Double,
    val netPerKmEgp: Double,
    val waitBeforeRideMinutes: Double?,
    val netPerRideEgp: Double?,
    val observedAtEpochMillis: Long,
    val evidenceSource: ZonePerformanceEvidenceSource = ZonePerformanceEvidenceSource.COMPLETED_RIDES,
)

data class ZonePerformanceMetrics(
    val zoneId: String,
    val completedSampleCount: Int,
    /** Rates from completed rides only; never blended with whole operating windows. */
    val medianNetPerHourEgp: Double?,
    val medianNetPerKmEgp: Double?,
    val medianWaitBeforeRideMinutes: Double?,
    val medianNetPerRideEgp: Double?,
    val mostRecentObservedAtEpochMillis: Long,
    val evidenceMaturity: ZoneEvidenceMaturity,
    /** Individual observations are retained so source selection and freshness are checked per sample. */
    val observations: List<ZonePerformanceObservation> = emptyList(),
    val operatingWindowSampleCount: Int = 0,
    /** Rates from complete operating windows only. */
    val medianOperatingWindowNetPerHourEgp: Double? = null,
    val medianOperatingWindowNetPerKmEgp: Double? = null,
)

data class ZonePerformanceReport(
    val completedRideCount: Int,
    val taggedCompletedRideCount: Int,
    val untaggedCompletedRideCount: Int,
    val zones: List<ZonePerformanceMetrics>,
    val acceptedOperatingWindowSampleCount: Int = 0,
    val excludedOperatingWindowSampleCount: Int = 0,
)

/**
 * One deterministic zone-evidence path for two non-interchangeable sources:
 * - completed rides, including only their recorded pre-ride search wait; and
 * - driver-confirmed complete operating windows, including waiting, empty circulation,
 *   unpaid pickup and passenger driving.
 *
 * The cohorts are never pooled. A whole window may already contain a ride present in
 * the journal; blending both can double count its minutes, kilometres and earnings.
 *
 * Live guidance prefers at least five operating windows in the preceding six hours,
 * provided the newest window ended no more than fifteen minutes ago. Otherwise it falls
 * back to at least five individually fresh completed rides. If neither cohort qualifies,
 * no zone estimate is returned.
 */
object ZonePerformanceIntelligenceEngine {
    const val MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE = 5
    const val PROVISIONAL_SAMPLE_MINIMUM = 20
    const val DEFAULT_MAX_EVIDENCE_AGE_MILLIS = 15L * 60L * 1000L
    const val OPERATING_WINDOW_LOOKBACK_MILLIS = 6L * 60L * 60L * 1000L

    private data class Sample(
        val zoneId: String,
        val netPerHourEgp: Double,
        val netPerKmEgp: Double,
        val waitBeforeRideMinutes: Double?,
        val netPerRideEgp: Double?,
        val observedAtEpochMillis: Long,
        val evidenceSource: ZonePerformanceEvidenceSource,
    )

    fun analyze(
        records: List<RideHistoryRecord>,
        decisionSnapshots: List<RideDecisionSnapshot> = emptyList(),
        operatingSamples: List<ZoneOperatingSample> = emptyList(),
    ): ZonePerformanceReport {
        records.forEach(DriverOperationsRules::validateRecord)
        decisionSnapshots.forEach(RideDecisionSnapshotRules::validate)
        require(operatingSamples.size <= 500) { "Too many zone operating samples" }

        val snapshotsByIdentity = decisionSnapshots.groupBy {
            RideDecisionSnapshotRules.identityKey(it)
        }.filterValues { it.size == 1 }
            .mapValues { it.value.single() }

        val completed = records.filter { it.status == RideLogStatus.COMPLETED }
        val rideSamples = completed.mapNotNull { record ->
            val net = record.actualNetEgpOrNull() ?: return@mapNotNull null
            val distance = record.actualTotalDistanceKm ?: return@mapNotNull null
            val duration = record.actualDurationMinutes ?: return@mapNotNull null
            val wait = record.waitBeforeRideMinutes ?: return@mapNotNull null
            val zoneId = record.zoneId ?: return@mapNotNull null
            val totalMinutes = duration + wait
            if (!totalMinutes.isFinite() || totalMinutes <= 0.0 || distance <= 0.0) {
                return@mapNotNull null
            }
            val netPerHour = net / (totalMinutes / 60.0)
            val netPerKm = net / distance
            if (!netPerHour.isFinite() || !netPerKm.isFinite()) return@mapNotNull null

            val sourceSnapshot = record.sourceOfferId
                ?.let { RideDecisionSnapshotRules.identityKey(record.provider.name, it) }
                ?.let(snapshotsByIdentity::get)
                ?.takeIf { it.zoneId == zoneId }
            Sample(
                zoneId = zoneId,
                netPerHourEgp = netPerHour,
                netPerKmEgp = netPerKm,
                waitBeforeRideMinutes = wait,
                netPerRideEgp = net,
                observedAtEpochMillis = sourceSnapshot?.capturedAtEpochMillis
                    ?: record.recordedAtEpochMillis,
                evidenceSource = ZonePerformanceEvidenceSource.COMPLETED_RIDES,
            )
        }

        val seenOperatingSampleIds = HashSet<String>()
        val acceptedOperatingWindows = mutableListOf<ZoneOperatingSample>()
        var excludedOperatingSamples = 0
        // Defensive import protection: when historical/externally-created rows overlap,
        // prefer the latest observation and exclude the older interval.
        operatingSamples.sortedByDescending { it.observedAtEpochMillis }.forEach { sample ->
            val structurallyValid = runCatching {
                ZoneOperatingSampleRules.validate(sample, sample.recordedAtEpochMillis)
            }.isSuccess
            val unique = structurallyValid && seenOperatingSampleIds.add(sample.id)
            val overlapsExisting = structurallyValid && acceptedOperatingWindows.any { accepted ->
                runCatching { ZoneOperatingSampleRules.overlaps(accepted, sample) }.getOrDefault(true)
            }
            if (!structurallyValid || !unique || overlapsExisting) {
                excludedOperatingSamples++
            } else {
                acceptedOperatingWindows += sample
            }
        }
        val windowSamples = acceptedOperatingWindows.mapNotNull { sample ->
            val netPerHour = sample.actualNetEgp / (sample.operatingMinutes / 60.0)
            val netPerKm = sample.actualNetEgp / sample.operatingKilometers
            if (!netPerHour.isFinite() || !netPerKm.isFinite()) {
                excludedOperatingSamples++
                return@mapNotNull null
            }
            Sample(
                zoneId = sample.zoneId,
                netPerHourEgp = netPerHour,
                netPerKmEgp = netPerKm,
                waitBeforeRideMinutes = null,
                netPerRideEgp = null,
                observedAtEpochMillis = sample.observedAtEpochMillis,
                evidenceSource = ZonePerformanceEvidenceSource.OPERATING_WINDOWS,
            )
        }

        val allSamples = rideSamples + windowSamples
        val zones = allSamples.groupBy { it.zoneId }.map { (zoneId, values) ->
            val rides = values.filter { it.evidenceSource == ZonePerformanceEvidenceSource.COMPLETED_RIDES }
            val windows = values.filter { it.evidenceSource == ZonePerformanceEvidenceSource.OPERATING_WINDOWS }
            ZonePerformanceMetrics(
                zoneId = zoneId,
                completedSampleCount = rides.size,
                medianNetPerHourEgp = rides.map { it.netPerHourEgp }.medianOrNull(),
                medianNetPerKmEgp = rides.map { it.netPerKmEgp }.medianOrNull(),
                medianWaitBeforeRideMinutes = rides.mapNotNull { it.waitBeforeRideMinutes }.medianOrNull(),
                medianNetPerRideEgp = rides.mapNotNull { it.netPerRideEgp }.medianOrNull(),
                mostRecentObservedAtEpochMillis = values.maxOf { it.observedAtEpochMillis },
                evidenceMaturity = maturity(maxOf(rides.size, windows.size)),
                observations = values.sortedBy { it.observedAtEpochMillis }.map {
                    ZonePerformanceObservation(
                        netPerHourEgp = it.netPerHourEgp,
                        netPerKmEgp = it.netPerKmEgp,
                        waitBeforeRideMinutes = it.waitBeforeRideMinutes,
                        netPerRideEgp = it.netPerRideEgp,
                        observedAtEpochMillis = it.observedAtEpochMillis,
                        evidenceSource = it.evidenceSource,
                    )
                },
                operatingWindowSampleCount = windows.size,
                medianOperatingWindowNetPerHourEgp = windows.map { it.netPerHourEgp }.medianOrNull(),
                medianOperatingWindowNetPerKmEgp = windows.map { it.netPerKmEgp }.medianOrNull(),
            )
        }.sortedWith(
            compareByDescending<ZonePerformanceMetrics> {
                maxOf(
                    it.medianOperatingWindowNetPerHourEgp ?: Double.NEGATIVE_INFINITY,
                    it.medianNetPerHourEgp ?: Double.NEGATIVE_INFINITY,
                )
            }.thenByDescending {
                maxOf(it.completedSampleCount, it.operatingWindowSampleCount)
            }.thenBy { it.zoneId },
        )

        return ZonePerformanceReport(
            completedRideCount = completed.size,
            taggedCompletedRideCount = rideSamples.size,
            untaggedCompletedRideCount = completed.size - rideSamples.size,
            zones = zones,
            acceptedOperatingWindowSampleCount = windowSamples.size,
            excludedOperatingWindowSampleCount = excludedOperatingSamples,
        )
    }

    /**
     * Selects exactly one cohort. Complete windows have precedence only when at least
     * five lie in the six-hour lookback and the newest is fresh (15 min). Otherwise the
     * engine falls back to five individually fresh completed rides. Counts are never added.
     */
    fun toLiveEstimate(
        metrics: ZonePerformanceMetrics?,
        nowEpochMillis: Long,
        minimumSamples: Int = MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE,
        maximumAgeMillis: Long = DEFAULT_MAX_EVIDENCE_AGE_MILLIS,
        operatingWindowLookbackMillis: Long = OPERATING_WINDOW_LOOKBACK_MILLIS,
    ): InMotionZoneEstimate? {
        require(nowEpochMillis >= 0L) { "nowEpochMillis cannot be negative" }
        require(minimumSamples > 0) { "minimumSamples must be positive" }
        require(maximumAgeMillis > 0L) { "maximumAgeMillis must be positive" }
        require(operatingWindowLookbackMillis >= maximumAgeMillis) {
            "operatingWindowLookbackMillis must be at least maximumAgeMillis"
        }
        metrics ?: return null

        fun hasFiniteRates(sample: ZonePerformanceObservation): Boolean =
            sample.netPerHourEgp.isFinite() && sample.netPerKmEgp.isFinite()

        val oldestWindow = (nowEpochMillis - operatingWindowLookbackMillis).coerceAtLeast(0L)
        val windowCohort = metrics.observations.filter { sample ->
            sample.evidenceSource == ZonePerformanceEvidenceSource.OPERATING_WINDOWS &&
                sample.observedAtEpochMillis in oldestWindow..nowEpochMillis &&
                hasFiniteRates(sample)
        }
        val latestWindow = windowCohort.maxOfOrNull { it.observedAtEpochMillis }
        val windowsReady = windowCohort.size >= minimumSamples &&
            latestWindow != null &&
            nowEpochMillis - latestWindow <= maximumAgeMillis

        val oldestRide = (nowEpochMillis - maximumAgeMillis).coerceAtLeast(0L)
        val rideCohort = metrics.observations.filter { sample ->
            sample.evidenceSource == ZonePerformanceEvidenceSource.COMPLETED_RIDES &&
                sample.observedAtEpochMillis in oldestRide..nowEpochMillis &&
                hasFiniteRates(sample) &&
                sample.waitBeforeRideMinutes?.let { it.isFinite() && it >= 0.0 } == true &&
                sample.netPerRideEgp?.isFinite() == true
        }

        val selected = when {
            windowsReady -> windowCohort
            rideCohort.size >= minimumSamples -> rideCohort
            else -> return null
        }
        return InMotionZoneEstimate(
            zoneId = metrics.zoneId,
            realizedNetPerHourEgp = median(selected.map { it.netPerHourEgp }),
            realizedNetPerKmEgp = median(selected.map { it.netPerKmEgp }),
            sampleCount = selected.size,
            observedAtEpochMillis = selected.maxOf { it.observedAtEpochMillis },
            evidenceSource = selected.first().evidenceSource,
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

    private fun List<Double>.medianOrNull(): Double? =
        if (isEmpty()) null else median(this)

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
