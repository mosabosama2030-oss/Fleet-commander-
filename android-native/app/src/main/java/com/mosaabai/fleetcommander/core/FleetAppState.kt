package com.mosaabai.fleetcommander.core

data class FleetAppState(
    val messages: List<ChatMessage> = emptyList(),
    val shiftSessions: List<ShiftSession> = emptyList(),
)

object FleetAppStateMergePolicy {
    fun merge(existing: FleetAppState, imported: FleetAppState): FleetAppState {
        return FleetAppState(
            messages = ConversationMergePolicy.merge(existing.messages, imported.messages),
            shiftSessions = ShiftSessionMergePolicy.merge(
                existing.shiftSessions,
                imported.shiftSessions,
            ),
        )
    }
}
