package com.mosaabai.fleetcommander.intelligence

/**
 * One compact, prompt-ready brief built only from engine signals.
 *
 * The brief is the only thing a language model should ever see about the shift:
 * a state word, a handful of numbers, and a count of what is missing. It is
 * deterministic, offline, and has no model of its own. Every number in it comes
 * from an [AlgorithmSignal] or from the shift bounds the driver configured; a
 * value that is absent is never filled, averaged in, or guessed.
 *
 * Deliberately one object, one output type, one entry point, so it cannot grow
 * into a second prompt engine. It reads signals by list, not by family, so the
 * later families join the brief without touching this file.
 */
data class IntelligenceBrief(
    val stateArabic: String,
    val headerArabic: String,
    val lines: List<String>,
    val textArabic: String,
    val activeCount: Int,
    val missingCount: Int,
    val invalidCount: Int,
    val characterCount: Int,
    val fitsBudget: Boolean,
)

object IntelligenceBriefComposer {
    const val DEFAULT_MAX_LINES = 10
    const val DEFAULT_MAX_CHARACTERS = 1200

    const val STATE_STRONG = "إيقاع قوي"
    const val STATE_MEDIUM = "إيقاع متوسط"
    const val STATE_WEAK = "إيقاع ضعيف"
    const val STATE_WAITING = "بانتظار بيانات"

    private const val STRONG_THRESHOLD = 65.0
    private const val MEDIUM_THRESHOLD = 45.0

    fun compose(
        signals: List<AlgorithmSignal>,
        snapshot: IntelligenceSnapshot,
        maxLines: Int = DEFAULT_MAX_LINES,
        maxCharacters: Int = DEFAULT_MAX_CHARACTERS,
    ): IntelligenceBrief {
        require(maxLines >= 0) { "Line budget cannot be negative" }
        require(maxCharacters > 0) { "Character budget must be positive" }

        val active = signals.filter { it.status == AlgorithmRunStatus.ACTIVE && it.score != null }
        val missing = signals.count { it.status == AlgorithmRunStatus.NEEDS_DATA }
        val invalid = signals.count { it.status == AlgorithmRunStatus.INVALID_INPUT }
        val average = if (active.isEmpty()) null else active.sumOf { it.score ?: 0.0 } / active.size
        val state = when {
            average == null -> STATE_WAITING
            average >= STRONG_THRESHOLD -> STATE_STRONG
            average >= MEDIUM_THRESHOLD -> STATE_MEDIUM
            else -> STATE_WEAK
        }

        val header = buildString {
            append("البريف: ")
            append(state)
            if (average != null) {
                append(" (")
                append(IntelligenceMath.format(average, 0))
                append("٪)")
            }
            append(" • نشط ")
            append(active.size)
            append(" من ")
            append(signals.size)
        }

        val body = buildList {
            addAll(shiftLines(snapshot))
            active.take(maxLines).forEach { signal ->
                add(signal.arabicName + ": " + signal.valueArabic)
            }
            val absent = missing + invalid
            if (absent > 0) {
                add("غائب: $absent من الإشارات — بانتظار بيانات")
            }
        }

        val kept = ArrayList<String>(body.size)
        var text = header
        for (line in body) {
            val candidate = text + "\n" + line
            if (candidate.length > maxCharacters) break
            kept.add(line)
            text = candidate
        }

        return IntelligenceBrief(
            stateArabic = state,
            headerArabic = header,
            lines = kept,
            textArabic = text,
            activeCount = active.size,
            missingCount = missing,
            invalidCount = invalid,
            characterCount = text.length,
            fitsBudget = text.length <= maxCharacters,
        )
    }

    /** Only values the driver actually configured, each labelled, never a default. */
    private fun shiftLines(snapshot: IntelligenceSnapshot): List<String> {
        val lines = ArrayList<String>(3)
        val target = snapshot.shift.targetNetEgp
        val remaining = snapshot.shift.remainingMinutes
        if (target != null && remaining != null) {
            lines.add(
                "الهدف: " + IntelligenceMath.format(target, 0) + " ج.م • متبقٍ " +
                    IntelligenceMath.format(remaining, 0) + " دقيقة",
            )
        } else if (target != null) {
            lines.add("الهدف: " + IntelligenceMath.format(target, 0) + " ج.م")
        } else if (remaining != null) {
            lines.add("متبقٍ " + IntelligenceMath.format(remaining, 0) + " دقيقة")
        }
        snapshot.shift.fuelRemainingEgp?.let { remainingFuel ->
            lines.add("وقود متبقٍ: " + IntelligenceMath.format(remainingFuel, 0) + " ج.م")
        }
        return lines
    }
}
