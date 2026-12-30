package com.mosaabai.fleetcommander.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The registry is the only door the UI uses, so its coverage reporting must be exact. */
class IntelligenceRegistryTest {
    private val now = 1_000_000L

    private fun snapshot(nets: List<Double>) = IntelligenceSnapshot(
        nowEpochMillis = now,
        trips = nets.mapIndexed { index, net ->
            IntelligenceTrip(
                id = "trip-$index",
                recordedAtEpochMillis = now - 120_000L,
                netEgp = net,
                kilometers = 12.0,
                zoneId = "nasr-city",
            )
        },
        lastActivityAtEpochMillis = now - 120_000L,
    )

    @Test
    fun registersSevenFamiliesWithTheSensingAndEconomicsLayersSoFar() {
        val coverage = IntelligenceRegistry.coverageByFamily()
        assertEquals(7, coverage.size)
        assertEquals(10, coverage[IntelligenceFamily.SENSING])
        assertEquals(10, coverage[IntelligenceFamily.ECONOMICS])
        assertEquals(0, coverage[IntelligenceFamily.META])
        assertEquals(20, IntelligenceRegistry.definitions.size)
    }

    @Test
    fun runAllReturnsEverySignalWithAFamilyAndAnArabicName() {
        val signals = IntelligenceRegistry.runAll(snapshot(listOf(100.0, 120.0, 90.0)))
        assertEquals(20, signals.size)
        assertTrue(
            signals.all {
                it.family == IntelligenceFamily.SENSING || it.family == IntelligenceFamily.ECONOMICS
            },
        )
        assertTrue(signals.all { it.arabicName.isNotBlank() })
        assertTrue(signals.all { it.explainArabic.isNotBlank() })
        assertTrue(signals.all { it.inputArabic.isNotBlank() })
        assertTrue(signals.count { it.status == AlgorithmRunStatus.ACTIVE } >= 8)
    }

    @Test
    fun filtersByFamily() {
        val snapshot = snapshot(listOf(100.0, 120.0, 90.0))
        assertEquals(10, IntelligenceRegistry.runAll(snapshot, IntelligenceFamily.SENSING).size)
        assertEquals(10, IntelligenceRegistry.runAll(snapshot, IntelligenceFamily.ECONOMICS).size)
        assertEquals(10, IntelligenceRegistry.definitionsOf(IntelligenceFamily.SENSING).size)
    }

    @Test
    fun summarizeReportsActiveNeedsDataAndInvalidCounts() {
        val empty = IntelligenceSnapshot(nowEpochMillis = now)
        val summary = IntelligenceRegistry.summarize(IntelligenceRegistry.runAll(empty))
            .first { it.family == IntelligenceFamily.SENSING }
        assertEquals(0, summary.activeCount)
        assertEquals(10, summary.needsDataCount)
        assertEquals(0, summary.invalidCount)
        assertNull(summary.averageScore)

        val live = IntelligenceRegistry.summarize(
            IntelligenceRegistry.runAll(snapshot(listOf(100.0, 120.0, 90.0))),
        ).first { it.family == IntelligenceFamily.SENSING }
        assertTrue(live.activeCount >= 8)
        assertNotNull(live.averageScore)
        assertTrue(live.averageScore!! in 0.0..100.0)
    }

    @Test
    fun familyScoresExposeTheAverageThatTheMetaLayerWillConsume() {
        val scores = IntelligenceRegistry.familyScores(
            IntelligenceRegistry.runAll(snapshot(listOf(100.0, 120.0, 90.0))),
        )
        assertEquals(2, scores.size)
        assertTrue(scores.containsKey(IntelligenceFamily.SENSING))
        assertTrue(scores.containsKey(IntelligenceFamily.ECONOMICS))
    }

    @Test
    fun everyDefinitionIdIsUnique() {
        val ids = IntelligenceRegistry.definitions.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
