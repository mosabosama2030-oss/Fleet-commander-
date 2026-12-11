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
}
