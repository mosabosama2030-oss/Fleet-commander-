package com.mosaabai.fleetcommander.core

data class ShiftEarningSummary(
    val shiftId: String,
    val rideCount: Int,
    val driverPayoutTotalEgp: Double,
    val additionalExpensesTotalEgp: Double,
    val balanceBeforeFuelAndWearEgp: Double,
    val actualDistanceTotalKm: Double,
    val actualTripDurationTotalMinutes: Double,
    val averagePayoutPerRideEgp: Double?,
    val payoutPerActiveShiftHourEgp: Double?,
)

data class ShiftEarningsInsights(
    val totalRideCount: Int,
    val totalDriverPayoutEgp: Double,
    val totalAdditionalExpensesEgp: Double,
    val totalActualDistanceKm: Double,
    val totalActualTripDurationMinutes: Double,
    val shiftsNewestFirst: List<ShiftEarningSummary>,
)

/**
 * Reports amounts entered from completed-trip receipts. It deliberately does not label
 * payout minus other entered expenses as profit: fuel and vehicle wear are not included.
 */
object ShiftEarningsInsightsPolicy {
    fun summarize(
        shifts: List<ShiftSession>,
        outcomes: List<RideOutcome>,
        nowEpochMillis: Long,
    ): ShiftEarningsInsights {
        require(nowEpochMillis >= 0L) { "Current time cannot be negative" }
        RideOutcomeRules.validateAll(outcomes, shifts)

        val outcomesByShift = outcomes.groupBy { it.shiftId }
        val newestFirst = shifts.sortedWith(
            compareByDescending<ShiftSession> { it.startedAtEpochMillis }.thenByDescending { it.id },
        )
        val summaries = newestFirst.map { shift ->
            val records = outcomesByShift[shift.id].orEmpty()
            val payout = records.sumOf { it.driverPayoutEgp }
            val expenses = records.sumOf { it.additionalExpenseEgp }
            val distance = records.sumOf { it.actualDistanceKm }
            val duration = records.sumOf { it.actualDurationMinutes }
            val activeMillis = ShiftSessionPolicy.activeElapsedMillis(shift, nowEpochMillis)
            val activeHours = activeMillis / 3_600_000.0

            require(payout.isFinite() && expenses.isFinite() && distance.isFinite() && duration.isFinite()) {
                "Shift earnings totals exceed the supported numeric range"
            }

            ShiftEarningSummary(
                shiftId = shift.id,
                rideCount = records.size,
                driverPayoutTotalEgp = payout,
                additionalExpensesTotalEgp = expenses,
                balanceBeforeFuelAndWearEgp = payout - expenses,
                actualDistanceTotalKm = distance,
                actualTripDurationTotalMinutes = duration,
                averagePayoutPerRideEgp = payout.takeIf { records.isNotEmpty() }
                    ?.div(records.size.toDouble()),
                payoutPerActiveShiftHourEgp = payout.takeIf { activeHours > 0.0 }
                    ?.div(activeHours),
            )
        }

        val totalPayout = outcomes.sumOf { it.driverPayoutEgp }
        val totalExpenses = outcomes.sumOf { it.additionalExpenseEgp }
        val totalDistance = outcomes.sumOf { it.actualDistanceKm }
        val totalDuration = outcomes.sumOf { it.actualDurationMinutes }
        require(totalPayout.isFinite() && totalExpenses.isFinite() &&
            totalDistance.isFinite() && totalDuration.isFinite()
        ) { "Total ride outcome values exceed the supported numeric range" }

        return ShiftEarningsInsights(
            totalRideCount = outcomes.size,
            totalDriverPayoutEgp = totalPayout,
            totalAdditionalExpensesEgp = totalExpenses,
            totalActualDistanceKm = totalDistance,
            totalActualTripDurationMinutes = totalDuration,
            shiftsNewestFirst = summaries,
        )
    }
}
