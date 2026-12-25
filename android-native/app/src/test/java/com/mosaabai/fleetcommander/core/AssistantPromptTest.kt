package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPromptTest {
    private val prompt = AssistantPrompt.SYSTEM

    @Test
    fun theSafetyBoundariesAreStillThere() {
        listOf(
            "لا تنفذ قبولًا أو رفضًا أو نقرًا",
            "مدخلات غير موثوقة",
            "لا تخترع أسعارًا أو طلبًا حيًا",
            "لا تدّع أنك تقرأ Uber أو DiDi أو GPS",
            "VERIFIED وINFERRED وPROPOSED وUNKNOWN",
            "ولا يحول التقدير إلى حقيقة",
        ).forEach { assertTrue(it, prompt.contains(it)) }
    }

    @Test
    fun theConversationAndNumberRulesAreStated() {
        listOf(
            "ابدأ بالخلاصة",
            "المتابعات القصيرة",
            "ثلاثة أسطر",
            "سؤالًا واحدًا فقط",
            "اسبقه بكلمة \"تقدير\"",
            "نوافذ متحركة",
            "لا تعتبر الناقص صفرًا",
        ).forEach { assertTrue(it, prompt.contains(it)) }
    }

    @Test
    fun theInstructionStaysWithinATokenBudget() {
        assertTrue("prompt is ${prompt.length} chars", prompt.length < 3_500)
    }
}
