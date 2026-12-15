package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class RideDecisionSnapshotCalibrationEngineTest {
    private fun snapshot(
        offerId: String = "offer-1",
        provider: String = "UBER",
        estimate: Double? = 100.0,
    ) = RideDecisionSnapshot(
        offerId = offerId,
        provider = provider,
        capturedAtEpochMillis = 1_000L,
        recommendation = ShiftRecommendation.ACCEPT,
        estimatedNetEgp = estimate,
        estimatedNetPerHourEgp = 200.0,
        estimatedNetPerKmEgp = 10.0,
        totalDistanceKm = 10.0,
        fareEgp = 150.0,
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

    private fun completed(
        offerId: String? = "offer-1",
        provider: RideLogProvider = RideLogProvider.UBER,
        payout: Double? = 130.0,
        fuel: Double? = 10.0,
    ) = RideHistoryRecord(
        id = UUID.randomUUID().toString(),
        provider = provider,
        status = RideLogStatus.COMPLETED,
        recordedAtEpochMillis = 2_000L,
        actualDriverPayoutEgp = payout,
        actualTotalDistanceKm = 10.0,
        actualDurationMinutes = 35.0,
        actualFuelCostEgp = fuel,
        actualMaintenanceCostEgp = 10.0,
        actualOtherCostsEgp = 10.0,
        sourceOfferId = offerId,
    )

    @Test
    fun exactLinkedCompletedOutcomeUsesCapturedEstimate() {
        val report = RideDecisionSnapshotCalibrationEngine.analyze(
            listOf(completed()), listOf(snapshot())
        )
        assertEquals(1, report.eligibleComparisons)
        assertEquals(0.0, report.providers.single().medianResidualEgp, 0.0001)
    }

    @Test
    fun excludesUnlinkedMissingAndAmbiguousSnapshotMatches() {
        val report = RideDecisionSnapshotCalibrationEngine.analyze(
            listOf(completed(), completed(offerId = null), completed(offerId = "missing")),
            listOf(snapshot(), snapshot(offerId = "offer-1", estimate = 90.0))
        )
        assertEquals(0, report.eligibleComparisons)
        assertEquals(1, report.unlinkedRecords)
        assertEquals(1, report.missingSnapshotRecords)
        assertEquals(1, report.ambiguousSnapshotRecords)
    }

    @Test
    fun excludesProviderMismatchMissingEstimateAndIncompleteActual() {
        val records = listOf(
            completed(offerId = "wrong-provider"),
            completed(offerId = "no-estimate"),
            completed(offerId = "incomplete", fuel = null),
        )
        val snapshots = listOf(
            snapshot(offerId = "wrong-provider", provider = "DIDI"),
            snapshot(offerId = "no-estimate", estimate = null),
            snapshot(offerId = "incomplete"),
        )
        val report = RideDecisionSnapshotCalibrationEngine.analyze(records, snapshots)
        assertEquals(1, report.providerMismatchRecords)
        assertEquals(1, report.missingEstimateRecords)
        assertEquals(1, report.incompleteActualRecords)
        assertTrue(report.providers.isEmpty())
    }

    @Test
    fun skippedRecordsNeverEnterSnapshotCalibration() {
        val skipped = completed().copy(status = RideLogStatus.SKIPPED)
        val report = RideDecisionSnapshotCalibrationEngine.analyze(listOf(skipped), listOf(snapshot()))
        assertEquals(0, report.completedRecords)
        assertEquals(0, report.eligibleComparisons)
    }

    @Test
    fun calibrationLinksCrossProviderOfferIdCollisionsToTheMatchingPlatform() {
        val report = RideDecisionSnapshotCalibrationEngine.analyze(
            records = listOf(
                completed(offerId = "shared", provider = RideLogProvider.UBER),
                completed(offerId = "shared", provider = RideLogProvider.DIDI),
            ),
            snapshots = listOf(
                snapshot(offerId = "shared", provider = "UBER", estimate = 100.0),
                snapshot(offerId = "shared", provider = "DIDI", estimate = 90.0),
            ),
        )

        assertEquals(2, report.eligibleComparisons)
        assertEquals(2, report.providers.size)
        assertTrue(report.providers.all { it.sampleCount == 1 })
    }

    @Test
    fun groupsResidualMetricsByProvider() {
        val report = RideDecisionSnapshotCalibrationEngine.analyze(
            listOf(
                completed(),
                completed(offerId = "offer-2", provider = RideLogProvider.DIDI),
            ),
            listOf(snapshot(), snapshot(offerId = "offer-2", provider = "DIDI", estimate = 80.0)),
        )
        assertEquals(2, report.providers.size)
        assertTrue(report.providers.any { it.provider == RideLogProvider.UBER })
        assertTrue(report.providers.any { it.provider == RideLogProvider.DIDI })
    }
}
