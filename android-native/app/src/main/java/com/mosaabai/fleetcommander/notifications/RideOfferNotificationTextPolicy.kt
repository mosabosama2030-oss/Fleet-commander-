package com.mosaabai.fleetcommander.notifications

/** Bounds notification text before String materialization or aggregation. */
internal object RideOfferNotificationTextPolicy {
    const val MAX_TITLE_CHARS = 240
    const val MAX_PART_CHARS = 250
    const val MAX_BODY_PARTS = 24
    const val MAX_BODY_CHARS = 1_000

    fun boundedText(value: CharSequence?, maximumCharacters: Int): String? {
        if (value == null || maximumCharacters <= 0) return null
        return runCatching {
            val boundedLength = minOf(value.length, maximumCharacters)
            if (boundedLength <= 0) return@runCatching null
            value.subSequence(0, boundedLength).toString().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun joinBoundedBody(values: Iterable<CharSequence?>): String {
        val result = StringBuilder()
        var processed = 0
        for (value in values) {
            if (processed >= MAX_BODY_PARTS || result.length >= MAX_BODY_CHARS) break
            processed += 1
            val part = boundedText(value, MAX_PART_CHARS) ?: continue
            if (result.isNotEmpty()) result.append('\n')
            val remaining = MAX_BODY_CHARS - result.length
            if (remaining > 0) result.append(part.take(remaining))
        }
        return result.toString()
    }
}
