package com.mosaabai.fleetcommander.operations

/** PROPOSED. Advisory shift protocols: pure rules, no storage, no UI. Unanswered is never treated as OK. */
enum class ProtocolStatus { INCOMPLETE, NEEDS_ATTENTION, OK }

enum class VehicleCheck { TIRES, ENGINE_OIL, COOLANT, FUEL, LIGHTS_AND_BRAKES }

enum class CheckAnswer { FINE, PROBLEM }

data class ShiftStartReport(
    val status: ProtocolStatus,
    val unanswered: List<VehicleCheck>,
    val problems: List<VehicleCheck>,
    val odometerMissing: Boolean,
    val odometerBelowPrevious: Boolean,
)

object ShiftStartProtocol {
    fun evaluate(
        answers: Map<VehicleCheck, CheckAnswer>,
        startOdometerKm: Long?,
        previousEndOdometerKm: Long?,
    ): ShiftStartReport {
        require(startOdometerKm == null || startOdometerKm >= 0) { "Odometer cannot be negative" }
        require(previousEndOdometerKm == null || previousEndOdometerKm >= 0) { "Odometer cannot be negative" }
        val unanswered = VehicleCheck.entries.filter { it !in answers }
        val problems = VehicleCheck.entries.filter { answers[it] == CheckAnswer.PROBLEM }
        val below = startOdometerKm != null && previousEndOdometerKm != null &&
            startOdometerKm < previousEndOdometerKm
        val status = when {
            problems.isNotEmpty() || below -> ProtocolStatus.NEEDS_ATTENTION
            unanswered.isNotEmpty() || startOdometerKm == null -> ProtocolStatus.INCOMPLETE
            else -> ProtocolStatus.OK
        }
        return ShiftStartReport(status, unanswered, problems, startOdometerKm == null, below)
    }
}

/** All amounts are piasters. Null means not entered, never zero. */
data class ShiftCashInput(
    val openingPiasters: Long?,
    val cashCollectedPiasters: Long?,
    val cashSpentPiasters: Long?,
    val countedPiasters: Long?,
)

data class ShiftCloseReport(
    val status: ProtocolStatus,
    val expectedCashPiasters: Long?,
    /** counted - expected: negative is a shortage, positive a surplus. */
    val differencePiasters: Long?,
    val distanceKm: Long?,
    val odometerBelowStart: Boolean,
)

object ShiftCloseProtocol {
    fun evaluate(cash: ShiftCashInput, startOdometerKm: Long?, endOdometerKm: Long?): ShiftCloseReport {
        listOf(
            cash.openingPiasters, cash.cashCollectedPiasters, cash.cashSpentPiasters,
            cash.countedPiasters, startOdometerKm, endOdometerKm,
        ).forEach { require(it == null || it >= 0) { "Values cannot be negative" } }

        val opening = cash.openingPiasters
        val collected = cash.cashCollectedPiasters
        val spent = cash.cashSpentPiasters
        val expected = if (opening != null && collected != null && spent != null) {
            Math.subtractExact(Math.addExact(opening, collected), spent)
        } else null
        val counted = cash.countedPiasters
        val difference = if (expected != null && counted != null) Math.subtractExact(counted, expected) else null

        val below = startOdometerKm != null && endOdometerKm != null && endOdometerKm < startOdometerKm
        val distance = if (startOdometerKm != null && endOdometerKm != null && !below) {
            endOdometerKm - startOdometerKm
        } else null

        val status = when {
            below || (difference != null && difference != 0L) || (expected != null && expected < 0) ->
                ProtocolStatus.NEEDS_ATTENTION
            difference == null || distance == null -> ProtocolStatus.INCOMPLETE
            else -> ProtocolStatus.OK
        }
        return ShiftCloseReport(status, expected, difference, distance, below)
    }
}
