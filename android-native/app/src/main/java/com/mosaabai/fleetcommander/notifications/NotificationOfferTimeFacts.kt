package com.mosaabai.fleetcommander.notifications

/**
 * The minutes a notification states on their own.
 *
 * [RideOfferParser] reads a duration only where the card prints it next to a
 * distance (`6 د (3.1 كم)`). A notification often prints the minutes by
 * themselves (`على بعد 6 د`), and the hourly verdict cannot be computed without
 * them.
 *
 * Only a duration the text ties to one named leg is read, and each duration is
 * read once: an unlabeled number is never turned into a leg, and a countdown
 * (`5 ث`, `5s`) is never read as minutes.
 */
data class NotificationOfferDurations(
    val pickupEtaMinutes: Double? = null,
    val tripDurationMinutes: Double? = null,
) {
    val isEmpty: Boolean
        get() = pickupEtaMinutes == null && tripDurationMinutes == null
}

object NotificationOfferTimeFacts {

    private const val MAX_INPUT_CHARS = 1_200
    private const val MAX_MINUTES = 1_440.0

    /** The approach leg: how far the driver is from the pickup, in minutes. */
    private val pickupPatterns = listOf(
        Regex("""على\s+بعد\s*([0-9]+(?:[.,][0-9]+)?)\s*(?:دقيقة|دقائق|دق|د)"""),
        Regex("""([0-9]+(?:[.,][0-9]+)?)\s*(?:دقيقة|دقائق|دق|د)\s+(?:بعيد|للاستلام|لنقطة\s+الاستلام|لوصولك)"""),
        Regex("""(?i)([0-9]+(?:[.,][0-9]+)?)\s*(?:min|mins|minute|minutes)\s+away"""),
        Regex("""(?i)pickup\b[^0-9\n]{0,20}?([0-9]+(?:[.,][0-9]+)?)\s*(?:min|mins|minute|minutes)\b"""),
    )

    /** The paid leg: how long the passenger ride takes. */
    private val tripPatterns = listOf(
        Regex("""مشوار\s*لمدة\s*([0-9]+(?:[.,][0-9]+)?)\s*(?:دقيقة|دقائق|دق|د)"""),
        Regex("""مدة\s*(?:الرحلة|المشوار)\s*[:：]?\s*([0-9]+(?:[.,][0-9]+)?)\s*(?:دقيقة|دقائق|دق|د)"""),
        Regex("""(?i)(?:trip|ride)\b[^0-9\n]{0,18}?([0-9]+(?:[.,][0-9]+)?)\s*(?:min|mins|minute|minutes)\b"""),
        Regex("""(?i)([0-9]+(?:[.,][0-9]+)?)\s*(?:min|mins|minute|minutes)\b[^0-9\n]{0,18}?(?:trip|ride)\b"""),
    )

    fun extract(title: String?, body: String?): NotificationOfferDurations {
        val text = normalizeDigits(
            listOfNotNull(title, body).joinToString("\n").take(MAX_INPUT_CHARS),
        )
        if (text.isBlank()) return NotificationOfferDurations()

        return NotificationOfferDurations(
            pickupEtaMinutes = firstMinutes(text, pickupPatterns, allowZero = true),
            tripDurationMinutes = firstMinutes(text, tripPatterns, allowZero = false),
        )
    }

    /**
     * Fills only the durations the parser could not read. Every other field of the
     * event, including its id and the source surface, is left as it was.
     */
    fun enrich(event: RideOfferEvent, title: String?, body: String?): RideOfferEvent {
        if (event.pickupEtaMinutes != null && event.tripDurationMinutes != null) return event
        val durations = extract(title, body)
        if (durations.isEmpty) return event
        return event.copy(
            pickupEtaMinutes = event.pickupEtaMinutes ?: durations.pickupEtaMinutes,
            tripDurationMinutes = event.tripDurationMinutes ?: durations.tripDurationMinutes,
        )
    }

    private fun firstMinutes(text: String, patterns: List<Regex>, allowZero: Boolean): Double? {
        for (pattern in patterns) {
            val raw = pattern.find(text)?.groupValues?.getOrNull(1) ?: continue
            val minutes = raw.replace(',', '.').toDoubleOrNull() ?: continue
            if (!minutes.isFinite() || minutes > MAX_MINUTES) continue
            if (minutes < 0.0) continue
            if (!allowZero && minutes <= 0.0) continue
            return minutes
        }
        return null
    }

    private fun normalizeDigits(value: String): String = buildString(value.length) {
        value.forEach { char ->
            val normalized = when (char) {
                in '٠'..'٩' -> '0' + (char - '٠')
                in '۰'..'۹' -> '0' + (char - '۰')
                '٫' -> '.'
                '٬' -> ','
                else -> char
            }
            append(normalized)
        }
    }
}
