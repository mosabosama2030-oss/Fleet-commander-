package com.mosaabai.fleetcommander.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sensing family is a direct port of the artifact's first ten algorithms, so
 * these tests pin the ported arithmetic to hand-computed values rather than to
 * whatever the implementation happens to return.
 *
 * Reference series: nets 100, 120, 80, 140 (mean 110) with zones
 * nasr-city, nasr-city, maadi, airport.
 */
class SensingAlgorithmsTest {
    private val now = 1_000_000L

    private fun snapshot(
        nets: List<Double> = listOf(100.0, 120.0, 80.0, 140.0),
        zones: List<String?> = listOf("nasr-city", "nasr-city", "maadi", "airport"),
        idleMinutes: Double? = 10.0,
    ): IntelligenceSnapshot {
        val trips = nets.mapIndexed { index, net ->
            IntelligenceTrip(
                id = "trip-$index",
                recordedAtEpochMillis = now - 60_000L,
                netEgp = net,
                kilometers = 10.0,
                durationMinutes = 30.0,
                zoneId = zones.getOrNull(index),
            )
        }
        return IntelligenceSnapshot(
            nowEpochMillis = now,
            trips = trips,
            lastActivityAtEpochMillis = idleMinutes?.let { now - (it * 60_000L).toLong() },
        )
    }

    private fun signal(id: String, snapshot: IntelligenceSnapshot): AlgorithmSignal {
        val definition = SensingAlgorithms.definitions.first { it.id == id }
        return IntelligenceRegistry.run(definition, snapshot)
    }

    @Test
    fun registersExactlyTenSensingAlgorithms() {
        assertEquals(10, SensingAlgorithms.definitions.size)
        assertTrue(SensingAlgorithms.definitions.all { it.family == IntelligenceFamily.SENSING })
        assertEquals(
            listOf("ema", "sma", "wma", "kalman", "median-filter", "iqr", "zscore", "cusum", "entropy", "freshness"),
            SensingAlgorithms.definitions.map { it.id },
        )
    }

    @Test
    fun exponentialAverageScoresTheCurrentRhythm() {
        val result = signal("ema", snapshot())
        assertEquals(AlgorithmRunStatus.ACTIVE, result.status)
        assertEquals(51.5320, result.score!!, 0.001)
        assertEquals("EMA 112 جنيه", result.valueArabic)
        assertEquals(58.0, result.confidencePercent, 0.001)
        assertEquals(4, result.evidenceCount)
    }

    @Test
    fun simpleAverageOfLastFiveTrips() {
        val result = signal("sma", snapshot())
        assertEquals(50.0, result.score!!, 0.001)
        assertEquals("SMA 110 جنيه", result.valueArabic)
    }

    @Test
    fun weightedAverageFavoursNewestTrips() {
        val result = signal("wma", snapshot())
        assertEquals(52.5455, result.score!!, 0.001)
        assertEquals("WMA 114 جنيه", result.valueArabic)
    }

    @Test
    fun kalmanSmoothsTheRhythmAndAddsConfidenceBonus() {
        val result = signal("kalman", snapshot())
        assertEquals(48.5587, result.score!!, 0.001)
        assertEquals("إيقاع منقّح 108 جنيه/رحلة", result.valueArabic)
        assertEquals(63.0, result.confidencePercent, 0.001)
    }

    @Test
    fun medianResistsOneOutlier() {
        val result = signal("median-filter", snapshot())
        assertEquals(56.3636, result.score!!, 0.001)
        assertEquals("وسيط 120 جنيه", result.valueArabic)
    }

    @Test
    fun interquartileRangeFindsNoOutlierInASteadySeries() {
        val result = signal("iqr", snapshot())
        assertEquals(100.0, result.score!!, 0.001)
        assertEquals("شاذة 0 من 4", result.valueArabic)
    }

    @Test
    fun interquartileRangeCountsARealOutlier() {
        val result = signal("iqr", snapshot(nets = listOf(100.0, 102.0, 98.0, 101.0, 400.0)))
        assertEquals("شاذة 1 من 5", result.valueArabic)
        assertEquals(68.0, result.score!!, 0.001)
    }

