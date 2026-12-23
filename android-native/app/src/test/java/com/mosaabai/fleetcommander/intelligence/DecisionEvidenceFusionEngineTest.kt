package com.mosaabai.fleetcommander.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionEvidenceFusionEngineTest {
    private val now = 1_000_000L

    @Test
    fun completeFreshRequiredEvidenceAllowsDriverReview() {
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = listOf(
                observation(DecisionEvidenceDimension.OFFER, DecisionEvidenceSource.NOTIFICATION_LISTENER),
                observation(DecisionEvidenceDimension.GPS_TELEMETRY, DecisionEvidenceSource.GPS_FOREGROUND_SERVICE),
            ),
            requirements = listOf(
                requirement(DecisionEvidenceDimension.OFFER),
                requirement(DecisionEvidenceDimension.GPS_TELEMETRY),
            ),
        )

        assertEquals(DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW, report.readiness)
        assertEquals(1.0, report.evidenceScore, 0.0)
        assertTrue(report.missingRequiredDimensions.isEmpty())
        assertEquals(0, report.ignoredObservationCount)
    }

    @Test
    fun staleRequiredEvidenceBlocksEvenWhenAggregateScoreCouldBeHigh() {
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = listOf(
                observation(
                    DecisionEvidenceDimension.OFFER,
                    DecisionEvidenceSource.ACCESSIBILITY_READER,
                    observedAt = now - 20_001L,
                ),
                observation(DecisionEvidenceDimension.GPS_TELEMETRY, DecisionEvidenceSource.GPS_FOREGROUND_SERVICE),
            ),
            requirements = listOf(
                requirement(DecisionEvidenceDimension.OFFER, maxAge = 20_000L),
                requirement(DecisionEvidenceDimension.GPS_TELEMETRY),
            ),
        )

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertEquals(DecisionEvidenceDimensionStatus.STALE, report.dimensions[0].status)
        assertEquals(listOf(DecisionEvidenceDimension.OFFER), report.missingRequiredDimensions)
    }

    @Test
    fun futureDatedEvidenceIsRejectedAndBlocksRequiredDimension() {
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = listOf(
                observation(
                    DecisionEvidenceDimension.GPS_TELEMETRY,
                    DecisionEvidenceSource.GPS_FOREGROUND_SERVICE,
                    observedAt = now + 1L,
                ),
            ),
            requirements = listOf(requirement(DecisionEvidenceDimension.GPS_TELEMETRY)),
        )

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertEquals(DecisionEvidenceDimensionStatus.FUTURE, report.dimensions.single().status)
        assertNull(report.dimensions.single().selectedSource)
    }

    @Test
    fun sourceCannotClaimAnUnsupportedEvidenceDimension() {
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = listOf(
                observation(
                    DecisionEvidenceDimension.GPS_TELEMETRY,
                    DecisionEvidenceSource.NOTIFICATION_LISTENER,
                ),
            ),
            requirements = listOf(requirement(DecisionEvidenceDimension.GPS_TELEMETRY)),
        )

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertEquals(DecisionEvidenceDimensionStatus.INVALID, report.dimensions.single().status)
    }

    @Test
    fun duplicateSignalsDoNotMultiplyOneDimensionWeight() {
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = listOf(
                observation(
                    DecisionEvidenceDimension.OFFER,
                    DecisionEvidenceSource.ACCESSIBILITY_READER,
                    observedAt = now - 1_000L,
                    completeness = 0.8,
                ),
                observation(
                    DecisionEvidenceDimension.OFFER,
                    DecisionEvidenceSource.NOTIFICATION_LISTENER,
                    observedAt = now - 2_000L,
                    completeness = 0.5,
                ),
            ),
            requirements = listOf(requirement(DecisionEvidenceDimension.OFFER, maxAge = 10_000L)),
        )

        val dimension = report.dimensions.single()
        assertEquals(DecisionEvidenceSource.ACCESSIBILITY_READER, dimension.selectedSource)
        assertEquals(2, dimension.candidateCount)
        assertEquals(1, report.ignoredObservationCount)
        assertEquals(0.72, dimension.score, 0.000001)
        assertEquals(0.72, report.evidenceScore, 0.000001)
    }

    @Test
    fun sampleMaturityAndCompletenessBothReduceEvidenceScore() {
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = listOf(
                observation(
                    DecisionEvidenceDimension.ZONE_HISTORY,
                    DecisionEvidenceSource.ENCRYPTED_LOCAL_STORE,
                    completeness = 0.8,
                    sampleCount = 2,
                ),
            ),
            requirements = listOf(
                requirement(
                    DecisionEvidenceDimension.ZONE_HISTORY,
                    minimumSamples = 4,
                ),
            ),
            minimumScoreForDriverReview = 0.3,
        )

        assertEquals(0.4, report.evidenceScore, 0.000001)
        assertEquals(DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW, report.readiness)
    }

    @Test
    fun lowAggregateScoreIsLimitedButOptionalMissingEvidenceDoesNotBlock() {
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = listOf(
                observation(
                    DecisionEvidenceDimension.OFFER,
                    DecisionEvidenceSource.DRIVER_INPUT,
                    completeness = 0.5,
                ),
            ),
            requirements = listOf(
                requirement(DecisionEvidenceDimension.OFFER, weight = 1.0),
                requirement(DecisionEvidenceDimension.VEHICLE_PROFILE, weight = 1.0, required = false),
            ),
            minimumScoreForDriverReview = 0.6,
        )

        assertEquals(0.25, report.evidenceScore, 0.000001)
        assertEquals(DecisionEvidenceReadiness.LIMITED_EVIDENCE, report.readiness)
        assertTrue(report.missingRequiredDimensions.isEmpty())
    }

    @Test
    fun invalidObservationValuesAreFailClosed() {
        val invalidCompleteness = DecisionEvidenceObservation(
            dimension = DecisionEvidenceDimension.OFFER,
            source = DecisionEvidenceSource.DRIVER_INPUT,
            observedAtEpochMillis = now,
            completeness = Double.NaN,
            sampleCount = 1,
        )
        val invalidSampleCount = DecisionEvidenceObservation(
            dimension = DecisionEvidenceDimension.OFFER,
            source = DecisionEvidenceSource.NOTIFICATION_LISTENER,
            observedAtEpochMillis = now,
            completeness = 1.0,
            sampleCount = 0,
        )
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = listOf(invalidCompleteness, invalidSampleCount),
            requirements = listOf(requirement(DecisionEvidenceDimension.OFFER)),
        )

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertEquals(DecisionEvidenceDimensionStatus.INVALID, report.dimensions.single().status)
    }

    @Test
    fun absentRequiredEvidenceBlocksAndAbsentOptionalEvidenceDoesNotAppearMissingRequired() {
        val report = DecisionEvidenceFusionEngine.evaluate(
            nowEpochMillis = now,
            observations = emptyList(),
            requirements = listOf(
                requirement(DecisionEvidenceDimension.OFFER),
                requirement(DecisionEvidenceDimension.ROUTE, required = false),
            ),
        )

        assertEquals(DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE, report.readiness)
        assertEquals(listOf(DecisionEvidenceDimension.OFFER), report.missingRequiredDimensions)
        assertEquals(DecisionEvidenceDimensionStatus.MISSING, report.dimensions[1].status)
    }

    @Test
    fun invalidPoliciesAreRejected() {
        assertThrows<IllegalArgumentException> {
            DecisionEvidenceFusionEngine.evaluate(
                nowEpochMillis = now,
                observations = emptyList(),
                requirements = listOf(
                    requirement(DecisionEvidenceDimension.OFFER),
                    requirement(DecisionEvidenceDimension.OFFER),
                ),
            )
        }
        assertThrows<IllegalArgumentException> {
            DecisionEvidenceFusionEngine.evaluate(
                nowEpochMillis = now,
                observations = emptyList(),
                requirements = listOf(requirement(DecisionEvidenceDimension.OFFER, weight = Double.NaN)),
            )
        }
    }

    private fun observation(
        dimension: DecisionEvidenceDimension,
        source: DecisionEvidenceSource,
        observedAt: Long = now,
        completeness: Double = 1.0,
        sampleCount: Int = 1,
    ) = DecisionEvidenceObservation(
        dimension = dimension,
        source = source,
        observedAtEpochMillis = observedAt,
        completeness = completeness,
        sampleCount = sampleCount,
    )

    private fun requirement(
        dimension: DecisionEvidenceDimension,
        maxAge: Long = 20_000L,
        minimumSamples: Int = 1,
        weight: Double = 1.0,
        required: Boolean = true,
    ) = DecisionEvidenceRequirement(
        dimension = dimension,
        maximumAgeMillis = maxAge,
        minimumSamples = minimumSamples,
        weight = weight,
        required = required,
    )

    private inline fun <reified T : Throwable> assertThrows(noinline block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            assertTrue("Expected ${T::class.java.simpleName}, got ${error::class.java.simpleName}", error is T)
            return
        }
        throw AssertionError("Expected ${T::class.java.simpleName}")
    }
}
