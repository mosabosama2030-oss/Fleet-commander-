package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptainQuestionRouterTest {
    private fun ride(
        index: Int,
        payout: Double = 100.0,
        provider: RideLogProvider = RideLogProvider.UBER,
        wait: Double? = 10.0,
        estimatedNet: Double? = null,
    ) = RideHistoryRecord(
        id = "ride-$index",
        provider = provider,
        status = RideLogStatus.COMPLETED,
        recordedAtEpochMillis = index * 1_000L,
        estimatedNetEgp = estimatedNet,
        actualDriverPayoutEgp = payout,
        actualTotalDistanceKm = 10.0,
        actualDurationMinutes = 20.0,
        actualFuelCostEgp = 20.0,
        actualMaintenanceCostEgp = 5.0,
        actualOtherCostsEgp = 0.0,
        zoneId = wait?.let { "z" },
        waitBeforeRideMinutes = wait,
    )

    // Each ride: 75 EGP net in 30 minutes = 150 EGP/hour.
    private val rides = List(10) { ride(it) }

    private fun ask(question: String, earlier: List<String> = emptyList(), history: List<RideHistoryRecord> = rides) =
        CaptainQuestionRouter.answer(question, earlier, history, ZoneOffset.UTC)

    @Test fun simulationIsExactWhenEveryRideIsIdentical() {
        val set = RideInsights.samples(rides)
        assertEquals(1.0, RideInsights.simulateGoal(set, 300.0, 2.0)!!.probability, 0.0)
        assertEquals(0.0, RideInsights.simulateGoal(set, 301.0, 2.0)!!.probability, 0.0)
    }

    @Test fun simulationRefusesSmallSample() {
        assertNull(RideInsights.simulateGoal(RideInsights.samples(rides.take(7)), 300.0, 2.0))
        assertTrue(ask("اقدر اوصل 300 في 2 ساعة", history = rides.take(7))!!.contains("وعندك 7"))
    }

    @Test fun parsesArabicDigitsAndDualHours() {
        assertTrue(ask("أقدر أوصل ٣٠٠ في ساعتين؟")!!.contains("100%"))
    }

    @Test fun followUpKeepsEarlierTargetAndHours() {
        val first = "اقدر اعمل 600 في 4 ساعات"
        assertTrue(ask("ولو 3 ساعات", listOf(first))!!.contains("600 ج صافي في 3 ساعة"))
        assertTrue(ask("ولو 900", listOf(first, "ولو 3 ساعات"))!!.contains("900 ج صافي في 3 ساعة"))
    }

    @Test fun followUpWithoutAGoalIsNotHandled() {
        assertNull(ask("ولو 3 ساعات", listOf("ازيك")))
    }

    @Test fun unrelatedQuestionsFallThrough() {
        assertNull(ask("ازاي اغير الزيت؟"))
        assertNull(ask("اعمل ايه في الزحمة"))
    }

    @Test fun reviewRanksTheLatestRide() {
        val answer = ask("قيّم آخر رحلة", history = rides + ride(11, payout = 200.0))!!
        assertTrue(answer.contains("100%"))
    }

    @Test fun providersComparedOnlyWithEnoughRidesEach() {
        assertTrue(ask("افضل تطبيق")!!.contains("مش كفاية"))
        val both = rides + List(5) { ride(20 + it, payout = 150.0, provider = RideLogProvider.DIDI) }
        val answer = ask("أفضل تطبيق", history = both)!!
        assertTrue(answer.indexOf("DIDI") < answer.indexOf("UBER"))
        assertTrue(answer.contains("مش دليل"))
    }

    @Test fun estimateErrorReportsDirection() {
        val history = List(8) { ride(it, estimatedNet = 90.0) }
        assertTrue(ask("دقة التقدير", history = history)!!.contains("أقل من المقدر بوسيط 15"))
    }

    @Test fun missingWaitIsDisclosed() {
        assertTrue(ask("اقدر اوصل 300 في 2 ساعة", history = List(10) { ride(it, wait = null) })!!.contains("مش متسجل"))
    }

    @Test fun notesAreRecalledAndForgotten() {
        val saved = "افتكر ان الزيت عند 90000"
        assertEquals("حفظت: الزيت عند 90000", ask(saved))
        assertEquals("• الزيت عند 90000", ask("فاكر ايه؟", listOf(saved)))
        assertTrue(ask("فاكر ايه", listOf(saved, "انسى ملاحظاتي"))!!.startsWith("مفيش"))
    }

    @Test fun noteContainingAGoalIsSavedNotSimulated() {
        assertTrue(ask("افتكر اني عايز اوصل 500 في 8 ساعات")!!.startsWith("حفظت"))
    }

    @Test fun rankingNeedsTwoGroupsAndOrdersBestFirst() {
        assertTrue(ask("امتى اشتغل؟")!!.startsWith("مش كفاية"))
        val twoZones = List(5) { ride(it).copy(zoneId = "a") } +
            List(5) { ride(it + 5, payout = 200.0).copy(zoneId = "b") }
        assertTrue(ask("أحسن منطقة", history = twoZones)!!.startsWith("b:"))
    }

    @Test fun estimateIsCorrectedByTheMedianError() {
        val estimated = List(8) { ride(it, estimatedNet = 90.0) }
        // Actual net is 75, so estimates run 15 EGP high.
        assertTrue(ask("لو التقدير 80", history = estimated)!!.contains("حوالي 65 ج"))
    }

    @Test fun helpListsTheCommands() {
        assertTrue(ask("تعرف تعمل ايه؟")!!.contains("فاكر ايه"))
    }

    @Test fun followUpDoesNotReadASavedNoteAsAGoal() {
        assertNull(ask("ولو 3 ساعات", listOf("افتكر اني عايز اوصل 500 في 8 ساعات")))
    }

    @Test fun briefingCombinesRateEstimateAndNotesWithoutActing() {
        val estimated = List(8) { ride(it, estimatedNet = 90.0) }
        val reply = ask("ملخص اليوم", listOf("افتكر ان الزيت عند 90000"), estimated)!!
        assertTrue(reply.contains("150 ج صافي"))
        assertTrue(reply.contains("انقص حوالي 15 ج"))
        assertTrue(reply.contains("ملاحظتك: الزيت عند 90000"))
        assertTrue(reply.endsWith("القرار ليك."))
    }

    @Test fun briefingRefusesSmallSample() {
        assertTrue(ask("اعمل ايه النهارده", history = rides.take(3))!!.startsWith("مش كفاية"))
    }
}
