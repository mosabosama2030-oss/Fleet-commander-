package com.mosaabai.fleetcommander.core

object ShiftSessionMergePolicy {
    fun merge(
        existing: List<ShiftSession>,
        imported: List<ShiftSession>,
    ): List<ShiftSession> {
        ShiftSessionRules.validateAll(existing)
        ShiftSessionRules.validateAll(imported)

        val merged = LinkedHashMap<String, ShiftSession>(existing.size + imported.size)
        existing.forEach { merged[it.id] = it }
        imported.forEach { session ->
            require(!merged.containsKey(session.id) || existing.any { it.id == session.id }) {
                "Duplicate imported shift ID"
            }
            merged.putIfAbsent(session.id, session)
        }

        val result = merged.values
            .sortedWith(compareBy<ShiftSession> { it.startedAtEpochMillis }.thenBy { it.id })
        ShiftSessionRules.validateAll(result)
        return result
    }
}
