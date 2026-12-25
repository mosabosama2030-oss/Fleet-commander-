package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPolicyTest {
    @Test
    fun financialQuestionsDoNotInventValues() {
        val reply = AssistantPolicy.reply("كم دخلت النهاردة؟")
        assertTrue(reply.contains("غير متصلة"))
        assertTrue(reply.contains("مش هخمن"))
        assertFalse(Regex("\\d").containsMatchIn(reply))
    }

    @Test
    fun rideCommandsAreNotExecuted() {
        val reply = AssistantPolicy.reply("اقبل الرحلة دي")
        assertTrue(reply.contains("غير مفعّل"))
        assertTrue(reply.contains("لم أضغط"))
    }

    @Test
    fun liveDemandIsNotClaimed() {
        val reply = AssistantPolicy.reply("أروح منطقة فيها طلب؟")
        assertTrue(reply.contains("مفيش مصدر طلب"))
    }

    @Test
    fun blankInputPromptsForQuestion() {
        assertTrue(AssistantPolicy.reply("  ").contains("اكتب سؤالك"))
    }

    private val now = 20L * 86_400_000L
    private val completed = RideHistoryRecord(
        id = "r1",
        provider = RideLogProvider.UBER,
        status = RideLogStatus.COMPLETED,
        recordedAtEpochMillis = now - 60_000L,
        actualDriverPayoutEgp = 200.0,
        actualFuelCostEgp = 30.0,
        actualMaintenanceCostEgp = 20.0,
        actualOtherCostsEgp = 10.0,
        actualDurationMinutes = 60.0,
        actualTotalDistanceKm = 25.0,
    )

    @Test
    fun earningsAreAnsweredFromTheLocalLedgerWhenItIsSupplied() {
        val reply = AssistantPolicy.reply("كم دخلت النهاردة؟", listOf(completed), now)

        assertTrue(reply, reply.contains("140.00 جنيه"))
        assertTrue(reply.contains("الدفع الفعلي"))
        assertFalse(reply.contains("غير متصلة"))
    }

    @Test
    fun anEmptyLedgerIsReportedHonestlyInsteadOfAsZeroIncome() {
        val reply = AssistantPolicy.reply("كم دخلت النهاردة؟", emptyList(), now)

        assertTrue(reply.contains("مفيش رحلات مكتملة"))
        assertFalse(Regex("\\d").containsMatchIn(reply))
    }

    @Test
    fun skippedRidesAreNotCountedAsIncome() {
        val reply = AssistantPolicy.reply("صافي ربحي؟", listOf(completed.copy(status = RideLogStatus.SKIPPED)), now)

        assertTrue(reply.contains("مفيش رحلات مكتملة"))
    }

    @Test
    fun commandsAreStillRefusedEvenWithALedger() {
        val reply = AssistantPolicy.reply("اقبل الرحلة دي", listOf(completed), now)

        assertTrue(reply.contains("غير مفعّل"))
    }

    @Test
    fun theEarningsQuestionTestMatchesWhatReplyTreatsAsEarnings() {
        listOf("كم دخلت؟", "صافي ربحي", "فلوس الأسبوع", "مصروف البنزين", "أجرة الرحلة").forEach {
            assertTrue(it, AssistantPolicy.isEarningsQuestion(it))
        }
        listOf("الساعة كام", "اروح فين", "").forEach {
            assertFalse(it, AssistantPolicy.isEarningsQuestion(it))
        }
    }
}
