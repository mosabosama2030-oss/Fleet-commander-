package com.mosaabai.fleetcommander.core

import java.util.Locale

/**
 * Small deterministic reading of what the captain is asking, used for data minimisation:
 * the driver's own earnings aggregates are attached to an external LLM request only when the
 * question is about them. It never executes anything and never replaces the model's judgement.
 */
object AssistantIntent {
    private val ARABIC_DIACRITICS = Regex("[\\u064B-\\u065F\\u0670\\u0640]")

    /** Lower-case, strip tashkeel/tatweel, and fold the common Arabic spelling variants. */
    fun normalize(text: String): String = text
        .lowercase(Locale.ROOT)
        .replace(ARABIC_DIACRITICS, "")
        .replace('أ', 'ا')
        .replace('إ', 'ا')
        .replace('آ', 'ا')
        .replace('ى', 'ي')
        .replace('ة', 'ه')
        .replace('٠', '0').replace('١', '1').replace('٢', '2').replace('٣', '3').replace('٤', '4')
        .replace('٥', '5').replace('٦', '6').replace('٧', '7').replace('٨', '8').replace('٩', '9')

    private val EARNINGS_TERMS = listOf(
        "دخل", "ربح", "كسب", "صافي", "ايراد", "مصروف", "مصاريف", "فلوس", "حصيله",
        "رحلات", "رحلاتي", "شغلي", "اداء", "ادائ",
        "income", "earnings", "earned", "profit", "revenue", "expense",
    ).map(::normalize)

    /** True when the question is about the captain's own money, rides or performance. */
    fun needsRideHistory(prompt: String): Boolean {
        val text = normalize(prompt)
        if (text.isBlank()) return false
        return EARNINGS_TERMS.any(text::contains)
    }
}
