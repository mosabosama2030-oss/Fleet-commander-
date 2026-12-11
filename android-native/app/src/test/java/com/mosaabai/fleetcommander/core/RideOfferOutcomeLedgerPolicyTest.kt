package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideOfferOutcome
import com.mosaabai.fleetcommander.notifications.RideOfferOutcomeStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RideOfferOutcomeLedgerPolicyTest {
    private fun completed(
        id: String,
        payout: Double,
        distance: Double,
        minutes: Double,
        extra: Double,
    ) = RideOfferOutcome(
        offerId = id,
        provider = RideProvider.UBER,
        offerReceivedAtEpochMillis = 1_000L,
        status = RideOfferOutcomeStatus.COMPLETED,
        recordedAtEpochMillis = 10_000L,
        actualDriverPayoutEgp = payout,
        actualTotalDistanceKm = distance,
        actualDurationMinutes = minutes,
        actualOtherCostsEgp = extra,
        fuelPriceEgpPerLiterSnapshot = 12.0,
        fuelEfficiencyKmPerLiterSnapshot = 10.0,
        vehicleReserveEgpPerKmSnapshot = 1.5,
    )

    @Test
    fun summaryCountsOutcomesAndCalculatesWeightedHourlyNet() {
        val first = completed("offer-1", 250.0, 20.0, 50.0, 10.0)
        val second = completed("offer-2", 100.0, 10.0, 30.0, 3.0)
        val skipped = first.copy(
            offerId = "offer-3",
            status = RideOfferOutcomeStatus.SKIPPED,
            actualDriverPayoutEgp = null,
            actualTotalDistanceKm = null,
            actualDurationMinutes = null,
            actualOtherCostsEgp = null,
            fuelPriceEgpPerLiterSnapshot = null,
            fuelEfficiencyKmPerLiterSnapshot = null,
            vehicleReserveEgpPerKmSnapshot = null,
        )
        val cancelled = skipped.copy(
            offerId = "offer-4",
            status = RideOfferOutcomeStatus.CANCELLED,
        )

        val result = RideOfferOutcomeLedgerPolicy.summarize(
            listOf(first, second, skipped, cancelled),
        )

        assertEquals(4, result.totalRecordedCount)
        assertEquals(2, result.completedCount)
        assertEquals(1, result.skippedCount)
        assertEquals(1, result.cancelledCount)
        assertEquals(0, result.expiredCount)
        assertEquals(2, result.calculatedCount)
        assertEquals(0, result.incompleteCompletedCount)
        assertEquals(256.0, result.actualOperatingNetTotalEgp!!, 0.001)
        assertEquals(80.0, result.actualDurationTotalMinutes, 0.001)
        assertEquals(192.0, result.weightedNetPerHourEgp!!, 0.001)
    }

    @Test
    fun missingHistoricalCostSnapshotIsCountedAsIncompleteNotEstimated() {
        val missingCosts = completed("offer-incomplete", 250.0, 20.0, 50.0, 10.0).copy(
            fuelPriceEgpPerLiterSnapshot = null,
            fuelEfficiencyKmPerLiterSnapshot = null,
            vehicleReserveEgpPerKmSnapshot = null,
        )

        val result = RideOfferOutcomeLedgerPolicy.summarize(listOf(missingCosts))

        assertEquals(1, result.completedCount)
        assertEquals(0, result.calculatedCount)
        assertEquals(1, result.incompleteCompletedCount)
        assertNull(result.actualOperatingNetTotalEgp)
        assertNull(result.weightedNetPerHourEgp)
    }
}
