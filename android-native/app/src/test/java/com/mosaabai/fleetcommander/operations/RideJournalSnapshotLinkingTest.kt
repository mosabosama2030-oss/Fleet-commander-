package com.mosaabai.fleetcommander.operations

import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import org.junit.Assert.assertEquals
import org.junit.Test

class RideJournalSnapshotLinkingTest {
    private fun snapshot(
        offerId: String,
        provider: String = "UBER",
        capturedAt: Long,
    ) = RideDecisionSnapshot(
        offerId = offerId,
        provider = provider,
        capturedAtEpochMillis = capturedAt,
        recommendation = ShiftRecommendation.ACCEPT,
        estimatedNetEgp = 80.0,
        estimatedNetPerHourEgp = 160.0,
        estimatedNetPerKmEgp = 8.0,
        totalDistanceKm = 10.0,
        fareEgp = 120.0,
        fareBasis = "DRIVER_PAYOUT_AFTER_PLATFORM_FEE",
        commissionPercent = null,
        pickupDistanceKm = 2.0,
        tripDistanceKm = 8.0,
        emptyReturnDistanceKm = 0.0,
        durationMinutes = 30.0,
        fuelConsumptionLitersPer100Km = 8.0,
        fuelPriceEgpPerLiter = 17.0,
        maintenanceCostEgpPerKm = 1.0,
        otherCostEgp = 5.0,
        inputSources = emptyMap(),
    )

    @Test
    fun returnsOnlyUnusedSnapshotsForSelectedProviderNewestFirst() {
        val state = DriverOperationsState(
            rideHistory = listOf(
                RideHistoryRecord(
                    id = "4ecdcf9b-6db5-49a5-99a9-c8d0d3dfeb21",
                    provider = RideLogProvider.UBER,
                    status = RideLogStatus.COMPLETED,
                    recordedAtEpochMillis = 5_000L,
                    actualDriverPayoutEgp = 100.0,
                    actualTotalDistanceKm = 10.0,
                    actualDurationMinutes = 30.0,
                    actualFuelCostEgp = 10.0,
                    actualMaintenanceCostEgp = 5.0,
                    actualOtherCostsEgp = 0.0,
                    sourceOfferId = "already-linked",
                ),
                RideHistoryRecord(
                    id = "acdb4c8e-65d9-45f7-9bb6-0b5e59b56b9d",
                    provider = RideLogProvider.UBER,
                    status = RideLogStatus.SKIPPED,
                    recordedAtEpochMillis = 6_000L,
                    sourceOfferId = "already-skipped",
                ),
            ),
            decisionSnapshots = listOf(
                snapshot("older", capturedAt = 1_000L),
                snapshot("already-linked", capturedAt = 2_000L),
                snapshot("already-skipped", capturedAt = 2_500L),
                snapshot("newer", capturedAt = 3_000L),
                snapshot("didi", provider = "DIDI", capturedAt = 4_000L),
            ),
        )

        val result = RideJournalSnapshotLinking.availableSnapshots(state, RideLogProvider.UBER)

        assertEquals(listOf("newer", "older"), result.map { it.offerId })
    }

    @Test
    fun linkedOfferIdsAreScopedToProvider() {
        val sharedId = "shared-platform-id"
        val state = DriverOperationsState(
            rideHistory = listOf(
                RideHistoryRecord(
                    id = "4ecdcf9b-6db5-49a5-99a9-c8d0d3dfeb21",
                    provider = RideLogProvider.UBER,
                    status = RideLogStatus.SKIPPED,
                    recordedAtEpochMillis = 5_000L,
                    sourceOfferId = sharedId,
                ),
            ),
            decisionSnapshots = listOf(
                snapshot(sharedId, provider = "UBER", capturedAt = 1_000L),
                snapshot(sharedId, provider = "DIDI", capturedAt = 2_000L),
            ),
        )

        val didi = RideJournalSnapshotLinking.availableSnapshots(state, RideLogProvider.DIDI)

        assertEquals(listOf("DIDI"), didi.map { it.provider })
        assertEquals(listOf(sharedId), didi.map { it.offerId })
    }

    @Test
    fun returnsEmptyWhenNoUnusedSnapshotMatchesProvider() {
        val state = DriverOperationsState(
            decisionSnapshots = listOf(snapshot("didi", provider = "DIDI", capturedAt = 1_000L))
        )

        assertEquals(
            emptyList<RideDecisionSnapshot>(),
            RideJournalSnapshotLinking.availableSnapshots(state, RideLogProvider.UBER),
        )
    }
}
