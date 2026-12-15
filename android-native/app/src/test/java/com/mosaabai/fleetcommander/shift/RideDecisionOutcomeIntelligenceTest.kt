package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class RideDecisionOutcomeIntelligenceTest {
    private fun snapshot(
        offerId: String,
        recommendation: ShiftRecommendation,
        provider: String = "UBER",
    ) = RideDecisionSnapshot(
        offerId = offerId,
        provider = provider,
        capturedAtEpochMillis = 1_000L,
        recommendation = recommendation,
        estimatedNetEgp = 90.0,
        estimatedNetPerHourEgp = 180.0,
        estimatedNetPerKmEgp = 9.0,
        totalDistanceKm = 10.0,
        fareEgp = 130.0,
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

    private fun outcome(
        offerId: String?,
        status: RideLogStatus,
        provider: RideLogProvider = RideLogProvider.UBER,
        payout: Double = 100.0,
        durationMinutes: Double = 30.0,
    ) = RideHistoryRecord(
        id = UUID.randomUUID().toString(),
        provider = provider,
        status = status,
        recordedAtEpochMillis = 2_000L,
        actualDriverPayoutEgp = if (status == RideLogStatus.COMPLETED) payout else null,
        actualTotalDistanceKm = if (status == RideLogStatus.COMPLETED) 10.0 else null,
        actualDurationMinutes = if (status == RideLogStatus.COMPLETED) durationMinutes else null,
        actualFuelCostEgp = if (status == RideLogStatus.COMPLETED) 10.0 else null,
        actualMaintenanceCostEgp = if (status == RideLogStatus.COMPLETED) 5.0 else null,
        actualOtherCostsEgp = if (status == RideLogStatus.COMPLETED) 5.0 else null,
        sourceOfferId = offerId,
    )

    @Test
    fun groupsExactLinkedOutcomesAndMeasuresOnlyObservableActionAgreement() {
        val records = listOf(
            outcome("accept-done", RideLogStatus.COMPLETED, payout = 120.0, durationMinutes = 30.0),
            outcome("accept-skipped", RideLogStatus.SKIPPED),
            outcome("skip-skipped", RideLogStatus.SKIPPED),
            outcome("skip-done", RideLogStatus.COMPLETED, payout = 100.0, durationMinutes = 60.0),
            outcome("wait-done", RideLogStatus.COMPLETED),
        )
        val snapshots = listOf(
            snapshot("accept-done", ShiftRecommendation.ACCEPT),
            snapshot("accept-skipped", ShiftRecommendation.ACCEPT),
            snapshot("skip-skipped", ShiftRecommendation.SKIP),
            snapshot("skip-done", ShiftRecommendation.SKIP),
            snapshot("wait-done", ShiftRecommendation.WAIT),
        )

        val report = RideDecisionOutcomeIntelligence.analyze(records, snapshots)
        val accept = report.cohorts.single { it.recommendation == ShiftRecommendation.ACCEPT }
        val skip = report.cohorts.single { it.recommendation == ShiftRecommendation.SKIP }
        val wait = report.cohorts.single { it.recommendation == ShiftRecommendation.WAIT }

        assertEquals(5, report.exactLinkedOutcomes)
        assertEquals(2, accept.linkedOutcomeCount)
        assertEquals(1, accept.recommendationFollowedCount)
        assertEquals(1, accept.recommendationOverriddenCount)
        assertEquals(50.0, accept.actionAgreementPercent!!, 0.0001)
        assertEquals(1, accept.completedWithActualNetCount)
        assertEquals(100.0, accept.medianActualNetEgp!!, 0.0001)
        assertEquals(200.0, accept.meanActualNetPerHourEgp!!, 0.0001)

        assertEquals(1, skip.recommendationFollowedCount)
        assertEquals(1, skip.recommendationOverriddenCount)
        assertEquals(50.0, skip.actionAgreementPercent!!, 0.0001)
        assertEquals(80.0, skip.medianActualNetEgp!!, 0.0001)
        assertEquals(80.0, skip.meanActualNetPerHourEgp!!, 0.0001)

        assertNull(wait.actionAgreementPercent)
        assertEquals(0, wait.measurableActionCount)
        assertEquals(OutcomeSampleMaturity.EXPLORATORY, accept.sampleMaturity)
    }

    @Test
    fun excludesUnlinkedMissingAmbiguousAndProviderMismatchedRecords() {
        val records = listOf(
            outcome(null, RideLogStatus.SKIPPED),
            outcome("missing", RideLogStatus.SKIPPED),
            outcome("duplicate", RideLogStatus.SKIPPED),
            outcome("wrong-provider", RideLogStatus.SKIPPED),
            outcome("valid", RideLogStatus.SKIPPED),
        )
        val snapshots = listOf(
            snapshot("duplicate", ShiftRecommendation.SKIP),
            snapshot("duplicate", ShiftRecommendation.ACCEPT),
            snapshot("wrong-provider", ShiftRecommendation.SKIP, provider = "DIDI"),
            snapshot("valid", ShiftRecommendation.SKIP),
        )

        val report = RideDecisionOutcomeIntelligence.analyze(records, snapshots)

        assertEquals(1, report.unlinkedOutcomes)
        assertEquals(1, report.missingSnapshotOutcomes)
        assertEquals(1, report.ambiguousSnapshotOutcomes)
        assertEquals(1, report.providerMismatchOutcomes)
        assertEquals(1, report.exactLinkedOutcomes)
        assertEquals(1, report.cohorts.single().recommendationFollowedCount)
    }

    @Test
    fun offerIdsCanCollideAcrossProvidersWithoutMakingTheLinkAmbiguous() {
        val report = RideDecisionOutcomeIntelligence.analyze(
            records = listOf(
                outcome("shared", RideLogStatus.COMPLETED, provider = RideLogProvider.UBER),
                outcome("shared", RideLogStatus.COMPLETED, provider = RideLogProvider.DIDI, payout = 130.0),
            ),
            snapshots = listOf(
                snapshot("shared", ShiftRecommendation.ACCEPT, provider = "UBER"),
                snapshot("shared", ShiftRecommendation.SKIP, provider = "DIDI"),
            ),
        )

        assertEquals(2, report.exactLinkedOutcomes)
        assertEquals(0, report.ambiguousSnapshotOutcomes)
        assertEquals(0, report.providerMismatchOutcomes)
        assertEquals(2, report.cohorts.size)
    }

    @Test
    fun sampleMaturityBandsAreExplicitAndNeverCalledStatisticalConfidence() {
        val records = (1..20).map { index ->
            outcome("offer-$index", RideLogStatus.SKIPPED)
        }
        val snapshots = (1..20).map { index ->
            snapshot("offer-$index", ShiftRecommendation.SKIP)
        }

        val report = RideDecisionOutcomeIntelligence.analyze(records, snapshots)
        val cohort = report.cohorts.single()

        assertEquals(20, cohort.linkedOutcomeCount)
        assertEquals(OutcomeSampleMaturity.PROVISIONAL, cohort.sampleMaturity)
        assertEquals(100.0, cohort.actionAgreementPercent!!, 0.0001)
        assertTrue(cohort.medianActualNetEgp == null)
        assertEquals(0, cohort.completedWithActualNetCount)
    }
}
