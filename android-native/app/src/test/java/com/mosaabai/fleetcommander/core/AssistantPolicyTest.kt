package com.mosaabai.fleetcommander.core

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

    @Test
    fun shiftGuidanceStaysLocalAndNonNumeric() {
        val reply = AssistantPolicy.reply("إزاي أفتح الشيفت؟")
        assertTrue(reply.contains("الشيفت"))
        assertFalse(Regex("\\d").containsMatchIn(reply))
    }

    @Test
    fun offerQuestionsDoNotClaimAcceptance() {
        val reply = AssistantPolicy.reply("في عرض كويس؟")
        assertTrue(reply.contains("العروض") || reply.contains("موافقتك"))
        assertFalse(reply.contains("هقبل"))
    }

    @Test
    fun modelSetupExplainsFreeTierPath() {
        val reply = AssistantPolicy.reply("فعّل Gemini")
        assertTrue(reply.contains("Free") || reply.contains("المجانية") || reply.contains("مفتاح"))
    }

    @Test
    fun privacyMentionsCurrentPromptOnly() {
        val reply = AssistantPolicy.reply("بتبعت بياناتي للمزود؟")
        assertTrue(reply.contains("السؤال الحالي") || reply.contains("مشفرة"))
    }

    @Test
    fun helpListsBoundariesWithoutDigits() {
        val reply = AssistantPolicy.reply("مساعدة")
        assertTrue(reply.contains("لا أقرأ") || reply.contains("لا أنفّذ") || reply.contains("حدود"))
        assertFalse(Regex("\\d").containsMatchIn(reply))
    }
}
