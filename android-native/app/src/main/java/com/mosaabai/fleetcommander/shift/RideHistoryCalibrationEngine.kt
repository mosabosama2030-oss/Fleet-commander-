package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import kotlin.math.abs

/**
 * Sample-size label only. This is not a statistical confidence interval.
 */
enum class CalibrationEvidenceLevel {
    INSUFFICIENT,
    EARLY_SIGNAL,
    MODERATE_SIGNAL,
    STRONG_SIGNAL
}

/**
 * Retrospective estimate-quality metrics for one provider.
 *
 * residual = actual net - estimated net.
 * A negative medianResidualEgp means estimates have tended to overstate net.
 * suggestedCorrectionEgp is informational only and is never applied to decisions.
 */
data class ProviderEstimateCalibration(
    val provider: RideLogProvider,
    val sampleCount: Int,
    val medianResidualEgp: Double,
    val meanResidualEgp: Double,
    val meanAbsoluteErrorEgp: Double,
    val medianAbsoluteErrorEgp: Double,
    val overestimatedCount: Int,
    val underestimatedCount: Int,
    val evidenceLevel: CalibrationEvidenceLevel,
    val suggestedCorrectionEgp: Double?
)

data class RideHistoryCalibrationReport(
    val eligibleCompletedComparisons: Int,
    val excludedCompletedRecords: Int,
    val providers: List<ProviderEstimateCalibration>
)

/**
 * Offline, deterministic feedback analysis.
 *
 * Only manually completed rides with both estimated net and fully computable
 * actual net are included. No model is trained and no profitability threshold
 * or recommendation rule is changed.
 */
object RideHistoryCalibrationEngine {
    const val MIN_SAMPLES_FOR_SUGGESTED_CORRECTION = 5

    private data class Comparison(
        val provider: RideLogProvider,
        val residualEgp: Double
    )

    fun analyze(records: List<RideHistoryRecord>): RideHistoryCalibrationReport {
        val completed = records.filter { it.status == RideLogStatus.COMPLETED }
        val comparisons = completed.mapNotNull { record ->
            val estimated = record.estimatedNetEgp ?: return@mapNotNull null
            val actual = record.actualNetEgpOrNull() ?: return@mapNotNull null
            if (!estimated.isFinite() || !actual.isFinite()) return@mapNotNull null

            val residual = actual - estimated
            if (!residual.isFinite()) return@mapNotNull null
            Comparison(record.provider, residual)
        }

        val grouped = comparisons.groupBy { it.provider }
        val providerReports = grouped.map { (provider, values) ->
            val residuals = values.map { it.residualEgp }
            val absoluteErrors = residuals.map(::abs)
            val medianResidual = median(residuals)
            val meanResidual = residuals.average()
            val meanAbsoluteError = absoluteErrors.average()
            val medianAbsoluteError = median(absoluteErrors)
            val overestimated = residuals.count { it < 0.0 }
            val underestimated = residuals.count { it > 0.0 }

            ProviderEstimateCalibration(
                provider = provider,
                sampleCount = values.size,
                medianResidualEgp = medianResidual,
                meanResidualEgp = meanResidual,
                meanAbsoluteErrorEgp = meanAbsoluteError,
                medianAbsoluteErrorEgp = medianAbsoluteError,
                overestimatedCount = overestimated,
                underestimatedCount = underestimated,
                evidenceLevel = evidenceLevel(values.size),
                suggestedCorrectionEgp = medianResidual.takeIf {
                    values.size >= MIN_SAMPLES_FOR_SUGGESTED_CORRECTION
                }
            )
        }.sortedWith(
            compareByDescending<ProviderEstimateCalibration> { it.sampleCount }
                .thenBy { it.provider.name }
        )

        return RideHistoryCalibrationReport(
            eligibleCompletedComparisons = comparisons.size,
            excludedCompletedRecords = completed.size - comparisons.size,
            providers = providerReports
        )
    }

    private fun evidenceLevel(sampleCount: Int): CalibrationEvidenceLevel = when {
        sampleCount < MIN_SAMPLES_FOR_SUGGESTED_CORRECTION ->
            CalibrationEvidenceLevel.INSUFFICIENT
        sampleCount < 10 -> CalibrationEvidenceLevel.EARLY_SIGNAL
        sampleCount < 25 -> CalibrationEvidenceLevel.MODERATE_SIGNAL
        else -> CalibrationEvidenceLevel.STRONG_SIGNAL
    }

    private fun median(values: List<Double>): Double {
        require(values.isNotEmpty())
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        }
    }
}
