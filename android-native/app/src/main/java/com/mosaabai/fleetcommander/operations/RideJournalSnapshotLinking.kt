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
        val alreadyLinkedOfferIds = state.rideHistory
            .mapNotNull { it.sourceOfferId }
            .toHashSet()
        return state.decisionSnapshots
            .asSequence()
            .filter { it.provider.equals(provider.name, ignoreCase = true) }
            .filterNot { it.offerId in alreadyLinkedOfferIds }
            .sortedByDescending { it.capturedAtEpochMillis }
            .toList()
    }
}
