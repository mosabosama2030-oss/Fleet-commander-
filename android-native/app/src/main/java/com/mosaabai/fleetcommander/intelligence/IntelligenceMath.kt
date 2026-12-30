package com.mosaabai.fleetcommander.intelligence

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Deterministic statistics used by every family of the kernel.
 *
 * These are direct ports of the helper functions in the driver's React artifact
 * (mean, population standard deviation, median, quantile, EMA with alpha 0.35,
 * sigmoid, Pearson correlation, least-squares fit, sample-size confidence, and the
 * ratio score that places a value against its own baseline). Keeping one copy here
 * means an algorithm added in a later layer cannot drift from the numbers the
 * artifact already showed the driver.
 */
object IntelligenceMath {
    const val EMA_ALPHA = 0.35
    const val MIN_SCORE = 0.0
    const val MAX_SCORE = 100.0

    fun clampScore(value: Double): Double =
        if (!value.isFinite()) MIN_SCORE else value.coerceIn(MIN_SCORE, MAX_SCORE)

    fun mean(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        var total = 0.0
        values.forEach { total += it }
        return total / values.size
    }

    fun standardDeviation(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val average = mean(values)
        var squares = 0.0
        values.forEach { squares += (it - average) * (it - average) }
        return sqrt(squares / values.size)
    }

    fun sorted(values: List<Double>): List<Double> = values.sorted()

    /** Artifact index rule: sorted[floor(size / 2)], which is the upper middle for even counts. */
    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val ordered = sorted(values)
        return ordered[floor(ordered.size / 2.0).toInt().coerceIn(0, ordered.size - 1)]
    }

    /** Index-based quantile: sorted[floor(fraction * size)], clamped to the last element. */
    fun quantile(values: List<Double>, fraction: Double): Double {
        if (values.isEmpty()) return 0.0
        val ordered = sorted(values)
        val index = floor(fraction * ordered.size).toInt().coerceIn(0, ordered.size - 1)
        return ordered[index]
    }

    fun exponentialMovingAverage(values: List<Double>, alpha: Double = EMA_ALPHA): Double {
        if (values.isEmpty()) return 0.0
        require(alpha > 0.0 && alpha <= 1.0) { "EMA alpha must be in (0, 1]" }
        var accumulated = values.first()
        for (index in 1 until values.size) {
            accumulated += alpha * (values[index] - accumulated)
        }
        return accumulated
    }

    fun sigmoid(value: Double): Double = 1.0 / (1.0 + exp(-value))

    fun log2(value: Double): Double = if (value <= 0.0) 0.0 else ln(value) / ln(2.0)

    fun pearson(left: List<Double>, right: List<Double>): Double {
        require(left.size == right.size) { "Pearson inputs must be the same length" }
        if (left.isEmpty()) return 0.0
        val leftMean = mean(left)
        val rightMean = mean(right)
        var covariance = 0.0
        var leftSquares = 0.0
        var rightSquares = 0.0
        for (index in left.indices) {
            val leftDelta = left[index] - leftMean
            val rightDelta = right[index] - rightMean
            covariance += leftDelta * rightDelta
            leftSquares += leftDelta * leftDelta
            rightSquares += rightDelta * rightDelta
        }
        val denominator = sqrt(leftSquares * rightSquares)
        return if (denominator == 0.0) 0.0 else covariance / denominator
    }

    data class LinearFit(val slope: Double, val intercept: Double)

    fun linearFit(x: List<Double>, y: List<Double>): LinearFit {
        require(x.size == y.size) { "Linear fit inputs must be the same length" }
        if (x.isEmpty()) return LinearFit(0.0, 0.0)
        val xMean = mean(x)
        val yMean = mean(y)
        var spread = 0.0
        var covariance = 0.0
        for (index in x.indices) {
            val delta = x[index] - xMean
            spread += delta * delta
            covariance += delta * (y[index] - yMean)
        }
        val slope = if (spread == 0.0) 0.0 else covariance / spread
        return LinearFit(slope = slope, intercept = yMean - slope * xMean)
    }

    /**
     * Sample-size confidence, identical to the artifact: 30 percent floor, plus seven
     * points per confirmed trip up to 55, plus an optional algorithm-specific bonus.
     * It is a data-volume label, not a probability that the number is right.
     */
    fun confidencePercent(tripCount: Int, bonus: Double = 0.0): Double =
        clampScore(30.0 + minOf(55.0, tripCount * 7.0) + bonus)

    /** Places a value against its own baseline: 50 is neutral, 70 points per 100 percent. */
    fun ratioScore(value: Double, baseline: Double): Double =
        if (baseline == 0.0) clampScore(50.0) else clampScore(50.0 + (value / baseline - 1.0) * 70.0)

    fun format(value: Double, decimals: Int = 0): String {
        if (!value.isFinite()) return "—"
        val pattern = if (decimals <= 0) "%.0f" else "%." + decimals + "f"
        return String.format(Locale.US, pattern, value)
    }

    fun nearlyEqual(left: Double, right: Double, tolerance: Double = 1e-9): Boolean =
        abs(left - right) <= tolerance
}
