package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideOfferOutcome
import com.mosaabai.fleetcommander.notifications.RideOfferOutcomeStatus
import kotlin.math.round

data class RideOutcomeLedgerSummary(
    val totalRecordedCount: Int,
    val completedCount: Int,
    val skippedCount: Int,
    val cancelledCount: Int,
    val expiredCount: Int,
    val calculatedCount: Int,
    val incompleteCompletedCount: Int,
    val actualOperatingNetTotalEgp: Double?,
    val actualDurationTotalMinutes: Double,
    /** Weighted net/hour: total calculated net divided by total recorded duration. */
    val weightedNetPerHourEgp: Double?,
)

/**
 * Summarizes only manually recorded offer outcomes. It deliberately does not infer
 * unrecorded rides, other income, shift expenses, or a full-shift accounting result.
 */
object RideOfferOutcomeLedgerPolicy {
    fun summarize(outcomes: List<RideOfferOutcome>): RideOutcomeLedgerSummary {
        val bounded = outcomes.takeLast(MAX_OUTCOMES)
        val completed = bounded.filter { it.status == RideOfferOutcomeStatus.COMPLETED }
        val calculated = completed.mapNotNull { outcome ->
            val evaluation = runCatching { RideOfferOutcomePolicy.calculate(outcome) }.getOrNull()
                ?: return@mapNotNull null
            if (!evaluation.isCalculated) return@mapNotNull null
            outcome to evaluation
        }

        val totalNet = calculated.sumOf { it.second.actualOperatingNetEgp ?: 0.0 }
        val totalMinutes = calculated.sumOf { it.first.actualDurationMinutes ?: 0.0 }
        val finiteNet = totalNet.takeIf { calculated.isNotEmpty() && it.isFinite() }
        val finiteMinutes = totalMinutes.takeIf { it.isFinite() && it > 0.0 }
        val weightedPerHour = if (finiteNet != null && finiteMinutes != null) {
            finiteNet * 60.0 / finiteMinutes
        } else null

        return RideOutcomeLedgerSummary(
            totalRecordedCount = bounded.size,
            completedCount = completed.size,
            skippedCount = bounded.count { it.status == RideOfferOutcomeStatus.SKIPPED },
            cancelledCount = bounded.count { it.status == RideOfferOutcomeStatus.CANCELLED },
            expiredCount = bounded.count { it.status == RideOfferOutcomeStatus.EXPIRED },
            calculatedCount = calculated.size,
            incompleteCompletedCount = completed.size - calculated.size,
            actualOperatingNetTotalEgp = finiteNet?.round2(),
            actualDurationTotalMinutes = finiteMinutes ?: 0.0,
            weightedNetPerHourEgp = weightedPerHour?.takeIf { it.isFinite() }?.round2(),
        )
    }

    private fun Double.round2(): Double = round(this * 100.0) / 100.0

    private const val MAX_OUTCOMES = 200
}
