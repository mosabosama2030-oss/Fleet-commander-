package com.mosaabai.fleetcommander.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the ported statistics to hand-computed values. */
class IntelligenceMathTest {
    @Test
    fun meanAndDeviationMatchThePortedFormulas() {
        val values = listOf(100.0, 120.0, 80.0, 140.0)
        assertEquals(110.0, IntelligenceMath.mean(values), 1e-9)
        assertEquals(22.3606797, IntelligenceMath.standardDeviation(values), 1e-6)
        assertEquals(0.0, IntelligenceMath.mean(emptyList()), 0.0)
        assertEquals(0.0, IntelligenceMath.standardDeviation(emptyList()), 0.0)
    }

    @Test
    fun medianUsesTheLowerMiddleIndexLikeTheArtifact() {
        assertEquals(120.0, IntelligenceMath.median(listOf(100.0, 120.0, 80.0, 140.0)), 0.0)
        assertEquals(120.0, IntelligenceMath.median(listOf(100.0, 120.0)), 0.0)
        assertEquals(0.0, IntelligenceMath.median(emptyList()), 0.0)
    }

    @Test
    fun quantileIsIndexBasedAndClamped() {
        val values = listOf(100.0, 120.0, 80.0, 140.0)
        assertEquals(100.0, IntelligenceMath.quantile(values, 0.25), 0.0)
        assertEquals(140.0, IntelligenceMath.quantile(values, 0.75), 0.0)
        assertEquals(140.0, IntelligenceMath.quantile(values, 1.0), 0.0)
        assertEquals(80.0, IntelligenceMath.quantile(values, 0.0), 0.0)
    }

    @Test
    fun exponentialMovingAverageStartsAtTheFirstValue() {
        assertEquals(112.4075, IntelligenceMath.exponentialMovingAverage(listOf(100.0, 120.0, 80.0, 140.0)), 1e-4)
        assertEquals(42.0, IntelligenceMath.exponentialMovingAverage(listOf(42.0)), 0.0)
        assertEquals(0.0, IntelligenceMath.exponentialMovingAverage(emptyList()), 0.0)
    }

    @Test
    fun clampKeepsScoresInsideTheZeroToHundredRange() {
        assertEquals(0.0, IntelligenceMath.clampScore(-15.0), 0.0)
        assertEquals(100.0, IntelligenceMath.clampScore(180.0), 0.0)
        assertEquals(0.0, IntelligenceMath.clampScore(Double.NaN), 0.0)
        assertEquals(0.0, IntelligenceMath.clampScore(Double.POSITIVE_INFINITY), 0.0)
        assertEquals(42.5, IntelligenceMath.clampScore(42.5), 0.0)
    }

    @Test
    fun ratioScoreIsNeutralAtTheBaseline() {
        assertEquals(50.0, IntelligenceMath.ratioScore(110.0, 110.0), 1e-9)
        assertEquals(100.0, IntelligenceMath.ratioScore(220.0, 110.0), 1e-9)
        assertEquals(50.0, IntelligenceMath.ratioScore(5.0, 0.0), 1e-9)
    }

    @Test
    fun confidenceGrowsWithConfirmedTripsAndStopsAtEightyFive() {
        assertEquals(37.0, IntelligenceMath.confidencePercent(1), 1e-9)
        assertEquals(58.0, IntelligenceMath.confidencePercent(4), 1e-9)
        assertEquals(85.0, IntelligenceMath.confidencePercent(50), 1e-9)
        assertEquals(90.0, IntelligenceMath.confidencePercent(50, bonus = 5.0), 1e-9)
    }

    @Test
    fun pearsonAndLinearFitUseThePortedDefinitions() {
        val x = listOf(10.0, 20.0, 30.0)
        val y = listOf(100.0, 200.0, 300.0)
        assertEquals(1.0, IntelligenceMath.pearson(x, y), 1e-9)
        val fit = IntelligenceMath.linearFit(x, y)
        assertEquals(10.0, fit.slope, 1e-9)
        assertEquals(0.0, fit.intercept, 1e-9)
        assertEquals(0.0, IntelligenceMath.pearson(listOf(1.0, 1.0), listOf(2.0, 3.0)), 1e-9)
    }

    @Test
    fun logTwoOfOneIsZeroAndOfFourIsTwo() {
        assertEquals(0.0, IntelligenceMath.log2(1.0), 1e-12)
        assertEquals(2.0, IntelligenceMath.log2(4.0), 1e-12)
        assertEquals(0.0, IntelligenceMath.log2(0.0), 0.0)
    }

    @Test
    fun formatUsesLatinDigitsAndHandlesNonFinite() {
        assertEquals("112", IntelligenceMath.format(112.4075, 0))
        assertEquals("1.34", IntelligenceMath.format(1.3416, 2))
        assertEquals("—", IntelligenceMath.format(Double.NaN, 1))
        assertTrue(IntelligenceMath.nearlyEqual(0.1 + 0.2, 0.3))
    }
}