    @Test
    fun standardScoreMeasuresTheLastTripAgainstTheMean() {
        val result = signal("zscore", snapshot())
        assertEquals(79.5161, result.score!!, 0.001)
        assertEquals("Z = 1.34", result.valueArabic)
    }

    @Test
    fun standardScoreIsInvalidWithoutVariance() {
        val result = signal("zscore", snapshot(nets = listOf(100.0, 100.0, 100.0)))
        assertEquals(AlgorithmRunStatus.INVALID_INPUT, result.status)
        assertNull(result.score)
    }

    @Test
    fun cusumAccumulatesTheRisingDrift() {
        val result = signal("cusum", snapshot())
        assertEquals(54.9091, result.score!!, 0.001)
        assertEquals("صعود 30 • هبوط 0", result.valueArabic)
    }

    @Test
    fun entropyIsLowerWhenTripsConcentrateInOneZone() {
        val concentrated = signal(
            "entropy",
            snapshot(zones = listOf("nasr-city", "nasr-city", "nasr-city", "nasr-city")),
        )
        val spread = signal("entropy", snapshot())
        assertEquals(100.0, concentrated.score!!, 0.001)
        assertEquals(33.7524, spread.score!!, 0.001)
        assertTrue(concentrated.score!! > spread.score!!)
        assertEquals("إنتروبيا 1.50 بت", spread.valueArabic)
    }

    @Test
    fun entropyNeedsZoneKeys() {
        val result = signal("entropy", snapshot(zones = listOf(null, null, null, null)))
        assertEquals(AlgorithmRunStatus.NEEDS_DATA, result.status)
        assertEquals(listOf("منطقة مسجلة لكل رحلة مكتملة"), result.missingInputs)
    }

    @Test
    fun freshnessDecaysWithIdleMinutes() {
        val fresh = signal("freshness", snapshot(idleMinutes = 10.0))
        val stale = signal("freshness", snapshot(idleMinutes = 45.0))
        assertEquals(84.0, fresh.score!!, 0.001)
        assertEquals(28.0, stale.score!!, 0.001)
        assertEquals("آخر نشاط قبل 10 دقيقة", fresh.valueArabic)
        assertTrue(stale.score!! < fresh.score!!)
    }

    @Test
    fun everyAlgorithmReportsNeedsDataOnAnEmptySnapshot() {
        val empty = IntelligenceSnapshot(nowEpochMillis = now)
        val signals = IntelligenceRegistry.runAll(empty, IntelligenceFamily.SENSING)
        assertEquals(10, signals.size)
        assertTrue(signals.all { it.status == AlgorithmRunStatus.NEEDS_DATA })
        assertTrue(signals.all { it.score == null })
        assertTrue(signals.all { it.missingInputs.isNotEmpty() })
    }

    @Test
    fun twoTripsAreEnoughForKalmanButNotForTheMovingAverages() {
        val two = snapshot(nets = listOf(100.0, 120.0), zones = listOf("nasri", "nasri"))
        assertEquals(AlgorithmRunStatus.ACTIVE, signal("kalman", two).status)
        assertEquals(AlgorithmRunStatus.NEEDS_DATA, signal("ema", two).status)
        assertEquals(listOf("رحلات مكتملة (2/3)"), signal("ema", two).missingInputs)
    }

    @Test
    fun needsDataSignalsCarryTheArabicLabelAndNoScore() {
        val result = signal("ema", IntelligenceSnapshot(nowEpochMillis = now))
        assertEquals(AlgorithmRunStatus.NEEDS_DATA, result.status)
        assertNull(result.score)
        assertEquals(0.0, result.confidencePercent, 0.0)
        assertTrue(result.valueArabic.startsWith("NEEDS_DATA"))
        assertEquals("المتوسط الأسي", result.arabicName)
        assertEquals("EMA", result.englishName)
    }
}
