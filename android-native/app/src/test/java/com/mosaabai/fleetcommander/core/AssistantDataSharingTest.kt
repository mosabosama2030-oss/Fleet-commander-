package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantDataSharingTest {
    private val earnings = "كم دخلت الأسبوع ده؟"
    private val performanceOnly = "أدائي الشهر ده كان عامل ازاي؟"
    private val unrelated = "الرحلة دي تستاهل؟"

    @Test
    fun withoutALiveModelEverythingStaysOnTheDevice() {
        listOf(true, false).forEach { sharing ->
            listOf(earnings, unrelated, "").forEach { prompt ->
                val routing = AssistantDataSharing.decide(prompt, liveModelConfigured = false, rideHistorySharingEnabled = sharing)
                assertEquals(AssistantRoute.LOCAL, routing.route)
                assertFalse(routing.attachRideHistory)
                assertFalse(routing.appendSharingHint)
            }
        }
    }

    @Test
    fun withSharingOffAnEarningsQuestionIsAnsweredLocallyWithAHint() {
        val routing = AssistantDataSharing.decide(earnings, liveModelConfigured = true, rideHistorySharingEnabled = false)

        assertEquals(AssistantRoute.LOCAL, routing.route)
        assertFalse(routing.attachRideHistory)
        assertTrue(routing.appendSharingHint)
    }

    @Test
    fun withSharingOnAnEarningsQuestionGoesToTheModelWithTheHistory() {
        val routing = AssistantDataSharing.decide(earnings, liveModelConfigured = true, rideHistorySharingEnabled = true)

        assertEquals(AssistantRoute.LIVE_MODEL, routing.route)
        assertTrue(routing.attachRideHistory)
        assertFalse(routing.appendSharingHint)
    }

    @Test
    fun aPerformanceQuestionWithSharingOffStillGoesToTheModelButWithoutTheHistory() {
        // "أدائي" asks about performance but is not an earnings word of the local policy.
        assertFalse(AssistantPolicy.isEarningsQuestion(performanceOnly))
        val routing = AssistantDataSharing.decide(performanceOnly, liveModelConfigured = true, rideHistorySharingEnabled = false)

        assertEquals(AssistantRoute.LIVE_MODEL, routing.route)
        assertFalse(routing.attachRideHistory)
    }

    @Test
    fun unrelatedQuestionsNeverCarryTheHistoryEvenWithSharingOn() {
        val routing = AssistantDataSharing.decide(unrelated, liveModelConfigured = true, rideHistorySharingEnabled = true)

        assertEquals(AssistantRoute.LIVE_MODEL, routing.route)
        assertFalse(routing.attachRideHistory)
    }

    @Test
    fun theHintNamesTheSwitchExactlyAsTheSettingsScreenDoes() {
        assertTrue(AssistantDataSharing.SHARING_HINT.contains("إرسال إجماليات رحلاتي للنموذج الحي"))
    }

    @Test
    fun theHistoryCanOnlyLeaveWhenAllThreeConditionsHold() {
        val words = listOf(
            "دخلي", "ربحي", "صافي", "فلوس", "مصروف", "رحلاتي", "أدائي", "شغلي", "الساعة", "الرحلة", "اروح", "income", "profit",
            "الأسبوع", "النهاردة", "كام", "ليه", "إزاي", "اقبل", "learn", "network",
        )
        val random = java.util.Random(20261224L)
        repeat(5_000) { case ->
            val prompt = (0 until 1 + random.nextInt(5)).joinToString(" ") { words[random.nextInt(words.size)] }
            val live = random.nextBoolean()
            val sharing = random.nextBoolean()
            val routing = AssistantDataSharing.decide(prompt, live, sharing)

            if (routing.attachRideHistory) {
                assertTrue("case $case: $prompt", live && sharing && AssistantIntent.needsRideHistory(prompt))
                assertEquals("case $case", AssistantRoute.LIVE_MODEL, routing.route)
            }
            if (!sharing) assertFalse("case $case: sharing off must never attach", routing.attachRideHistory)
            if (!live) assertEquals("case $case", AssistantRoute.LOCAL, routing.route)
            if (routing.route == AssistantRoute.LOCAL && live) {
                assertTrue("case $case: local with a model only for earnings", AssistantPolicy.isEarningsQuestion(prompt))
                assertTrue("case $case", routing.appendSharingHint && !sharing)
            }
        }
    }
}
