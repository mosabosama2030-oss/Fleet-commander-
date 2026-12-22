package com.mosaabai.fleetcommander.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

/**
 * Post-check for an LLM reply: money, distance, fuel and time figures that appear neither in the
 * local facts that were sent nor in the captain's own question are reported, so an invented
 * number is never silently taken as a recorded fact. It does not rewrite or remove the reply; it
 * only appends a short note. A figure the model computed itself is also reported, which is the
 * intended behaviour: the captain should know it is not a recorded value.
 */
object AssistantNumberGuard {
    const val MAX_LISTED_FIGURES = 5

    private const val NUMBER = "(\\d+(?:\\.\\d+)?)"
    private const val UNITS =
        "(?:جنيه|جنية|جم|ج\\.م|egp|le|كم|كيلو|km|لتر|liter|litre|دقيقه|دقايق|دقائق|ساعه|ساعات|min|hour)"
    private val FIGURE = Regex("$NUMBER\\s*$UNITS", RegexOption.IGNORE_CASE)
    private val FIGURE_UNIT_FIRST = Regex("(?:جنيه|جنية|egp)\\s*$NUMBER", RegexOption.IGNORE_CASE)
    private val ANY_NUMBER = Regex(NUMBER)
    private val THOUSANDS = Regex("(?<=\\d)[,٬](?=\\d{3}(?!\\d))")

    /** Digits and separators folded to plain ASCII so "١٢٥٠٫٥" and "1,250.50" compare equal. */
    private fun fold(text: String): String = AssistantIntent.normalize(text)
        .replace('٫', '.')
        .replace(THOUSANDS, "")

    private fun numbersIn(text: String): List<Double> =
        ANY_NUMBER.findAll(fold(text)).mapNotNull { it.value.toDoubleOrNull() }.toList()

    /** Figures with a unit found in [reply], in order of appearance, without duplicates. */
    fun figuresIn(reply: String): List<Double> {
        val folded = fold(reply)
        val found = FIGURE.findAll(folded).mapNotNull { it.groupValues[1].toDoubleOrNull() } +
            FIGURE_UNIT_FIRST.findAll(folded).mapNotNull { it.groupValues[1].toDoubleOrNull() }
        return found.filter { it.isFinite() }.distinct().toList()
    }

    /** Figures of [reply] that cannot be matched to any number in [sources] (within rounding). */
    fun unverifiedFigures(reply: String, vararg sources: String): List<Double> {
        val known = sources.flatMap(::numbersIn)
        return figuresIn(reply).filterNot { figure -> known.any { matches(figure, it) } }
    }

    private fun matches(figure: Double, known: Double): Boolean {
        val whole = figure == round(figure)
        val rounding = if (whole) 0.51 else 0.051
        val relative = 0.005 * abs(known)
        return abs(figure - known) <= max(rounding, relative) || (whole && figure == round(known))
    }

    fun annotate(reply: String, localFacts: String, question: String): String {
        val unverified = unverifiedFigures(reply, localFacts, question)
        if (unverified.isEmpty()) return reply
        val listed = unverified.take(MAX_LISTED_FIGURES).joinToString("، ") { render(it) }
        val more = if (unverified.size > MAX_LISTED_FIGURES) " وغيرها" else ""
        return buildString {
            append(reply.trimEnd())
            append("\n\n⚠️ تنبيه: الأرقام دي ($listed$more) مش موجودة في بياناتك المسجلة ولا في سؤالك. ")
            append("لو ناتج حساب من النموذج راجع المعادلة، ولو تقدير اعتبره تقدير مش رقم مسجل.")
        }
    }

    private fun render(value: Double): String =
        if (value == round(value)) value.toLong().toString() else String.format(java.util.Locale.US, "%.2f", value)
}
