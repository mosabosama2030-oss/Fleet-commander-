package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantIntentTest {
    @Test
    fun earningsAndPerformanceQuestionsNeedRideHistory() {
        listOf(
            "كم دخلت النهاردة؟",
            "ايه صافي ربحي؟",
            "رحلاتي الأسبوع ده كانت عاملة إزاي",
            "مصروف البنزين زاد؟",
            "فلوس الأسبوع",
            "أدائي كويس؟",
            "شغلي الشهر ده",
            "دَخْلي كام",
            "How much income this week",
        ).forEach { assertTrue(it, AssistantIntent.needsRideHistory(it)) }
    }

    @Test
    fun otherQuestionsDoNotLeakEarningsData() {
        listOf(
            "",
            "   ",
            "الساعة كام؟",
            "الرحلة دي تستاهل؟",
            "اروح فين دلوقتي",
            "ازاي اضبط الفلتر",
            "I want to learn about traffic",
            "check my network",
        ).forEach { assertFalse(it, AssistantIntent.needsRideHistory(it)) }
    }

    @Test
    fun normalizationFoldsArabicSpellingVariantsAndDigits() {
        assertEquals("ايراد ١٢٣".let(AssistantIntent::normalize), AssistantIntent.normalize("إِيراد 123"))
        assertEquals("ربحيه", AssistantIntent.normalize("رِبْحِيَّة"))
        assertEquals("1250", AssistantIntent.normalize("١٢٥٠"))
    }
}
