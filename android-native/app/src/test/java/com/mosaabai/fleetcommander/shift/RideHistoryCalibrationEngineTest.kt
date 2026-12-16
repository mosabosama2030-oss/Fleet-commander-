package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class RideHistoryCalibrationEngineTest {

    private fun completed(
        provider: RideLogProvider = RideLogProvider.UBER,
        estimatedNet: Double? = 100.0,
        actualPayout: Double? = 130.0,
        fuel: Double? = 10.0,
        maintenance: Double? = 10.0,
        other: Double? = 10.0
    ) = RideHistoryRecord(
        id = UUID.randomUUID().toString(),
        provider = provider,
        status = RideLogStatus.COMPLETED,
        recordedAtEpochMillis = 1_000L,
        estimatedFareEgp = 150.0,
        estimatedNetEgp = estimatedNet,
        actualDriverPayoutEgp = actualPayout,
        actualTotalDistanceKm = 10.0,
        actualDurationMinutes = 30.0,
        actualFuelCostEgp = fuel,
        actualMaintenanceCostEgp = maintenance,
        actualOtherCostsEgp = other
    )

    @Test
    fun computesResidualAsActualMinusEstimated() {
        val report = RideHistoryCalibrationEngine.analyze(
            listOf(completed(estimatedNet = 100.0, actualPayout = 130.0))
        )

        val provider = report.providers.single()
        // Actual net = 130 - 10 - 10 - 10 = 100.
        assertEquals(0.0, provider.medianResidualEgp, 0.0001)
        assertEquals(1, report.eligibleCompletedComparisons)
    }

    @Test
    fun negativeResidualMeansTheEstimateOverstatedNet() {
        val report = RideHistoryCalibrationEngine.analyze(
            listOf(completed(estimatedNet = 120.0, actualPayout = 130.0))
        )

        val provider = report.providers.single()
        assertEquals(-20.0, provider.medianResidualEgp, 0.0001)
        assertEquals(1, provider.overestimatedCount)
        assertEquals(0, provider.underestimatedCount)
    }

    @Test
    fun excludesCompletedRidesWithoutActualNetOrEstimate() {
        val report = RideHistoryCalibrationEngine.analyze(
            listOf(
                completed(),
                completed(estimatedNet = null),
                completed(other = null)
            )
        )

        assertEquals(1, report.eligibleCompletedComparisons)
        assertEquals(2, report.excludedCompletedRecords)
        assertNull(report.providers.single().suggestedCorrectionEgp)
    }

    @Test
    fun doesNotCreateSuggestedCorrectionBelowMinimumSampleCount() {
        val report = RideHistoryCalibrationEngine.analyze(
            List(4) { completed(estimatedNet = 100.0, actualPayout = 120.0) }
        )

        val provider = report.providers.single()
        assertEquals(CalibrationEvidenceLevel.INSUFFICIENT, provider.evidenceLevel)
        assertNull(provider.suggestedCorrectionEgp)
    }

    @Test
    fun reportsMedianCorrectionButNeverChangesDecisionThresholds() {
        val records = listOf(
            completed(estimatedNet = 100.0, actualPayout = 130.0), // residual 0
            completed(estimatedNet = 100.0, actualPayout = 140.0), // residual +10
            completed(estimatedNet = 100.0, actualPayout = 120.0), // residual -10
            completed(estimatedNet = 100.0, actualPayout = 150.0), // residual +20
            completed(estimatedNet = 100.0, actualPayout = 130.0)  // residual 0
        )
        val report = RideHistoryCalibrationEngine.analyze(records)
        val provider = report.providers.single()

        assertEquals(5, provider.sampleCount)
        assertEquals(0.0, provider.suggestedCorrectionEgp!!, 0.0001)
        assertEquals(CalibrationEvidenceLevel.EARLY_SIGNAL, provider.evidenceLevel)
        assertEquals(5, provider.sampleCount)
    }

    @Test
    fun separatesProviderCalibration() {
        val report = RideHistoryCalibrationEngine.analyze(
            listOf(
                completed(provider = RideLogProvider.UBER, estimatedNet = 100.0, actualPayout = 130.0),
                completed(provider = RideLogProvider.DIDI, estimatedNet = 100.0, actualPayout = 110.0)
            )
        )

        assertEquals(2, report.providers.size)
        assertTrue(report.providers.any { it.provider == RideLogProvider.UBER })
        assertTrue(report.providers.any { it.provider == RideLogProvider.DIDI })
    }

    @Test
    fun ignoresSkippedRidesEvenWhenTheyHaveAnEstimate() {
        val skipped = completed().copy(status = RideLogStatus.SKIPPED)
        val report = RideHistoryCalibrationEngine.analyze(listOf(skipped))

        assertEquals(0, report.eligibleCompletedComparisons)
        assertTrue(report.providers.isEmpty())
    }
}
