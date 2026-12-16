package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshotAnalytics
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshotRules
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import kotlin.math.abs

/** Offline calibration sourced only from an exact, unique offer-to-snapshot link. */
data class SnapshotProviderCalibration(
    val provider: RideLogProvider,
    val sampleCount: Int,
    val medianResidualEgp: Double,
    val meanResidualEgp: Double,
    val meanAbsoluteErrorEgp: Double,
    val overestimatedCount: Int,
    val underestimatedCount: Int,
)

data class SnapshotCalibrationReport(
    val completedRecords: Int,
    val eligibleComparisons: Int,
    val unlinkedRecords: Int,
    val missingSnapshotRecords: Int,
    val ambiguousSnapshotRecords: Int,
    val providerMismatchRecords: Int,
    val missingEstimateRecords: Int,
    val incompleteActualRecords: Int,
    val providers: List<SnapshotProviderCalibration>,
)

/**
 * Completed rides only; exact unique offer ID; matching provider; captured estimate and
 * fully computable actual net. Retrospective only: no policy or profile mutation.
 */
object RideDecisionSnapshotCalibrationEngine {
    private data class Residual(val provider: RideLogProvider, val value: Double)

    fun analyze(
        records: List<RideHistoryRecord>,
        snapshots: List<RideDecisionSnapshot>,
    ): SnapshotCalibrationReport {
        val completed = records.filter { it.status == RideLogStatus.COMPLETED }
        val snapshotsByOffer = snapshots.groupBy { it.offerId }
        val snapshotsByIdentity = snapshots.groupBy { RideDecisionSnapshotRules.identityKey(it) }
        val residuals = mutableListOf<Residual>()
        var unlinked = 0
        var missingSnapshot = 0
        var ambiguous = 0
        var providerMismatch = 0
        var missingEstimate = 0
        var incompleteActual = 0

        completed.forEach { record ->
            val offerId = record.sourceOfferId
            if (offerId == null) {
                unlinked++
                return@forEach
            }
            val matches = snapshotsByIdentity[
                RideDecisionSnapshotRules.identityKey(record.provider.name, offerId)
            ].orEmpty()
            if (matches.isEmpty()) {
                if (snapshotsByOffer[offerId].isNullOrEmpty()) missingSnapshot++
                else providerMismatch++
                return@forEach
            }
            if (matches.size != 1) {
                ambiguous++
                return@forEach
            }
            val snapshot = matches.single()
            if (snapshot.estimatedNetEgp == null) {
                missingEstimate++
                return@forEach
            }
            if (record.actualNetEgpOrNull() == null) {
                incompleteActual++
                return@forEach
            }
            val comparison = RideDecisionSnapshotAnalytics.compare(record, listOf(snapshot))
            if (comparison == null) {
                incompleteActual++
                return@forEach
            }
            residuals += Residual(record.provider, comparison.actualMinusEstimatedNetEgp)
        }

        val providers = residuals.groupBy { it.provider }.map { (provider, values) ->
            val signed = values.map { it.value }
            SnapshotProviderCalibration(
                provider = provider,
                sampleCount = signed.size,
                medianResidualEgp = median(signed),
                meanResidualEgp = signed.average(),
                meanAbsoluteErrorEgp = signed.map(::abs).average(),
                overestimatedCount = signed.count { it < 0.0 },
                underestimatedCount = signed.count { it > 0.0 },
            )
        }.sortedWith(compareByDescending<SnapshotProviderCalibration> { it.sampleCount }.thenBy { it.provider.name })

        return SnapshotCalibrationReport(
            completedRecords = completed.size,
            eligibleComparisons = residuals.size,
            unlinkedRecords = unlinked,
            missingSnapshotRecords = missingSnapshot,
            ambiguousSnapshotRecords = ambiguous,
            providerMismatchRecords = providerMismatch,
            missingEstimateRecords = missingEstimate,
            incompleteActualRecords = incompleteActual,
            providers = providers,
        )
    }

    private fun median(values: List<Double>): Double {
        require(values.isNotEmpty())
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else (sorted[middle - 1] + sorted[middle]) / 2.0
    }
}
