package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

/**
 * Read-only statistics over rides the captain logged by hand. PROPOSED thresholds.
 * Every function returns null when the sample is too small instead of guessing.
 */
object RideInsights {
    const val MIN_RIDES = 8
    const val MIN_PER_GROUP = 5
    private const val RUNS = 2_000

    data class Sample(val record: RideHistoryRecord, val netEgp: Double, val minutes: Double) {
        val netPerHour: Double get() = netEgp * 60.0 / minutes
    }

    data class SampleSet(val samples: List<Sample>, val waitKnown: Int)

    data class Spread(val low: Double, val median: Double, val high: Double)

    data class GoalOutlook(val probability: Double, val net: Spread, val rides: Int, val waitKnown: Int)

    data class Review(val netPerHour: Double, val betterThanShare: Double, val others: Int)

    data class GroupComparison(val period: String, val medians: Map<RideLogProvider, Pair<Double, Int>>)

    data class Ranked<K>(val key: K, val medianNetPerHour: Double, val rides: Int)

    data class EstimateError(val medianEgp: Double, val count: Int)

    /** Ride time plus wait. Rides without a recorded wait get the median known wait (zero if none is known). */
    fun samples(history: List<RideHistoryRecord>): SampleSet {
        val completed = history.filter { it.status == RideLogStatus.COMPLETED }
        val waits = completed.mapNotNull { it.waitBeforeRideMinutes }
        val typicalWait = if (waits.isEmpty()) 0.0 else percentile(waits, 0.5)
        val samples = completed.mapNotNull { record ->
            val net = record.actualNetEgpOrNull() ?: return@mapNotNull null
            val duration = record.actualDurationMinutes?.takeIf { it > 0.0 } ?: return@mapNotNull null
            Sample(record, net, duration + (record.waitBeforeRideMinutes ?: typicalWait))
        }
        return SampleSet(samples, samples.count { it.record.waitBeforeRideMinutes != null })
    }

    /** Uncertainty: the middle half of the logged net-per-hour values. */
    fun hourlySpread(set: SampleSet): Spread? {
        if (set.samples.size < MIN_RIDES) return null
        val values = set.samples.map { it.netPerHour }
        return Spread(percentile(values, 0.25), percentile(values, 0.5), percentile(values, 0.75))
    }

    /** Simulation: replays randomly chosen past rides until the hours run out. Seeded, so repeatable. */
    fun simulateGoal(set: SampleSet, targetNetEgp: Double, hours: Double, seed: Long = 1L): GoalOutlook? {
        if (set.samples.size < MIN_RIDES) return null
        if (targetNetEgp <= 0.0 || hours <= 0.0 || hours > 24.0) return null
        val random = Random(seed)
        val totals = List(RUNS) {
            var left = hours * 60.0
            var net = 0.0
            var rides = 0
            while (rides < 200) {
                val next = set.samples[random.nextInt(set.samples.size)]
                if (next.minutes > left) break
                left -= next.minutes
                net += next.netEgp
                rides++
            }
            net
        }
        return GoalOutlook(
            probability = totals.count { it >= targetNetEgp }.toDouble() / RUNS,
            net = Spread(percentile(totals, 0.1), percentile(totals, 0.5), percentile(totals, 0.9)),
            rides = set.samples.size,
            waitKnown = set.waitKnown,
        )
    }

    /** Trip evaluation: where the latest ride sits among the earlier ones. */
    fun reviewLatest(set: SampleSet): Review? {
        val latest = set.samples.maxByOrNull { it.record.recordedAtEpochMillis } ?: return null
        val others = set.samples.filter { it.record.id != latest.record.id }
        if (others.size < MIN_RIDES) return null
        val below = others.count { it.netPerHour < latest.netPerHour }
        return Review(latest.netPerHour, below.toDouble() / others.size, others.size)
    }

    /**
     * Compares apps only inside the same period of day, so a morning/evening mix does not
     * pass as an app difference. Still an association, never proof of cause.
     */
    fun compareProviders(set: SampleSet, zone: ZoneId): List<GroupComparison> =
        set.samples.groupBy { periodOf(it.record.recordedAtEpochMillis, zone) }
            .mapNotNull { (period, inPeriod) ->
                val medians = inPeriod.groupBy { it.record.provider }
                    .filterValues { it.size >= MIN_PER_GROUP }
                    .mapValues { (_, rides) -> percentile(rides.map { it.netPerHour }, 0.5) to rides.size }
                if (medians.size < 2) null else GroupComparison(period, medians)
            }

    /**
     * Strategy: median net per hour of each group that has enough rides, best first. Empty unless
     * at least two groups qualify, because one group alone is nothing to choose between.
     */
    fun <K : Any> rank(set: SampleSet, key: (Sample) -> K?): List<Ranked<K>> {
        val ranked = set.samples.mapNotNull { sample -> key(sample)?.let { it to sample } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size >= MIN_PER_GROUP }
            .map { (group, rides) -> Ranked(group, percentile(rides.map { it.netPerHour }, 0.5), rides.size) }
            .sortedByDescending { it.medianNetPerHour }
        return if (ranked.size < 2) emptyList() else ranked
    }

    /** Monitoring: actual minus estimated net. Negative means estimates run optimistic. */
    fun estimateError(history: List<RideHistoryRecord>): EstimateError? {
        val errors = history.filter { it.status == RideLogStatus.COMPLETED }.mapNotNull {
            val actual = it.actualNetEgpOrNull() ?: return@mapNotNull null
            actual - (it.estimatedNetEgp ?: return@mapNotNull null)
        }
        return if (errors.size < MIN_RIDES) null else EstimateError(percentile(errors, 0.5), errors.size)
    }

    internal fun periodOf(epochMillis: Long, zone: ZoneId): String =
        when (Instant.ofEpochMilli(epochMillis).atZone(zone).hour) {
            in 5..10 -> "الصبح"
            in 11..16 -> "الظهر"
            in 17..22 -> "المسا"
            else -> "آخر الليل"
        }

    internal fun percentile(values: List<Double>, fraction: Double): Double {
        val sorted = values.sorted()
        val position = fraction * (sorted.size - 1)
        val lower = position.toInt()
        val upper = minOf(lower + 1, sorted.size - 1)
        return sorted[lower] + (sorted[upper] - sorted[lower]) * (position - lower)
    }
}
