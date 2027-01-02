package com.mosaabai.fleetcommander.notifications

import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.OfferVerdictInputsFactory
import com.mosaabai.fleetcommander.shift.OfferVerdictFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The verdict budget, measured on the parts that run on the CPU.
 *
 * The offer is on screen for five to ten seconds and the bar has to appear
 * inside 300 ms. On the device the budget also carries one encrypted inbox write
 * and the overlay's first layout; those are measured on the handset through
 * [OfferVerdictLatency]. What is measured here is everything that must not grow:
 * reading the screen text, the parser, the verdict and the card.
 */
class OfferVerdictLatencyTest {

    /** One captured screen: the Wasalny 76.20 offer with its noise lines. */
    private val capturedScreen = """
        Wasalny · نقدًا
        76.20 ج.م.
        شامل رسوم الخدمة
        عمولة 8.00%
        4.88
        3 د (240 م)
        10 محمد سلام، العزب، قسم المطرية، محافظة القاهرة، مصر
        13 د (4.6 كم)
        صيدلية د/ هاني و نيس, شارع مالك عزيبة النخل القاهرة
    """.trimIndent()

    private val shiftState = LiveShiftState(
        targetNetEgp = 1_000.0,
        actualNetEgp = 0.0,
        plannedMinutes = 480.0,
        elapsedMinutes = 0.0,
        maximumShiftKilometers = 200.0,
        accountedKilometers = 0.0,
        rentPerShiftEgp = 500.0,
        blendedFuelCostEgpPerKm = 1.5,
        maintenanceCostEgpPerKm = 0.0,
        targetNetPerKmEgp = 5.0,
        minuteOfDay = 600,
    )

    /** Everything the verdict path does between the screen text and the card. */
    private fun purePipelineMillis(): Double {
        val startNanos = System.nanoTime()
        val offers = RideOfferParser.parseAll(
            provider = RideProvider.DIDI,
            sourcePackage = RideProvider.DIDI.packageName,
            title = null,
            body = capturedScreen,
            receivedAtEpochMillis = 1_000L,
            stableId = "screen",
            screenContext = true,
        )
        val offer = offers.first()
        val context = shiftState.toVerdictContext(OfferVerdictInputsFactory.serviceClassOf(offer.system))
        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        OfferVerdictFormatter.format(verdict, offerId = offer.id)
        return (System.nanoTime() - startNanos) / 1_000_000.0
    }

    @Test
    fun theCpuPathLeavesTheBudgetToTheDiskWriteAndTheBar() {
        repeat(20) { purePipelineMillis() }
        val samples = (0 until 200).map { purePipelineMillis() }.sorted()
        val p50 = samples[samples.size / 2]
        val p95 = samples[(samples.size * 95) / 100]
        println("pure verdict path: p50=${"%.2f".format(p50)}ms p95=${"%.2f".format(p95)}ms")

        // Generous against a shared CI runner; the device budget is 300 ms in total,
        // and this is the share the CPU may take.
        assertTrue("p95 was ${p95}ms", p95 <= 50.0)
    }

    @Test
    fun aCachedShiftStateCostsNothingToFoldIntoAContext() {
        repeat(20) { shiftState.toVerdictContext("Wasalny") }
        val startNanos = System.nanoTime()
        repeat(1_000) { shiftState.toVerdictContext("Wasalny") }
        val perCallMicros = (System.nanoTime() - startNanos) / 1_000.0 / 1_000.0
        println("cached state → context: ${"%.1f".format(perCallMicros)}µs per call")

        assertTrue("took ${perCallMicros}µs", perCallMicros <= 500.0)
    }

    @Test
    fun theRecorderAttributesEveryStageToItsOwnGap() {
        val recorder = OfferVerdictLatencyRecorder()
        recorder.record(
            offerId = "screen-a",
            arrivalMillis = 1_000L,
            marks = mapOf(
                OfferVerdictStage.TREE_READ to 1_020L,
                OfferVerdictStage.PARSED to 1_025L,
            ),
        )
        recorder.mark("screen-a", OfferVerdictStage.QUEUED, 1_026L)
        recorder.mark("screen-a", OfferVerdictStage.PERSISTED, 1_046L)
        recorder.mark("screen-a", OfferVerdictStage.VERDICT_READY, 1_052L)
        recorder.mark("screen-a", OfferVerdictStage.BAR_SHOWN, 1_074L)

        val snapshot = recorder.snapshot()
        val stages = snapshot.stages.associateBy { it.stage }

        assertEquals(20.0, stages.getValue(OfferVerdictStage.TREE_READ).p50Millis, 0.001)
        assertEquals(5.0, stages.getValue(OfferVerdictStage.PARSED).p50Millis, 0.001)
        assertEquals(20.0, stages.getValue(OfferVerdictStage.PERSISTED).p50Millis, 0.001)
        assertEquals(6.0, stages.getValue(OfferVerdictStage.VERDICT_READY).p50Millis, 0.001)
        assertEquals(22.0, stages.getValue(OfferVerdictStage.BAR_SHOWN).p50Millis, 0.001)
        assertEquals(74.0, snapshot.totalP50Millis, 0.001)
        assertEquals(0, snapshot.overBudgetCount)
        assertFalse(snapshot.report().isBlank())
    }

    @Test
    fun anOfferThatNeverReachedTheBarDoesNotCountAsATotal() {
        val recorder = OfferVerdictLatencyRecorder()
        recorder.record("screen-a", 1_000L, mapOf(OfferVerdictStage.PARSED to 1_010L))
        recorder.start("screen-b", 2_000L)
        recorder.mark("screen-b", OfferVerdictStage.VERDICT_READY, 2_050L)
        recorder.mark("screen-b", OfferVerdictStage.BAR_SHOWN, 2_400L)

        val snapshot = recorder.snapshot()
        assertEquals(2, snapshot.offers)
        assertEquals(400.0, snapshot.totalP50Millis, 0.001)
        assertEquals(1, snapshot.overBudgetCount)
    }

    @Test
    fun theRingStaysBounded() {
        val recorder = OfferVerdictLatencyRecorder(maxSamples = 2)
        repeat(5) { index -> recorder.start("offer-$index", 1_000L + index) }

        assertEquals(2, recorder.snapshot().offers)
    }
}
