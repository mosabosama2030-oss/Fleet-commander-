package com.mosaabai.fleetcommander.safety

import android.content.Context
import android.os.Build
import java.io.File
import java.util.TimeZone

/**
 * Keeps the last [CrashLogRing.DEFAULT_CAPACITY] failures in one small text file
 * inside the app's own folder (`files/diagnostics/crash-log.txt`).
 *
 * The file is rewritten whole on every record, through a temporary file, so a
 * failure in the middle of a write cannot leave half a log behind. Nothing here
 * is allowed to throw into the caller: logging must never be the reason the app
 * stops.
 */
class CrashLogStore(
    private val file: File,
    private val headerLines: List<String> = emptyList(),
) {

    fun record(screen: String, error: Throwable, atEpochMillis: Long = System.currentTimeMillis()) {
        val entry = CrashLogEntry.from(error, screen, atEpochMillis)
        synchronized(lock) {
            val ring = readRingLocked()
            ring.add(entry)
            writeLocked(ring)
        }
    }

    fun entriesNewestFirst(): List<CrashLogEntry> = synchronized(lock) {
        readRingLocked().entriesNewestFirst()
    }

    fun buildReport(nowEpochMillis: Long = System.currentTimeMillis()): String = CrashLogReport.build(
        entriesNewestFirst = entriesNewestFirst(),
        header = headerLines,
        timeZone = TimeZone.getDefault(),
        nowEpochMillis = nowEpochMillis,
    )

    fun clear() {
        synchronized(lock) {
            runCatching { file.delete() }
        }
    }

    fun path(): String = file.absolutePath

    private fun readRingLocked(): CrashLogRing {
        val text = runCatching {
            if (file.isFile) file.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
        return CrashLogRing.decode(text)
    }

    private fun writeLocked(ring: CrashLogRing) {
        runCatching {
            file.parentFile?.mkdirs()
            val encoded = ring.encode()
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeText(encoded, Charsets.UTF_8)
            if (!temporary.renameTo(file)) {
                file.writeText(encoded, Charsets.UTF_8)
                temporary.delete()
            }
        }
    }

    companion object {
        const val DIRECTORY = "diagnostics"
        const val FILE_NAME = "crash-log.txt"

        /** One lock for the whole process: services and the UI share the file. */
        private val lock = Any()

        fun forContext(context: Context): CrashLogStore {
            val application = context.applicationContext ?: context
            return CrashLogStore(
                file = File(File(application.filesDir, DIRECTORY), FILE_NAME),
                headerLines = buildHeaderLines(application),
            )
        }

        fun buildHeaderLines(context: Context): List<String> = buildList {
            add("أندرويد: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            add("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL}")
            runCatching {
                @Suppress("DEPRECATION")
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                add("إصدار التطبيق: ${info.versionName} (${info.versionCode})")
            }
        }
    }
}
