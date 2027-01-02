package com.mosaabai.fleetcommander.safety

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * One recorded failure: when it happened, which screen was on display, and what
 * the exception said.
 *
 * Facts only. Every user-facing Arabic sentence lives in [ScreenFailureTexts],
 * so this type stays testable without Android.
 */
data class CrashLogEntry(
    val atEpochMillis: Long,
    val screen: String,
    val exceptionType: String,
    val detail: String,
) {
    /** One header line: time, screen and exception type. */
    fun headline(timeZone: TimeZone = TimeZone.getDefault()): String {
        val stamp = timestamp(atEpochMillis, timeZone)
        return "$stamp | screen=$screen | $exceptionType"
    }

    companion object {
        const val MAX_DETAIL_CHARS = 2_000
        const val MAX_SCREEN_CHARS = 40
        const val MAX_STACK_FRAMES = 8

        fun from(
            throwable: Throwable,
            screen: String,
            atEpochMillis: Long = System.currentTimeMillis(),
        ): CrashLogEntry {
            val type = throwable.javaClass.name
            val message = throwable.message?.trim().orEmpty()
            val trace = throwable.stackTrace
                .take(MAX_STACK_FRAMES)
                .joinToString(separator = "\n") { "  at $it" }
            val detail = buildString {
                append(if (message.isEmpty()) type else "$type: $message")
                if (trace.isNotEmpty()) {
                    append('\n')
                    append(trace)
                }
            }
            return CrashLogEntry(
                atEpochMillis = atEpochMillis,
                screen = sanitizeScreen(screen),
                exceptionType = type,
                detail = detail.take(MAX_DETAIL_CHARS),
            )
        }

        /** Keeps the screen id safe for a single log line and for the report. */
        fun sanitizeScreen(raw: String): String {
            val cleaned = raw.trim().map { character ->
                when {
                    character.isLetterOrDigit() -> character
                    character == '_' || character == '-' || character == '.' || character == ':' -> character
                    else -> '_'
                }
            }.joinToString(separator = "")
            return cleaned.ifEmpty { "unknown" }.take(MAX_SCREEN_CHARS)
        }

        fun timestamp(atEpochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
            val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            format.timeZone = timeZone
            return format.format(Date(atEpochMillis))
        }
    }
}
