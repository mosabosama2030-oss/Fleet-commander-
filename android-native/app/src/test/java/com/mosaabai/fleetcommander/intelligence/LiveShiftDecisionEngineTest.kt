package com.mosaabai.fleetcommander.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveShiftDecisionEngineTest {
    private fun known(value: Double, source: EvidenceSource = EvidenceSource.DRIVER_INPUT) =
        NumericEvidence(value, source)

    private fun input(
        baselineNet: Double = 150.0,
        returnKm: Double = 0.0,
        returnMinutes: Double = 0.0,
        waitMinutes: Double = 0.0,
        offerAgeMillis: Long = 10_000L,
        waitEvidence: NumericEvidence? = null,
        policy: LiveShiftPolicy = LiveShiftPolicy(
            minimumNetEgp = 100.0,
            minimumNetPerHourEgp = 100.0,
            minimumNetPerKmEgp = 5.0
        )
    ) = LiveShiftDecisionInput(
        offerCapturedAtEpochMillis = 1_000_000L,
        evaluatedAtEpochMillis = 1_000_000L + offerAgeMillis,
        baselineNetEgp = known(baselineNet, EvidenceSource.LOCAL_ECONOMICS_ENGINE),
        tripDurationMinutes = known(30.0),
        tripDistanceKm = known(15.0),
        returnEmptyDistanceKm = known(returnKm),
        returnEmptyDurationMinutes = known(returnMinutes),
        fuelCostPerKmEgp = known(2.0, EvidenceSource.VEHICLE_PROFILE),
        maintenanceCostPerKmEgp = known(0.5, EvidenceSource.VEHICLE_PROFILE),
        postTripWaitMinutes = waitEvidence ?: known(waitMinutes),
        idleCostPerHourEgp = known(4.0, EvidenceSource.VEHICLE_PROFILE),
        policy = policy
    )

    @Test
    fun acceptsOnlyWhenAllConfiguredTargetsAreMet() {
        val result = LiveShiftDecisionEngine.assess(input())

        assertEquals(LiveShiftRecommendation.ACCEPT, result.recommendation)
        assertEquals(150.0, result.adjustedNetEgp!!, 0.0001)
        assertTrue(result.failedTargets.isEmpty())
    }

    @Test
    fun includesExplicitReturnAndWaitingCostsAndTime() {
        val result = LiveShiftDecisionEngine.assess(
            input(returnKm = 10.0, returnMinutes = 30.0, waitMinutes = 30.0)
        )

        assertEquals(27.0, result.postDropoffCostEgp!!, 0.0001)
        assertEquals(123.0, result.adjustedNetEgp!!, 0.0001)
        assertEquals(90.0, result.effectiveDurationMinutes!!, 0.0001)
        assertEquals(25.0, result.effectiveDistanceKm!!, 0.0001)
    }

    @Test
    fun doesNotTreatUnknownWaitingAsZero() {
        val result = LiveShiftDecisionEngine.assess(
            input(waitEvidence = NumericEvidence(null, EvidenceSource.UNKNOWN))
        )

        assertEquals(LiveShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("postTripWaitMinutes"))
        assertEquals(null, result.adjustedNetEgp)
    }

    @Test
    fun skipsWhenAdjustedNetIsNonPositive() {
        val result = LiveShiftDecisionEngine.assess(input(baselineNet = -5.0))

        assertEquals(LiveShiftRecommendation.SKIP, result.recommendation)
        assertEquals("NON_POSITIVE_ADJUSTED_NET", result.reasonCode)
    }

    @Test
    fun waitsWhenNetIsPositiveButTargetsAreNotMet() {
        val result = LiveShiftDecisionEngine.assess(
            input(
                baselineNet = 20.0,
                policy = LiveShiftPolicy(
                    minimumNetEgp = 100.0,
                    minimumNetPerHourEgp = 100.0,
                    minimumNetPerKmEgp = 5.0
                )
            )
        )

        assertEquals(LiveShiftRecommendation.WAIT, result.recommendation)
        assertNotNull(result.failedTargets)
        assertTrue(result.failedTargets.isNotEmpty())
    }

    @Test
    fun rejectsAnExpiredRideOffer() {
        val result = LiveShiftDecisionEngine.assess(input(offerAgeMillis = 120_001L))

        assertEquals(LiveShiftRecommendation.STALE_OFFER, result.recommendation)
        assertEquals("OFFER_EXPIRED", result.reasonCode)
    }

    @Test
    fun flagsNegativeReturnDistanceAsInvalidRatherThanSilentlyNormalizingIt() {
        val original = input()
        val invalid = original.copy(returnEmptyDistanceKm = known(-1.0))
        val result = LiveShiftDecisionEngine.assess(invalid)

        assertEquals(LiveShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.invalidFields.contains("returnEmptyDistanceKm"))
    }
}
