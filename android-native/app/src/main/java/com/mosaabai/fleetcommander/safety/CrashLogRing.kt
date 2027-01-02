package com.mosaabai.fleetcommander.safety

import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.TimeZone

/**
 * The last [capacity] failures, oldest first, plus the on-disk line format.
 *
 * Pure logic: the file itself is owned by [CrashLogStore]. One entry is one
 * line, and every free-text field is base64 encoded so a stack trace with
 * newlines, a pipe or Arabic text can never break the format.
 */
class CrashLogRing(val capacity: Int = DEFAULT_CAPACITY) {

    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    private val entries = ArrayList<CrashLogEntry>()

    fun add(entry: CrashLogEntry) {
        entries.add(entry)
        while (entries.size > capacity) {
            entries.removeAt(0)
        }
    }

    fun entriesOldestFirst(): List<CrashLogEntry> = entries.toList()

    fun entriesNewestFirst(): List<CrashLogEntry> = entries.asReversed().toList()

    fun size(): Int = entries.size

    fun isEmpty(): Boolean = entries.isEmpty()

    fun clear() {
        entries.clear()
    }

    /** One line per entry, oldest first. */
    fun encode(): String = entries.joinToString(separator = "\n") { encodeEntry(it) }

    companion object {
        const val DEFAULT_CAPACITY = 50
        const val RECORD_PREFIX = "FCERR1"
        private const val FIELD_SEPARATOR = "|"
        private const val FIELD_COUNT = 5

        fun decode(text: String, capacity: Int = DEFAULT_CAPACITY): CrashLogRing {
            val ring = CrashLogRing(capacity)
            parseEntries(text).forEach(ring::add)
            return ring
        }

        /** Reads every valid record and silently skips anything malformed. */
        fun parseEntries(text: String): List<CrashLogEntry> = text
            .lineSequence()
            .mapNotNull { decodeEntry(it) }
            .toList()

        fun encodeEntry(entry: CrashLogEntry): String = listOf(
            RECORD_PREFIX,
            entry.atEpochMillis.toString(),
            encodeField(entry.screen),
            encodeField(entry.exceptionType),
            encodeField(entry.detail),
        ).joinToString(separator = FIELD_SEPARATOR)

        fun decodeEntry(line: String): CrashLogEntry? {
            val parts = line.trim().split(FIELD_SEPARATOR)
            if (parts.size < FIELD_COUNT || parts[0] != RECORD_PREFIX) return null
            val at = parts[1].toLongOrNull() ?: return null
            val screen = decodeField(parts[2]) ?: return null
            val type = decodeField(parts[3]) ?: return null
            val detail = decodeField(parts[4]) ?: return null
            return CrashLogEntry(
                atEpochMillis = at,
                screen = screen,
                exceptionType = type,
                detail = detail,
            )
        }

        private fun encodeField(raw: String): String =
            Base64.getEncoder().encodeToString(raw.toByteArray(StandardCharsets.UTF_8))

        private fun decodeField(encoded: String): String? = runCatching {
            String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8)
        }.getOrNull()
    }
}

/**
 * Builds the text behind the "انسخ التقرير" button: what device and build the
 * failures came from, then the failures newest first.
 */
object CrashLogReport {

    const val EMPTY_REPORT = "مفيش أخطاء محفوظة لحد الآن."

    fun build(
        entriesNewestFirst: List<CrashLogEntry>,
        header: List<String>,
        timeZone: TimeZone = TimeZone.getDefault(),
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): String = buildString {
        appendLine("Fleet Commander — تقرير الأخطاء")
        appendLine("وقت التقرير: ${CrashLogEntry.timestamp(nowEpochMillis, timeZone)}")
        header.forEach { line ->
            if (line.isNotBlank()) appendLine(line)
        }
        if (entriesNewestFirst.isEmpty()) {
            appendLine(EMPTY_REPORT)
        } else {
            appendLine("عدد الأخطاء المحفوظة: ${entriesNewestFirst.size} (آخر ${CrashLogRing.DEFAULT_CAPACITY})")
            entriesNewestFirst.forEachIndexed { index, entry ->
                appendLine("--- ${index + 1} ---")
                appendLine(entry.headline(timeZone))
                appendLine(entry.detail)
            }
        }
    }.trimEnd()
}
