package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshotRules

/** Evidence quality for offers observed and fully evaluated by this driver's app. */
enum class OfferFlowEvidenceStatus {
    INSUFFICIENT,
    LOW_QUALITY,
    MIXED,
    PROMISING,
}

data class ZoneOfferFlowMetrics(
    val zoneId: String,
    val windowStartEpochMillis: Long,
    val windowEndEpochMillis: Long,
    val observedDecisionCount: Int,
    val acceptCount: Int,
    val waitCount: Int,
    val skipCount: Int,
    /** Share of logged, fully evaluated offers marked WAIT or SKIP by the driver's configured floors. */
    val belowConfiguredFloorsShare: Double,
    /** Rate of fully evaluated decision snapshots, not a claim about total market demand. */
    val observedDecisionRatePerHour: Double,
    val medianEstimatedNetEgp: Double?,
    val medianEstimatedNetPerHourEgp: Double?,
    val medianEstimatedNetPerKmEgp: Double?,
    val medianInterDecisionGapMinutes: Double?,
    val mostRecentObservedAtEpochMillis: Long,
    val evidenceStatus: OfferFlowEvidenceStatus,
)

/**
 * Short-window, driver-local analysis of complete offer decisions tagged with the current
 * coarse area. It measures only observations actually captured by Fleet Commander; it does
 * not infer unobserved offers, total platform demand, traffic, or a live market feed.
 */
object OfferFlowIntelligenceEngine {
    const val DEFAULT_WINDOW_MILLIS = 30L * 60L * 1000L
    const val MAXIMUM_WINDOW_MILLIS = 24L * 60L * 60L * 1000L
    const val MINIMUM_SAMPLES_FOR_QUALITY_SIGNAL = 3
    const val DEFAULT_LOW_QUALITY_SHARE = 0.70

    fun analyze(
        snapshots: List<RideDecisionSnapshot>,
        currentZoneId: String?,
        nowEpochMillis: Long,
        windowMillis: Long = DEFAULT_WINDOW_MILLIS,
        minimumSamples: Int = MINIMUM_SAMPLES_FOR_QUALITY_SIGNAL,
        lowQualityShareThreshold: Double = DEFAULT_LOW_QUALITY_SHARE,
    ): ZoneOfferFlowMetrics? {
        require(nowEpochMillis >= 0L) { "nowEpochMillis cannot be negative" }
        require(windowMillis in 1L..MAXIMUM_WINDOW_MILLIS) { "windowMillis is outside the supported range" }
        require(minimumSamples > 0) { "minimumSamples must be positive" }
        require(lowQualityShareThreshold.isFinite() && lowQualityShareThreshold in 0.0..1.0) {
            "lowQualityShareThreshold must be between 0 and 1"
        }
        val zoneId = currentZoneId?.takeIf { it.isNotBlank() } ?: return null
        val windowStart = (nowEpochMillis - windowMillis).coerceAtLeast(0L)

        snapshots.forEach(RideDecisionSnapshotRules::validate)
        val decisions = snapshots.asSequence()
            .filter { it.zoneId == zoneId }
            .filter { it.recommendation in SUPPORTED_RECOMMENDATIONS }
            .filter { it.capturedAtEpochMillis in windowStart..nowEpochMillis }
            // An ID is unique only inside a provider namespace. Keep cross-provider collisions.
            .groupBy { it.provider.trim().lowercase() to it.offerId }
            .values
            .mapNotNull { matching -> matching.maxByOrNull { it.capturedAtEpochMillis } }
            .sortedBy { it.capturedAtEpochMillis }
        if (decisions.isEmpty()) return null

        val accept = decisions.count { it.recommendation == ShiftRecommendation.ACCEPT }
        val wait = decisions.count { it.recommendation == ShiftRecommendation.WAIT }
        val skip = decisions.count { it.recommendation == ShiftRecommendation.SKIP }
        val count = decisions.size
        val belowFloorsShare = (wait + skip).toDouble() / count.toDouble()
        val evidenceStatus = when {
            count < minimumSamples -> OfferFlowEvidenceStatus.INSUFFICIENT
            belowFloorsShare >= lowQualityShareThreshold -> OfferFlowEvidenceStatus.LOW_QUALITY
            accept.toDouble() / count.toDouble() >= 0.5 -> OfferFlowEvidenceStatus.PROMISING
            else -> OfferFlowEvidenceStatus.MIXED
        }
        val gaps = decisions.map { it.capturedAtEpochMillis }
            .zipWithNext { earlier, later -> (later - earlier) / 60_000.0 }

        return ZoneOfferFlowMetrics(
            zoneId = zoneId,
            windowStartEpochMillis = windowStart,
            windowEndEpochMillis = nowEpochMillis,
            observedDecisionCount = count,
            acceptCount = accept,
            waitCount = wait,
            skipCount = skip,
            belowConfiguredFloorsShare = belowFloorsShare,
            observedDecisionRatePerHour = count.toDouble() * 3_600_000.0 / windowMillis.toDouble(),
            medianEstimatedNetEgp = median(decisions.mapNotNull { it.estimatedNetEgp }),
            medianEstimatedNetPerHourEgp = median(decisions.mapNotNull { it.estimatedNetPerHourEgp }),
            medianEstimatedNetPerKmEgp = median(decisions.mapNotNull { it.estimatedNetPerKmEgp }),
            medianInterDecisionGapMinutes = median(gaps),
            mostRecentObservedAtEpochMillis = decisions.maxOf { it.capturedAtEpochMillis },
            evidenceStatus = evidenceStatus,
        )
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            sorted[middle - 1] / 2.0 + sorted[middle] / 2.0
        }
    }

    private val SUPPORTED_RECOMMENDATIONS = setOf(
        ShiftRecommendation.ACCEPT,
        ShiftRecommendation.WAIT,
        ShiftRecommendation.SKIP,
    )
}
