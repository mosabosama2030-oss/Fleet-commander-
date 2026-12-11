package com.mosaabai.fleetcommander.core

object RideOutcomeMergePolicy {
    fun merge(
        existing: List<RideOutcome>,
        imported: List<RideOutcome>,
        mergedShifts: List<ShiftSession>,
    ): List<RideOutcome> {
        RideOutcomeRules.validateAll(existing, mergedShifts)
        RideOutcomeRules.validateAll(imported, mergedShifts)

        val merged = LinkedHashMap<String, RideOutcome>(existing.size + imported.size)
        existing.forEach { merged[it.id] = it }
        imported.forEach { outcome -> merged.putIfAbsent(outcome.id, outcome) }

        val result = merged.values.sortedWith(
            compareBy<RideOutcome> { it.completedAtEpochMillis }.thenBy { it.id },
        )
        RideOutcomeRules.validateAll(result, mergedShifts)
        return result
    }
}
