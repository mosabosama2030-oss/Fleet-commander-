package com.mosaabai.fleetcommander.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenFailureTextTest {

    @Test
    fun everyMainScreenGetsItsOwnArabicName() {
        assertEquals("شاشة الرحلات", ScreenFailureTexts.screenName("screen:offers"))
        assertEquals("شاشة القيادة", ScreenFailureTexts.screenName("screen:driving"))
        assertEquals("شاشة الشيفت", ScreenFailureTexts.screenName("screen:shift"))
        assertEquals("شاشة الذكاء", ScreenFailureTexts.screenName("screen:intelligence"))
        assertEquals("شاشة القائد", ScreenFailureTexts.screenName("screen:commander"))
        assertEquals("التطبيق", ScreenFailureTexts.screenName("app"))
    }

    @Test
    fun unknownScreenStillGetsReadableArabic() {
        assertEquals(ScreenFailureTexts.UNKNOWN_SCREEN_NAME, ScreenFailureTexts.screenName("screen:whatever"))
        assertEquals(ScreenFailureTexts.UNKNOWN_SCREEN_NAME, ScreenFailureTexts.screenName(""))
    }

    @Test
    fun failureTextSaysWhatHappenedAndOffersRetry() {
        val text = ScreenFailureTexts.forScreen("screen:offers", IllegalStateException("boom"))

        assertEquals("الشاشة دي وقفت", text.title)
        assertTrue(text.body.contains("شاشة الرحلات"))
        assertTrue(text.body.contains("إعادة المحاولة"))
        assertEquals("إعادة المحاولة", text.retryLabel)
        assertEquals("انسخ التقرير", text.copyLabel)
        assertEquals("اتنسخ", text.copiedLabel)
    }

    @Test
    fun technicalLinePointsAtTheRootCause() {
        val outer = IllegalStateException(
            "outer failure",
            IllegalArgumentException("inner failure"),
        )

        val line = ScreenFailureTexts.technicalLine(outer)

        assertTrue(line.contains("java.lang.IllegalArgumentException"))
        assertTrue(line.contains("inner failure"))
        assertFalse(line.contains("outer failure"))
    }

    @Test
    fun technicalLineSurvivesACauseCycle() {
        // Two failures pointing at each other: following `cause` must stop.
        val first = RuntimeException("first")
        val second = RuntimeException("second", first)
        first.initCause(second)

        val root = ScreenFailureTexts.rootCause(first)

        assertTrue(root === first || root === second)
        assertTrue(ScreenFailureTexts.technicalLine(first).contains("java.lang.RuntimeException"))
    }

    @Test
    fun technicalLineFallsBackToTheTypeAndStaysShort() {
        assertEquals(
            "java.lang.IllegalStateException",
            ScreenFailureTexts.technicalLine(IllegalStateException()),
        )
        assertEquals(
            ScreenFailureTexts.MAX_TECHNICAL_CHARS,
            ScreenFailureTexts.technicalLine(IllegalStateException("y".repeat(5_000))).length,
        )
    }
}
