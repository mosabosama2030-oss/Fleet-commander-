package com.mosaabai.fleetcommander.core

data class FleetAppState(
    val messages: List<ChatMessage> = emptyList(),
    val shiftSessions: List<ShiftSession> = emptyList(),
    val rideOutcomes: List<RideOutcome> = emptyList(),
)

object FleetAppStateMergePolicy {
    fun merge(existing: FleetAppState, imported: FleetAppState): FleetAppState {
        val mergedShifts = ShiftSessionMergePolicy.merge(
            existing.shiftSessions,
            imported.shiftSessions,
        )
        return FleetAppState(
            messages = ConversationMergePolicy.merge(existing.messages, imported.messages),
            shiftSessions = mergedShifts,
            rideOutcomes = RideOutcomeMergePolicy.merge(
                existing.rideOutcomes,
                imported.rideOutcomes,
                mergedShifts,
            ),
        )
    }
}
