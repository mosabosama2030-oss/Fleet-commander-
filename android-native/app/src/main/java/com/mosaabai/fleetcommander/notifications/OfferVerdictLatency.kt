package com.mosaabai.fleetcommander.notifications

/**
 * Where an offer spends its time between appearing on the ride app's screen and
 * the verdict bar being drawn.
 *
 * The offer lives five to ten seconds, so the whole path has one budget: a
 * verdict under 300 ms. Recording each stage separately is what makes the
 * bottleneck a number instead of a guess.
 *
 * Times are wall-clock milliseconds, because the offer's own timestamp
 * ([RideOfferEvent.receivedAtEpochMillis]) is wall-clock too, and the stages run
 * in different processes' threads.
 */
enum class OfferVerdictStage {
    /** The offer's first sighting: the accessibility event or the notification. */
    ARRIVAL,

    /** The screen text snapshot is in hand. */
    TREE_READ,

    /** The parser returned an offer. */
    PARSED,

    /** The parsed offer is queued for the persistence path. */
    QUEUED,

    /** The durable inbox write finished and the offer is on the live bus. */
    PERSISTED,

    /** The verdict and its card are built. */
    VERDICT_READY,

    /** The bar is on screen. */
    BAR_SHOWN,
}

data class StageLatency(
    val stage: OfferVerdictStage,
    val samples: Int,
    val p50Millis: Double,
    val p95Millis: Double,
    val maxMillis: Double,
)

data class OfferVerdictLatencySnapshot(
    val offers: Int,
    val stages: List<StageLatency>,
    val totalP50Millis: Double,
    val totalP95Millis: Double,
    val totalMaxMillis: Double,
    val overBudgetCount: Int,
) {
    fun report(budgetMillis: Double = OFFER_VERDICT_BUDGET_MILLIS): String = buildString {
        append("عروض مقاسة: ").append(offers)
        append(" · فوق الميزانية (").append(budgetMillis.toInt()).append(" مللي): ").append(overBudgetCount)
        append('\n')
        append("المجموع: p50 ").append(format(totalP50Millis))
        append(" · p95 ").append(format(totalP95Millis))
        append(" · أقصى ").append(format(totalMaxMillis))
        for (stage in stages) {
            append('\n').append(stage.stage.name)
            append(": p50 ").append(format(stage.p50Millis))
            append(" · p95 ").append(format(stage.p95Millis))
            append(" · أقصى ").append(format(stage.maxMillis))
            append(" (").append(stage.samples).append(')')
        }
    }

    private fun format(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)
}

const val OFFER_VERDICT_BUDGET_MILLIS: Double = 300.0

/**
 * A bounded, thread-safe ring of stage marks. Bounded because this runs inside a
 * driver-facing service and must never grow with the shift.
 */
class OfferVerdictLatencyRecorder(
    private val maxSamples: Int = DEFAULT_MAX_SAMPLES,
) {
    private val samples = object : LinkedHashMap<String, MutableMap<OfferVerdictStage, Long>>() {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, MutableMap<OfferVerdictStage, Long>>?,
        ): Boolean = size > maxSamples
    }

    @Synchronized
    fun start(offerId: String, atMillis: Long = System.currentTimeMillis()) {
        samples[offerId] = mutableMapOf(OfferVerdictStage.ARRIVAL to atMillis)
    }

    /**
     * Records a whole prefix at once, for a path that learns the offer id only
     * after it has already read the screen.
     */
    @Synchronized
    fun record(
        offerId: String,
        arrivalMillis: Long,
        marks: Map<OfferVerdictStage, Long>,
    ) {
        val sample = mutableMapOf(OfferVerdictStage.ARRIVAL to arrivalMillis)
        marks.forEach { (stage, at) -> sample[stage] = at }
        samples[offerId] = sample
    }

    @Synchronized
    fun mark(offerId: String, stage: OfferVerdictStage, atMillis: Long = System.currentTimeMillis()) {
        val sample = samples[offerId] ?: return
        sample[stage] = atMillis
    }

    /** Ends a sample that will never finish, so a cancelled offer does not skew the ring. */
    @Synchronized
    fun discard(offerId: String) {
        samples.remove(offerId)
    }

    @Synchronized
    fun reset() {
        samples.clear()
    }

    @Synchronized
    fun snapshot(): OfferVerdictLatencySnapshot {
        val perStage = mutableMapOf<OfferVerdictStage, MutableList<Double>>()
        val totals = mutableListOf<Double>()
        var overBudget = 0

        for (sample in samples.values) {
            val arrival = sample[OfferVerdictStage.ARRIVAL] ?: continue
            val ordered = STAGE_ORDER.filter { sample.containsKey(it) }
            for (index in 1 until ordered.size) {
                val from = sample.getValue(ordered[index - 1])
                val to = sample.getValue(ordered[index])
                val delta = (to - from).toDouble()
                if (delta < 0.0) continue
                perStage.getOrPut(ordered[index]) { mutableListOf() }.add(delta)
            }
            // Only an offer that reached the bar has an end-to-end time; the
            // prefix-only samples still contribute their stage deltas.
            if (!sample.containsKey(OfferVerdictStage.BAR_SHOWN)) continue
            val total = (sample.getValue(OfferVerdictStage.BAR_SHOWN) - arrival).toDouble()
            if (total < 0.0) continue
            totals.add(total)
            if (total > OFFER_VERDICT_BUDGET_MILLIS) overBudget += 1
        }

        val stages = STAGE_ORDER.mapNotNull { stage ->
            val values = perStage[stage]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            StageLatency(
                stage = stage,
                samples = values.size,
                p50Millis = percentile(values, 50.0),
                p95Millis = percentile(values, 95.0),
                maxMillis = values.max(),
            )
        }
        return OfferVerdictLatencySnapshot(
            offers = samples.size,
            stages = stages,
            totalP50Millis = percentile(totals, 50.0),
            totalP95Millis = percentile(totals, 95.0),
            totalMaxMillis = totals.maxOrNull() ?: 0.0,
            overBudgetCount = overBudget,
        )
    }

    private fun percentile(values: List<Double>, percentile: Double): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val rank = kotlin.math.ceil(percentile / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    companion object {
        const val DEFAULT_MAX_SAMPLES = 64

        /** Stage order on the critical path; deltas are measured between neighbours. */
        val STAGE_ORDER = listOf(
            OfferVerdictStage.ARRIVAL,
            OfferVerdictStage.TREE_READ,
            OfferVerdictStage.PARSED,
            OfferVerdictStage.QUEUED,
            OfferVerdictStage.PERSISTED,
            OfferVerdictStage.VERDICT_READY,
            OfferVerdictStage.BAR_SHOWN,
        )
    }
}

/**
 * The one recorder the offer services share, so the screen path, the
 * persistence path and the verdict path all write into the same picture.
 */
object OfferVerdictLatency {
    val recorder = OfferVerdictLatencyRecorder()

    fun start(offerId: String, atMillis: Long = System.currentTimeMillis()) =
        recorder.start(offerId, atMillis)

    fun record(offerId: String, arrivalMillis: Long, marks: Map<OfferVerdictStage, Long>) =
        recorder.record(offerId, arrivalMillis, marks)

    fun mark(offerId: String, stage: OfferVerdictStage) = recorder.mark(offerId, stage)

    fun discard(offerId: String) = recorder.discard(offerId)

    fun snapshot(): OfferVerdictLatencySnapshot = recorder.snapshot()
}
