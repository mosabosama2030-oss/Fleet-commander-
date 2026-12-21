package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZoneRecommendationStabilityGateTest {
    private val gate = ZoneRecommendationStabilityGate()
    private val start = 100_000L

    @Test
    fun sameDestinationMustPersistAcrossTwoSeparatedObservations() {
        val first = gate.observe("nasr-city", start)
        assertEquals(ZoneRecommendationStabilityStatus.PENDING, first.status)
        assertNull(first.confirmedZoneId)

        val confirmed = gate.observe("nasr-city", start + 5_000L)
        assertEquals(ZoneRecommendationStabilityStatus.CONFIRMED, confirmed.status)
        assertEquals("nasr-city", confirmed.confirmedZoneId)
    }

    @Test
    fun rapidDuplicateObservationDoesNotSatisfyTheStabilityWindow() {
        gate.observe("nasr-city", start)
        val rapid = gate.observe("nasr-city", start + 1_000L)
        assertEquals(ZoneRecommendationStabilityStatus.PENDING, rapid.status)
        assertNull(rapid.confirmedZoneId)

        val later = gate.observe("nasr-city", start + 5_000L)
        assertEquals("nasr-city", later.confirmedZoneId)
    }

    @Test
    fun changedDestinationImmediatelyWithdrawsPreviousRecommendation() {
        gate.observe("nasr-city", start)
        assertEquals("nasr-city", gate.observe("nasr-city", start + 5_000L).confirmedZoneId)

        val changed = gate.observe("maadi", start + 10_000L)
        assertEquals(ZoneRecommendationStabilityStatus.PENDING, changed.status)
        assertNull(changed.confirmedZoneId)
        assertEquals("maadi", changed.candidateZoneId)
    }

    @Test
    fun missingCandidateResetsGateAndOldCandidateCannotBeReused() {
        gate.observe("nasr-city", start)
        assertEquals(ZoneRecommendationStabilityStatus.NONE, gate.observe(null, start + 2_000L).status)
        assertEquals(
            ZoneRecommendationStabilityStatus.PENDING,
            gate.observe("nasr-city", start + 5_000L).status,
        )
    }

    @Test
    fun longObservationGapRestartsTheStabilityWindow() {
        gate.observe("nasr-city", start)
        val restarted = gate.observe("nasr-city", start + 30_000L)
        assertEquals(ZoneRecommendationStabilityStatus.PENDING, restarted.status)
        assertNull(restarted.confirmedZoneId)
    }

    @Test
    fun invalidClockCannotConfirmRecommendation() {
        gate.observe("nasr-city", start)
        val invalid = gate.observe("nasr-city", start - 1L)
        assertEquals(ZoneRecommendationStabilityStatus.NONE, invalid.status)
        assertNull(invalid.confirmedZoneId)
    }
}
