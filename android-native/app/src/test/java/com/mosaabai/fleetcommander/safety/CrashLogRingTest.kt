package com.mosaabai.fleetcommander.safety

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogRingTest {

    private val cairo: TimeZone = TimeZone.getTimeZone("Africa/Cairo")

    private fun entry(index: Long): CrashLogEntry = CrashLogEntry(
        atEpochMillis = index,
        screen = "screen:offers",
        exceptionType = "java.lang.IllegalStateException",
        detail = "java.lang.IllegalStateException: boom $index",
    )

    @Test
    fun keepsOnlyTheLastFiftyFailures() {
        val ring = CrashLogRing()
        for (index in 1L..60L) ring.add(entry(index))

        assertEquals(50, ring.size())
        assertEquals(11L, ring.entriesOldestFirst().first().atEpochMillis)
        assertEquals(60L, ring.entriesOldestFirst().last().atEpochMillis)
    }

    @Test
    fun newestEntryComesFirst() {
        val ring = CrashLogRing()
        ring.add(entry(1L))
        ring.add(entry(2L))

        assertEquals(2L, ring.entriesNewestFirst().first().atEpochMillis)
        assertEquals(1L, ring.entriesNewestFirst().last().atEpochMillis)
    }

    @Test
    fun encodedTextSurvivesNewlinesPipesAndArabic() {
        val original = CrashLogEntry(
            atEpochMillis = 1_767_328_800_000L,
            screen = "screen:driving",
            exceptionType = "java.lang.RuntimeException",
            detail = "java.lang.RuntimeException: حصل خطأ | سطر جديد\n  at com.example.A.b(A.kt:12)",
        )
        val ring = CrashLogRing()
        ring.add(original)

        val decoded = CrashLogRing.decode(ring.encode())

        assertEquals(listOf(original), decoded.entriesOldestFirst())
        assertEquals(1, ring.encode().lines().size)
    }

    @Test
    fun malformedLinesAreSkippedInsteadOfThrowing() {
        val text = listOf(
            "",
            "garbage",
            "FCERR1|not-a-number|Zm9v|YmFy|YmF6",
            CrashLogRing.encodeEntry(entry(7L)),
        ).joinToString(separator = "\n")

        val parsed = CrashLogRing.parseEntries(text)

        assertEquals(1, parsed.size)
        assertEquals(7L, parsed.single().atEpochMillis)
        assertNull(CrashLogRing.decodeEntry("FCERR1|1|Zm9v"))
    }

    @Test
    fun headlineCarriesTimeScreenAndType() {
        val headline = CrashLogEntry(
            atEpochMillis = 0L,
            screen = "screen:offers",
            exceptionType = "java.lang.IllegalStateException",
            detail = "boom",
        ).headline(cairo)

        assertEquals(
            "1970-01-01 02:00:00 | screen=screen:offers | java.lang.IllegalStateException",
            headline,
        )
    }

    @Test
    fun reportListsNewestFirstWithHeader() {
        val report = CrashLogReport.build(
            entriesNewestFirst = listOf(entry(20L), entry(10L)),
            header = listOf("أندرويد: 12 (SDK 31)"),
            timeZone = cairo,
            nowEpochMillis = 0L,
        )

        assertTrue(report.contains("تقرير الأخطاء"))
        assertTrue(report.contains("أندرويد: 12 (SDK 31)"))
        assertTrue(report.contains("عدد الأخطاء المحفوظة: 2"))
        assertTrue(report.contains("--- 1 ---"))
        assertTrue(report.contains("boom 20"))
        assertTrue(report.indexOf("boom 20") < report.indexOf("boom 10"))
    }

    @Test
    fun emptyReportSaysNothingWasRecorded() {
        val report = CrashLogReport.build(
            entriesNewestFirst = emptyList(),
            header = emptyList(),
            timeZone = cairo,
            nowEpochMillis = 0L,
        )

        assertTrue(report.contains(CrashLogReport.EMPTY_REPORT))
        assertFalse(report.contains("--- 1 ---"))
    }

    @Test
    fun detailIsCappedSoTheFileStaysSmall() {
        val recorded = CrashLogEntry.from(
            throwable = IllegalStateException("x".repeat(5_000)),
            screen = "screen:shift",
            atEpochMillis = 5L,
        )

        assertEquals(CrashLogEntry.MAX_DETAIL_CHARS, recorded.detail.length)
        assertTrue(recorded.detail.startsWith("java.lang.IllegalStateException: xxx"))
    }

    @Test
    fun screenIdIsSanitizedForASingleLogLine() {
        assertEquals("screen:offers", CrashLogEntry.sanitizeScreen("  screen:offers \n"))
        assertEquals("unknown", CrashLogEntry.sanitizeScreen("   "))
        assertEquals("a_b_c", CrashLogEntry.sanitizeScreen("a b/c"))
        assertEquals(CrashLogEntry.MAX_SCREEN_CHARS, CrashLogEntry.sanitizeScreen("x".repeat(120)).length)
    }
}
