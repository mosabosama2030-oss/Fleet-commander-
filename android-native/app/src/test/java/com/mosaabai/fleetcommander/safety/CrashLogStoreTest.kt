package com.mosaabai.fleetcommander.safety

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun store(header: List<String> = listOf("إصدار التطبيق: 0.1.0 (1)")): CrashLogStore =
        CrashLogStore(File(folder.root, "diagnostics/crash-log.txt"), header)

    @Test
    fun keepsOnlyTheLastFiftyFailuresOnDisk() {
        val store = store()
        for (index in 1L..60L) {
            store.record("screen:offers", IllegalStateException("boom $index"), index)
        }

        val file = File(folder.root, "diagnostics/crash-log.txt")
        assertEquals(50, file.readLines().size)

        val entries = store.entriesNewestFirst()
        assertEquals(50, entries.size)
        assertEquals(60L, entries.first().atEpochMillis)
        assertEquals(11L, entries.last().atEpochMillis)
    }

    @Test
    fun reportCarriesHeaderTimeAndException() {
        val store = store()
        store.record("screen:driving", IllegalStateException("GPS رجع خطأ"), 1_767_328_800_000L)

        val report = store.buildReport(nowEpochMillis = 1_767_328_800_000L)

        assertTrue(report.contains("إصدار التطبيق: 0.1.0 (1)"))
        assertTrue(report.contains("screen=screen:driving"))
        assertTrue(report.contains("java.lang.IllegalStateException: GPS رجع خطأ"))
        assertTrue(report.contains("عدد الأخطاء المحفوظة: 1"))
    }

    @Test
    fun corruptLogFileDoesNotBlockANewRecord() {
        val file = File(folder.root, "diagnostics/crash-log.txt")
        file.parentFile!!.mkdirs()
        file.writeText("garbage\nFCERR1|bad\n")

        val store = CrashLogStore(file)
        store.record("screen:shift", IllegalStateException("boom"), 9L)

        val entries = store.entriesNewestFirst()
        assertEquals(1, entries.size)
        assertEquals(9L, entries.single().atEpochMillis)
    }

    @Test
    fun clearRemovesTheFile() {
        val store = store()
        store.record("screen:offers", IllegalStateException("boom"), 3L)
        assertTrue(File(folder.root, "diagnostics/crash-log.txt").isFile)

        store.clear()

        assertFalse(File(folder.root, "diagnostics/crash-log.txt").exists())
        assertTrue(store.entriesNewestFirst().isEmpty())
    }

    @Test
    fun unwritableLocationNeverThrowsIntoTheCaller() {
        val blocker = folder.newFile("blocker")
        val store = CrashLogStore(File(blocker, "crash-log.txt"))

        store.record("screen:offers", IllegalStateException("boom"), 4L)

        assertTrue(store.entriesNewestFirst().isEmpty())
    }
}
