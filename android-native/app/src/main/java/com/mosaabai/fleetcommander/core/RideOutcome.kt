package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideProvider
import java.util.UUID

/**
 * A manually recorded completed trip. driverPayoutEgp is the amount credited to the driver
 * after platform deductions; it must never be reduced by platform commission a second time.
 */
data class RideOutcome(
    val id: String,
    val shiftId: String,
    val provider: RideProvider,
    val completedAtEpochMillis: Long,
    val driverPayoutEgp: Double,
    val actualDistanceKm: Double,
    val actualDurationMinutes: Double,
    val additionalExpenseEgp: Double,
)

object RideOutcomeRules {
    const val MAX_RECORDS = 5_000
    const val MAX_PAYOUT_EGP = 100_000.0
    const val MAX_DISTANCE_KM = 500.0
    const val MAX_DURATION_MINUTES = 720.0
    const val MAX_ADDITIONAL_EXPENSE_EGP = 20_000.0

    fun validate(outcome: RideOutcome, shift: ShiftSession) {
        ShiftSessionRules.validate(shift)
        requireCanonicalUuid(outcome.id, "Ride outcome ID")
        requireCanonicalUuid(outcome.shiftId, "Ride outcome shift ID")
        require(outcome.shiftId == shift.id) { "Ride outcome must reference its owning shift" }
        require(outcome.completedAtEpochMillis >= shift.startedAtEpochMillis) {
            "Trip completion cannot precede shift start"
        }
        val shiftEnd = shift.endedAtEpochMillis
        require(shiftEnd == null || outcome.completedAtEpochMillis <= shiftEnd) {
            "Trip completion cannot follow shift end"
        }
        val pauseStarted = shift.pauseStartedAtEpochMillis
        require(pauseStarted == null || outcome.completedAtEpochMillis <= pauseStarted) {
            "Trip completion cannot occur during the current shift pause"
        }
        require(outcome.driverPayoutEgp.isFinite() &&
            outcome.driverPayoutEgp in 0.0..MAX_PAYOUT_EGP
        ) { "Driver payout is outside the allowed range" }
        require(outcome.actualDistanceKm.isFinite() &&
            outcome.actualDistanceKm in 0.01..MAX_DISTANCE_KM
        ) { "Actual trip distance is outside the allowed range" }
        require(outcome.actualDurationMinutes.isFinite() &&
            outcome.actualDurationMinutes in 0.1..MAX_DURATION_MINUTES
        ) { "Actual trip duration is outside the allowed range" }
        require(outcome.additionalExpenseEgp.isFinite() &&
            outcome.additionalExpenseEgp in 0.0..MAX_ADDITIONAL_EXPENSE_EGP
        ) { "Additional trip expense is outside the allowed range" }
    }

    fun validateAll(outcomes: List<RideOutcome>, shifts: List<ShiftSession>) {
        ShiftSessionRules.validateAll(shifts)
        require(outcomes.size <= MAX_RECORDS) { "Too many ride outcome records" }
        val shiftsById = shifts.associateBy { it.id }
        val ids = HashSet<String>(outcomes.size)
        outcomes.forEach { outcome ->
            require(ids.add(outcome.id)) { "Duplicate ride outcome ID" }
            val shift = shiftsById[outcome.shiftId]
                ?: throw IllegalArgumentException("Ride outcome references an unknown shift")
            validate(outcome, shift)
        }
    }

    private fun requireCanonicalUuid(value: String, label: String) {
        val parsed = try {
            UUID.fromString(value)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("$label must be a canonical UUID")
        }
        require(parsed.toString() == value) { "$label must be a canonical UUID" }
    }
}
