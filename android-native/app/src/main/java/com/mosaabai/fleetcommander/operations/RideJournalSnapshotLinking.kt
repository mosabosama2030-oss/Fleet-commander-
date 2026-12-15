package com.mosaabai.fleetcommander.operations

/**
 * Returns only unused, exact-provider decision snapshots that can be linked to a new
 * journal outcome. A snapshot already referenced by any journal record is never offered
 * again, preventing accidental many-to-one outcome linkage from the UI.
 */
object RideJournalSnapshotLinking {
    fun availableSnapshots(
        state: DriverOperationsState,
        provider: RideLogProvider,
    ): List<RideDecisionSnapshot> {
        val alreadyLinkedIdentities = state.rideHistory
            .mapNotNull { record ->
                record.sourceOfferId?.let {
                    RideDecisionSnapshotRules.identityKey(record.provider.name, it)
                }
            }
            .toHashSet()
        return state.decisionSnapshots
            .asSequence()
            .filter { it.provider.equals(provider.name, ignoreCase = true) }
            .filterNot { RideDecisionSnapshotRules.identityKey(it) in alreadyLinkedIdentities }
            .sortedByDescending { it.capturedAtEpochMillis }
            .toList()
    }
}
