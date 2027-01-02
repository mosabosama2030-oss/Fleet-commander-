package com.mosaabai.fleetcommander.safety

/**
 * The short Egyptian-Arabic wording of the failure screen, plus the technical
 * line that goes under it.
 *
 * Pure logic so the wording can be tested without Compose or Android.
 */
data class ScreenFailureText(
    val title: String,
    val body: String,
    val technical: String,
    val retryLabel: String,
    val copyLabel: String,
    val copiedLabel: String,
    val copyFailedLabel: String,
)

object ScreenFailureTexts {

    const val RETRY_LABEL = "إعادة المحاولة"
    const val COPY_LABEL = "انسخ التقرير"
    const val COPIED_LABEL = "اتنسخ"
    const val COPY_FAILED_LABEL = "مش قادر أنسخ، جرّب تاني"

    const val UNKNOWN_SCREEN_NAME = "الشاشة"
    const val MAX_TECHNICAL_CHARS = 300
    private const val MAX_CAUSE_DEPTH = 10

    private val screenNames: Map<String, String> = mapOf(
        "app" to "التطبيق",
        "screen:commander" to "شاشة القائد",
        "screen:offers" to "شاشة الرحلات",
        "screen:driving" to "شاشة القيادة",
        "screen:shift" to "شاشة الشيفت",
        "screen:intelligence" to "شاشة الذكاء",
    )

    fun screenName(screenId: String): String =
        screenNames[CrashLogEntry.sanitizeScreen(screenId)] ?: UNKNOWN_SCREEN_NAME

    fun forScreen(screenId: String, throwable: Throwable): ScreenFailureText {
        val name = screenName(screenId)
        return ScreenFailureText(
            title = "الشاشة دي وقفت",
            body = "حصل خطأ في $name فمقدرتش أعرضها. الخطأ اتسجل في تقرير الأخطاء على الجهاز، " +
                "واضغط «$RETRY_LABEL» لنجرب تاني.",
            technical = technicalLine(throwable),
            retryLabel = RETRY_LABEL,
            copyLabel = COPY_LABEL,
            copiedLabel = COPIED_LABEL,
            copyFailedLabel = COPY_FAILED_LABEL,
        )
    }

    /** The exception that actually broke the screen, following `cause` links. */
    fun rootCause(throwable: Throwable): Throwable {
        var current = throwable
        var depth = 0
        while (depth < MAX_CAUSE_DEPTH) {
            val cause = current.cause ?: break
            if (cause === current) break
            current = cause
            depth++
        }
        return current
    }

    fun technicalLine(throwable: Throwable): String {
        val root = rootCause(throwable)
        val type = root.javaClass.name
        val message = root.message?.trim().orEmpty()
        val line = if (message.isEmpty()) type else "$type: $message"
        return line.take(MAX_TECHNICAL_CHARS)
    }
}
