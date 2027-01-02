package com.mosaabai.fleetcommander.shift

import java.util.Locale

enum class VerdictAccent {
    GREEN,
    AMBER,
    RED,
    GREY,
}

/**
 * The three lines the driver actually reads, at a glance, while an offer is on
 * screen. Built here rather than in the overlay so the wording and the numbers
 * can be tested without an Android surface.
 */
data class OfferVerdictCard(
    val headlineArabic: String,
    val numbersArabic: String,
    val reasonArabic: String,
    val accent: VerdictAccent,
    val ttlSeconds: Int,
    val offerId: String,
) {
    val isActionable: Boolean
        get() = accent == VerdictAccent.GREEN || accent == VerdictAccent.AMBER
}

object OfferVerdictFormatter {

    const val DEFAULT_TTL_SECONDS = 6

    fun format(verdict: LiveOfferVerdict, offerId: String, ttlSeconds: Int = DEFAULT_TTL_SECONDS): OfferVerdictCard {
        val numbers = buildList {
            verdict.netPerHourEgp?.let { add("${format(it)} ج/ساعة") }
            verdict.netPerKmEgp?.let { add("${format(it)} ج/كم") }
            verdict.totalMinutes?.let { add("${format(it)} دقيقة") }
        }.joinToString(" · ")

        return OfferVerdictCard(
            headlineArabic = verdict.headlineArabic,
            numbersArabic = if (numbers.isBlank()) "—" else numbers,
            reasonArabic = verdict.reasonArabic,
            accent = accentOf(verdict),
            ttlSeconds = ttlSeconds.coerceIn(3, 15),
            offerId = offerId,
        )
    }

    private fun accentOf(verdict: LiveOfferVerdict): VerdictAccent = when (verdict.action) {
        LiveVerdictAction.ACCEPT -> VerdictAccent.GREEN
        LiveVerdictAction.WAIT -> VerdictAccent.AMBER
        LiveVerdictAction.SKIP -> VerdictAccent.RED
        LiveVerdictAction.NEEDS_DATA -> VerdictAccent.GREY
    }

    private fun format(value: Double): String =
        if (value >= 100.0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.1f", value)
        }
}
