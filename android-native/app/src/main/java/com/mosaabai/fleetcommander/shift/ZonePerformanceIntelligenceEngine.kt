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
enum class ZonePerformanceEvidenceSource { COMPLETED_RIDE, OPERATING_WINDOW }

enum class ZoneEvidenceMaturity {
    EXPLORATORY,
    LIMITED,
    PROVISIONAL,
}

data class ZonePerformanceObservation(
    val netPerHourEgp: Double,
    val netPerKmEgp: Double,
    val waitBeforeRideMinutes: Double,
    val netPerRideEgp: Double,
    val observedAtEpochMillis: Long,
)

data class ZoneOperatingWindowObservation(
    val netPerHourEgp: Double,
    val netPerKmEgp: Double,
    val actualNetEgp: Double,
    val observedAtEpochMillis: Long,
    val recordedAtEpochMillis: Long,
)

data class ZonePerformanceMetrics(
    val zoneId: String,
    val completedSampleCount: Int,
    val medianNetPerHourEgp: Double,
    val medianNetPerKmEgp: Double,
    val medianWaitBeforeRideMinutes: Double?,
    val medianNetPerRideEgp: Double?,
    val mostRecentObservedAtEpochMillis: Long,
    val evidenceMaturity: ZoneEvidenceMaturity,
    /** Individual outcome evidence is retained so freshness is checked per sample. */
    val observations: List<ZonePerformanceObservation> = emptyList(),
    val operatingWindowSampleCount: Int = 0,
    val operatingWindowObservations: List<ZoneOperatingWindowObservation> = emptyList(),
)

