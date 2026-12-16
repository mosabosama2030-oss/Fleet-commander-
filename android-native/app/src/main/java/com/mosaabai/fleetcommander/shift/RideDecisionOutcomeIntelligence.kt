package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshotRules
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus

/**
 * Describes the amount of linked evidence in a cohort. These are product display bands,
 * not statistical confidence intervals or a claim of predictive certainty.
 */
enum class OutcomeSampleMaturity {
    EXPLORATORY,
    LIMITED,
    PROVISIONAL,
}

data class DecisionOutcomeCohort(
    val provider: RideLogProvider,
    val recommendation: ShiftRecommendation,
    val linkedOutcomeCount: Int,
    val acceptedOrCompletedCount: Int,
    val skippedCount: Int,
    val cancelledCount: Int,
    val completedWithActualNetCount: Int,
    val medianActualNetEgp: Double?,
    val meanActualNetPerHourEgp: Double?,
    val recommendationFollowedCount: Int,
    val recommendationOverriddenCount: Int,
    val measurableActionCount: Int,
    val actionAgreementPercent: Double?,
    val sampleMaturity: OutcomeSampleMaturity,
)

data class DecisionOutcomeIntelligenceReport(
    val totalRideRecords: Int,
    val exactLinkedOutcomes: Int,
    val unlinkedOutcomes: Int,
    val missingSnapshotOutcomes: Int,
    val ambiguousSnapshotOutcomes: Int,
    val providerMismatchOutcomes: Int,
    val cohorts: List<DecisionOutcomeCohort>,
)

/**
 * Retrospective, offline decision-outcome analytics.
 *
 * A record is included only when its source offer ID resolves to exactly one snapshot
 * and the snapshot provider matches the recorded provider. It never estimates earnings
 * for skipped offers, treats missing data as zero, or changes recommendation policy.
 */
object RideDecisionOutcomeIntelligence {
    const val LIMITED_SAMPLE_MINIMUM = 5
    const val PROVISIONAL_SAMPLE_MINIMUM = 20

    private data class LinkedOutcome(
        val record: RideHistoryRecord,
        val snapshot: RideDecisionSnapshot,
    )

    fun analyze(
        records: List<RideHistoryRecord>,
        snapshots: List<RideDecisionSnapshot>,
    ): DecisionOutcomeIntelligenceReport {
        records.forEach(DriverOperationsRules::validateRecord)
        snapshots.forEach(RideDecisionSnapshotRules::validate)

        val snapshotsByOffer = snapshots.groupBy { it.offerId }
        val snapshotsByIdentity = snapshots.groupBy { RideDecisionSnapshotRules.identityKey(it) }
        val linked = mutableListOf<LinkedOutcome>()
        var unlinked = 0
        var missingSnapshot = 0
        var ambiguousSnapshot = 0
        var providerMismatch = 0

        records.forEach { record ->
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
                ambiguousSnapshot++
                return@forEach
            }
            linked += LinkedOutcome(record, matches.single())
        }

        val cohorts = linked
            .groupBy { it.record.provider to it.snapshot.recommendation }
            .map { (key, outcomes) ->
                val (provider, recommendation) = key
                val completedNets = outcomes.mapNotNull { outcome ->
                    if (outcome.record.status != RideLogStatus.COMPLETED) return@mapNotNull null
                    outcome.record.actualNetEgpOrNull()
                }
                val hourlyNets = outcomes.mapNotNull { outcome ->
                    val record = outcome.record
                    if (record.status != RideLogStatus.COMPLETED) return@mapNotNull null
                    val net = record.actualNetEgpOrNull() ?: return@mapNotNull null
                    val minutes = record.actualDurationMinutes ?: return@mapNotNull null
                    (net / (minutes / 60.0)).takeIf { it.isFinite() }
                }
                var followed = 0
                var overridden = 0
                outcomes.forEach { outcome ->
                    when (actionAgreement(recommendation, outcome.record.status)) {
                        true -> followed++
                        false -> overridden++
                        null -> Unit
                    }
                }
                val measurable = followed + overridden
                DecisionOutcomeCohort(
                    provider = provider,
                    recommendation = recommendation,
                    linkedOutcomeCount = outcomes.size,
                    acceptedOrCompletedCount = outcomes.count {
                        it.record.status == RideLogStatus.ACCEPTED ||
                            it.record.status == RideLogStatus.COMPLETED
                    },
                    skippedCount = outcomes.count { it.record.status == RideLogStatus.SKIPPED },
                    cancelledCount = outcomes.count { it.record.status == RideLogStatus.CANCELLED },
                    completedWithActualNetCount = completedNets.size,
                    medianActualNetEgp = completedNets.takeIf { it.isNotEmpty() }?.let(::median),
                    meanActualNetPerHourEgp = hourlyNets.average()
                        .takeIf { hourlyNets.isNotEmpty() && it.isFinite() },
                    recommendationFollowedCount = followed,
                    recommendationOverriddenCount = overridden,
                    measurableActionCount = measurable,
                    actionAgreementPercent = if (measurable == 0) null
                        else followed.toDouble() * 100.0 / measurable,
                    sampleMaturity = maturity(outcomes.size),
                )
            }
            .sortedWith(
                compareByDescending<DecisionOutcomeCohort> { it.linkedOutcomeCount }
                    .thenBy { it.provider.name }
                    .thenBy { it.recommendation.name }
            )

        return DecisionOutcomeIntelligenceReport(
            totalRideRecords = records.size,
            exactLinkedOutcomes = linked.size,
            unlinkedOutcomes = unlinked,
            missingSnapshotOutcomes = missingSnapshot,
            ambiguousSnapshotOutcomes = ambiguousSnapshot,
            providerMismatchOutcomes = providerMismatch,
            cohorts = cohorts,
        )
    }

    private fun actionAgreement(
        recommendation: ShiftRecommendation,
        status: RideLogStatus,
    ): Boolean? = when (recommendation) {
        ShiftRecommendation.ACCEPT -> when (status) {
            RideLogStatus.ACCEPTED, RideLogStatus.COMPLETED -> true
            RideLogStatus.SKIPPED -> false
            RideLogStatus.CANCELLED, RideLogStatus.EXPIRED -> null
        }
        ShiftRecommendation.SKIP -> when (status) {
            RideLogStatus.SKIPPED -> true
            RideLogStatus.ACCEPTED, RideLogStatus.COMPLETED -> false
            RideLogStatus.CANCELLED, RideLogStatus.EXPIRED -> null
        }
        ShiftRecommendation.WAIT,
        ShiftRecommendation.NEEDS_DATA,
        ShiftRecommendation.INVALID_INPUT -> null
    }

    private fun maturity(sampleCount: Int): OutcomeSampleMaturity = when {
        sampleCount >= PROVISIONAL_SAMPLE_MINIMUM -> OutcomeSampleMaturity.PROVISIONAL
        sampleCount >= LIMITED_SAMPLE_MINIMUM -> OutcomeSampleMaturity.LIMITED
        else -> OutcomeSampleMaturity.EXPLORATORY
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else sorted[middle - 1] / 2.0 + sorted[middle] / 2.0
    }
}