data class ZonePerformanceReport(
    val completedRideCount: Int,
    val taggedCompletedRideCount: Int,
    val untaggedCompletedRideCount: Int,
    val zones: List<ZonePerformanceMetrics>,
    val operatingWindowSampleCount: Int = 0,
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
        operatingSamples: List<ZoneOperatingSample> = emptyList(),
    ): ZonePerformanceReport {
        records.forEach(DriverOperationsRules::validateRecord)
        decisionSnapshots.forEach(RideDecisionSnapshotRules::validate)
        val snapshotsByIdentity = decisionSnapshots.groupBy {
            RideDecisionSnapshotRules.identityKey(it)
        }.filterValues { it.size == 1 }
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
                ?.let { RideDecisionSnapshotRules.identityKey(record.provider.name, it) }
                ?.let(snapshotsByIdentity::get)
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

        val seenWindowIds = HashSet<String>(operatingSamples.size)
        val validOperatingSamples = operatingSamples.filter { sample ->
            val valid = runCatching { ZoneOperatingSampleRules.validate(sample) }.isSuccess
            valid && seenWindowIds.add(sample.id)
        }
        val windowsByZone = validOperatingSamples.groupBy { ZoneOperatingSampleRules.key(it.zoneId) }
        val ridesByZone = samples.groupBy { ZoneOperatingSampleRules.key(it.zoneId) }
        val zoneKeys = ridesByZone.keys + windowsByZone.keys
        val zones = zoneKeys.mapNotNull { key ->
            val rideValues = ridesByZone[key].orEmpty()
            val windowValues = windowsByZone[key].orEmpty()
            val latestRide = rideValues.maxOfOrNull { it.observedAtEpochMillis } ?: 0L
            val latestWindow = windowValues.maxOfOrNull { it.observedAtEpochMillis } ?: 0L
            val latest = maxOf(latestRide, latestWindow)
            val primaryCount = if (rideValues.isNotEmpty()) rideValues.size else windowValues.size
            val primaryHourly = if (rideValues.isNotEmpty()) rideValues.map { it.netPerHourEgp }
                else windowValues.mapNotNull { windowRatePerHour(it) }
            val primaryPerKm = if (rideValues.isNotEmpty()) rideValues.map { it.netPerKmEgp }
                else windowValues.mapNotNull { windowRatePerKm(it) }
            if (primaryHourly.isEmpty() || primaryPerKm.isEmpty()) return@mapNotNull null
            ZonePerformanceMetrics(
                zoneId = (rideValues.firstOrNull()?.zoneId ?: windowValues.first().zoneId).trim(),
                completedSampleCount = rideValues.size,
                medianNetPerHourEgp = median(primaryHourly),
                medianNetPerKmEgp = median(primaryPerKm),
                medianWaitBeforeRideMinutes = rideValues.takeIf { it.isNotEmpty() }?.let { median(it.map { row -> row.waitMinutes }) },
                medianNetPerRideEgp = rideValues.takeIf { it.isNotEmpty() }?.let { median(it.map { row -> row.netEgp }) },
                mostRecentObservedAtEpochMillis = latest,
                evidenceMaturity = maturity(primaryCount),
                observations = rideValues.map {
                    ZonePerformanceObservation(
                        netPerHourEgp = it.netPerHourEgp,
                        netPerKmEgp = it.netPerKmEgp,
                        waitBeforeRideMinutes = it.waitMinutes,
                        netPerRideEgp = it.netEgp,
                        observedAtEpochMillis = it.observedAtEpochMillis,
                    )
                },
                operatingWindowSampleCount = windowValues.size,
                operatingWindowObservations = windowValues.mapNotNull { sample ->
                    val perHour = windowRatePerHour(sample) ?: return@mapNotNull null
                    val perKm = windowRatePerKm(sample) ?: return@mapNotNull null
                    ZoneOperatingWindowObservation(
                        netPerHourEgp = perHour,
                        netPerKmEgp = perKm,
                        actualNetEgp = sample.actualNetEgp,
                        observedAtEpochMillis = sample.observedAtEpochMillis,
                        recordedAtEpochMillis = sample.recordedAtEpochMillis,
                    )
                },
            )
        }.sortedWith(
            compareByDescending<ZonePerformanceMetrics> { it.medianNetPerHourEgp }
                .thenByDescending { it.medianNetPerKmEgp }
                .thenByDescending { it.completedSampleCount + it.operatingWindowSampleCount }
                .thenBy { it.zoneId },
        )

        return ZonePerformanceReport(
            completedRideCount = completed.size,
            taggedCompletedRideCount = samples.size,
            untaggedCompletedRideCount = completed.size - samples.size,
            zones = zones,
            operatingWindowSampleCount = validOperatingSamples.size,
        )
    }

    /**
     * Converts a historical aggregate into the live engine's contract only when it has
     * enough observations and is recent. Negative realized yields are valid evidence.
     */
    fun toLiveEstimate(
        metrics: ZonePerformanceMetrics?,
        nowEpochMillis: Long,
        minimumSamples: Int = MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE,
        maximumAgeMillis: Long = DEFAULT_MAX_EVIDENCE_AGE_MILLIS,
        evidenceSource: ZonePerformanceEvidenceSource = ZonePerformanceEvidenceSource.COMPLETED_RIDE,
    ): InMotionZoneEstimate? {
        require(nowEpochMillis >= 0L) { "nowEpochMillis cannot be negative" }
        require(minimumSamples > 0) { "minimumSamples must be positive" }
        require(maximumAgeMillis > 0L) { "maximumAgeMillis must be positive" }
        metrics ?: return null

        val freshRideObservations: List<ZonePerformanceObservation> =
            metrics.observations.filter { sample ->
                val oldestUsableAt = (nowEpochMillis - maximumAgeMillis).coerceAtLeast(0L)
                sample.observedAtEpochMillis in oldestUsableAt..nowEpochMillis &&
                    sample.netPerHourEgp.isFinite() &&
                    sample.netPerKmEgp.isFinite() &&
                    sample.waitBeforeRideMinutes.isFinite() && sample.waitBeforeRideMinutes >= 0.0 &&
                    sample.netPerRideEgp.isFinite()
            }
        val freshWindowObservations: List<ZoneOperatingWindowObservation> = run {
            val lookbackStart = (nowEpochMillis - ZoneOperatingSampleRules.MAX_LOOKBACK_MILLIS).coerceAtLeast(0L)
            val eligible = metrics.operatingWindowObservations.filter { sample ->
                sample.observedAtEpochMillis in lookbackStart..nowEpochMillis &&
                    sample.recordedAtEpochMillis in 1L..nowEpochMillis &&
                    sample.netPerHourEgp.isFinite() && sample.netPerKmEgp.isFinite()
            }
            val latest = eligible.maxOfOrNull { it.observedAtEpochMillis }
            if (latest == null || nowEpochMillis - latest > maximumAgeMillis) emptyList() else eligible
        }

        return when (evidenceSource) {
            ZonePerformanceEvidenceSource.COMPLETED_RIDE -> {
                if (freshRideObservations.size < minimumSamples) return null
                InMotionZoneEstimate(
                    zoneId = metrics.zoneId,
                    realizedNetPerHourEgp = median(freshRideObservations.map { it.netPerHourEgp }),
                    realizedNetPerKmEgp = median(freshRideObservations.map { it.netPerKmEgp }),
                    sampleCount = freshRideObservations.size,
                    observedAtEpochMillis = freshRideObservations.maxOf { it.observedAtEpochMillis },
                )
            }
            ZonePerformanceEvidenceSource.OPERATING_WINDOW -> {
                if (freshWindowObservations.size < minimumSamples) return null
                InMotionZoneEstimate(
                    zoneId = metrics.zoneId,
                    realizedNetPerHourEgp = median(freshWindowObservations.map { it.netPerHourEgp }),
                    realizedNetPerKmEgp = median(freshWindowObservations.map { it.netPerKmEgp }),
                    sampleCount = freshWindowObservations.size,
                    observedAtEpochMillis = freshWindowObservations.maxOf { it.observedAtEpochMillis },
                )
            }
        }
    }

    /** Best evidence-backed alternative; the caller must still supply route cost and time. */
    fun bestAlternative(
        report: ZonePerformanceReport,
        currentZoneId: String?,
        nowEpochMillis: Long,
        minimumSamples: Int = MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE,
        maximumAgeMillis: Long = DEFAULT_MAX_EVIDENCE_AGE_MILLIS,
        evidenceSource: ZonePerformanceEvidenceSource = ZonePerformanceEvidenceSource.COMPLETED_RIDE,
    ): InMotionZoneEstimate? = report.zones.asSequence()
        .filter { it.zoneId != currentZoneId }
        .mapNotNull { toLiveEstimate(it, nowEpochMillis, minimumSamples, maximumAgeMillis, evidenceSource) }
        .sortedWith(
            compareByDescending<InMotionZoneEstimate> { it.realizedNetPerHourEgp }
                .thenByDescending { it.realizedNetPerKmEgp }
                .thenByDescending { it.sampleCount }
                .thenBy { it.zoneId },
        )
        .firstOrNull()

    /**
     * Select one evidence source for the whole reposition comparison. This avoids mixing
     * a whole operating window in one zone with a single completed ride in another.
     */
    fun preferredLiveEvidenceSource(
        metrics: ZonePerformanceMetrics?,
        nowEpochMillis: Long,
        minimumSamples: Int = MINIMUM_SAMPLES_FOR_LIVE_GUIDANCE,
        maximumAgeMillis: Long = DEFAULT_MAX_EVIDENCE_AGE_MILLIS,
    ): ZonePerformanceEvidenceSource {
        if (toLiveEstimate(metrics, nowEpochMillis, minimumSamples, maximumAgeMillis,
                ZonePerformanceEvidenceSource.OPERATING_WINDOW) != null
        ) return ZonePerformanceEvidenceSource.OPERATING_WINDOW
        return ZonePerformanceEvidenceSource.COMPLETED_RIDE
    }

    private fun windowRatePerHour(sample: ZoneOperatingSample): Double? =
        (sample.actualNetEgp / (sample.operatingMinutes / 60.0)).takeIf { it.isFinite() }

    private fun windowRatePerKm(sample: ZoneOperatingSample): Double? =
        (sample.actualNetEgp / sample.operatingKilometers).takeIf { it.isFinite() }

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
