package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Answers a small set of questions about the captain's own log, entirely on the device.
 * Returns null for anything else so the normal assistant handles it.
 */
object CaptainQuestionRouter {
    private data class Goal(val targetEgp: Double?, val hours: Double?)

    fun answer(
        question: String,
        earlierQuestions: List<String>,
        history: List<RideHistoryRecord>,
        zone: ZoneId,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): String? {
        val text = normalize(question)
        val set by lazy { RideInsights.samples(history) }

        CaptainNotes.answer(question, earlierQuestions)?.let { return it }

        goalFrom(text, earlierQuestions.map(::normalize).map { if (it.startsWith("افتكر")) "" else it })?.let { (target, hours) ->
            val outlook = RideInsights.simulateGoal(set, target, hours)
                ?: return if (target > 0 && hours > 0 && hours <= 24) notEnough(set.samples.size)
                else "اكتب هدف أكبر من صفر وعدد ساعات لحد ٢٤."
            val waitNote = when (outlook.waitKnown) {
                0 -> " الانتظار مش متسجل، فالتقدير أعلى من الواقع."
                outlook.rides -> ""
                else -> " الانتظار متسجل في ${outlook.waitKnown} رحلة بس."
            }
            return "محاكاة ${money(target)} ج صافي في ${number(hours)} ساعة: فرصة الوصول تقريبًا " +
                "${(outlook.probability * 100).roundToInt()}%.\n" +
                "المتوقع ${money(outlook.net.median)} ج، وغالبًا بين ${money(outlook.net.low)} و${money(outlook.net.high)}.\n" +
                "من ${outlook.rides} رحلة في سجلك، وده تقدير مش وعد.$waitNote"
        }

        return when {
            has(text, "صافي الساعه", "صافي ساعتي", "بكسب كام في الساعه", "متوسط الساعه") -> {
                val spread = RideInsights.hourlySpread(set) ?: return notEnough(set.samples.size)
                "وسيط صافي ساعتك ${money(spread.median)} ج، ونص رحلاتك بين ${money(spread.low)} و" +
                    "${money(spread.high)} ج (من ${set.samples.size} رحلة)."
            }
            has(text, "قيم اخر رحله", "تقييم اخر رحله", "اخر رحله كانت") -> {
                val review = RideInsights.reviewLatest(set) ?: return notEnough(set.samples.size)
                "آخر رحلة: ${money(review.netPerHour)} ج صافي في الساعة، أحسن من " +
                    "${(review.betterThanShare * 100).roundToInt()}% من ${review.others} رحلة قبلها."
            }
            has(text, "قارن التطبيقات", "انهي تطبيق احسن", "افضل تطبيق", "احسن تطبيق") -> {
                val groups = RideInsights.compareProviders(set, zone)
                if (groups.isEmpty()) {
                    "مش كفاية للمقارنة: محتاج ${RideInsights.MIN_PER_GROUP} رحلات على الأقل لتطبيقين في نفس الفترة."
                } else {
                    groups.joinToString("\n") { group ->
                        "${group.period}: " + group.medians.entries.sortedByDescending { it.value.first }
                            .joinToString("، ") { "${it.key.name} ${money(it.value.first)} ج/س (${it.value.second})" }
                    } + "\nده ارتباط حسب وقت التسجيل، مش دليل إن التطبيق هو السبب."
                }
            }
            has(text, "امتي اشتغل", "احسن وقت", "افضل وقت") -> ranking(
                RideInsights.rank(set) { RideInsights.periodOf(it.record.recordedAtEpochMillis, zone) },
                "فترتين",
            )
            has(text, "احسن منطقه", "افضل منطقه") -> ranking(
                RideInsights.rank(set) { it.record.zoneId },
                "منطقتين",
            )
            text.startsWith("لو التقدير") -> {
                val estimate = Regex("\\d+(?:\\.\\d+)?").find(text)?.value?.toDoubleOrNull()
                    ?: return "اكتب الرقم، مثلا: لو التقدير 80"
                val error = RideInsights.estimateError(history)
                    ?: return "محتاج ${RideInsights.MIN_RIDES} رحلات مكتملة فيها صافي مقدر وصافي فعلي."
                "تقدير ${money(estimate)} ج غالبا يطلع حوالي ${money(estimate + error.medianEgp)} ج فعلي " +
                    "(تصحيح من ${error.count} رحلة)."
            }
            has(text, "ملخص اليوم", "اعمل ايه النهارده") -> briefing(
                set, history, RideInsights.periodOf(nowEpochMillis, zone), zone, CaptainNotes.notes(earlierQuestions),
            )
            has(text, "تعرف تعمل ايه", "اسالك عن ايه") -> HELP
            has(text, "دقه التقدير", "التقدير صح", "التقديرات دقيقه") -> {
                val error = RideInsights.estimateError(history)
                    ?: return "محتاج ${RideInsights.MIN_RIDES} رحلات مكتملة فيها صافي مقدر وصافي فعلي."
                val direction = if (error.medianEgp < 0) "أقل" else "أعلى"
                "الصافي الفعلي $direction من المقدر بوسيط ${money(kotlin.math.abs(error.medianEgp))} ج " +
                    "(من ${error.count} رحلة). مش بغير أي إعداد من نفسي."
            }
            else -> null
        }
    }

    /** Agent layer: gathers what the other layers know into one suggestion. It never acts. */
    private fun briefing(
        set: RideInsights.SampleSet,
        history: List<RideHistoryRecord>,
        period: String,
        zone: ZoneId,
        notes: List<String>,
    ): String {
        val spread = RideInsights.hourlySpread(set) ?: return notEnough(set.samples.size)
        val lines = mutableListOf("ساعتك المعتادة ${money(spread.median)} ج صافي (من ${set.samples.size} رحلة).")
        val periods = RideInsights.rank(set) { RideInsights.periodOf(it.record.recordedAtEpochMillis, zone) }
        periods.firstOrNull()?.let { best ->
            val current = periods.firstOrNull { it.key == period }
            lines += when {
                current == null -> "أحسن فترة مسجلة: ${best.key}. رحلات $period مش كفاية للمقارنة."
                current.key == best.key -> "دلوقتي ($period) أحسن فترة في سجلك."
                else -> "دلوقتي ($period): ${money(current.medianNetPerHour)} ج/س، وأحسن فترة ${best.key}: " +
                    "${money(best.medianNetPerHour)} ج/س."
            }
        }
        RideInsights.estimateError(history)?.let {
            val direction = if (it.medianEgp < 0) "انقص" else "زود"
            lines += "$direction حوالي ${money(kotlin.math.abs(it.medianEgp))} ج على أي تقدير صافي."
        }
        notes.takeLast(3).forEach { lines += "ملاحظتك: $it" }
        lines += "اقتراح بس، القرار ليك."
        return lines.joinToString("\n")
    }

    private const val HELP = "من سجلك على الجهاز:\n" +
        "• ملخص اليوم\n" +
        "• اقدر اوصل 300 في 2 ساعة؟ وبعدها: ولو 3 ساعات\n" +
        "• صافي ساعتي كام؟\n• قيم اخر رحلة\n• انهي تطبيق احسن؟\n• امتي اشتغل؟\n" +
        "• احسن منطقة\n• دقة التقدير، أو: لو التقدير 80\n" +
        "• افتكر ان ...، فاكر ايه؟، انسى ملاحظاتي"

    private fun ranking(groups: List<RideInsights.Ranked<String>>, needed: String): String =
        if (groups.isEmpty()) {
            "مش كفاية: محتاج ${RideInsights.MIN_PER_GROUP} رحلات على الأقل في كل واحدة من $needed."
        } else {
            groups.take(4).joinToString("\n") { "${it.key}: ${money(it.medianNetPerHour)} ج/س (${it.rides} رحلة)" } +
                "\nده اللي حصل في سجلك، مش ضمان لليوم."
        }

    /** A goal needs an earning verb, or a "ولو …" follow-up to an earlier goal question. */
    private fun goalFrom(text: String, earlier: List<String>): Pair<Double, Double>? {
        val current = parseGoal(text)
        if (isGoalQuestion(text) && current.targetEgp != null && current.hours != null) {
            return current.targetEgp to current.hours
        }
        if (!text.startsWith("ولو") && !text.startsWith("طب لو")) return null
        if (current.targetEgp == null && current.hours == null) return null
        var target: Double? = null
        var hours: Double? = null
        var started = false
        for (previous in earlier) {
            val goal = parseGoal(previous)
            if (isGoalQuestion(previous) && goal.targetEgp != null && goal.hours != null) {
                target = goal.targetEgp
                hours = goal.hours
                started = true
            } else if (started && (previous.startsWith("ولو") || previous.startsWith("طب لو"))) {
                target = goal.targetEgp ?: target
                hours = goal.hours ?: hours
            } else {
                started = false
            }
        }
        if (!started) return null
        return (current.targetEgp ?: target!!) to (current.hours ?: hours!!)
    }

    private fun isGoalQuestion(text: String) = has(text, "اوصل", "اعمل", "اكسب", "اجمع")

    private fun parseGoal(text: String): Goal {
        val numberPattern = Regex("\\d+(?:\\.\\d+)?")
        val withUnit = Regex("(\\d+(?:\\.\\d+)?)\\s*ساع").find(text)
        val hours = when {
            withUnit != null -> withUnit.groupValues[1].toDoubleOrNull()
            "ساعتين" in text -> 2.0
            else -> null
        }
        val rest = if (withUnit != null) text.removeRange(withUnit.range) else text
        val target = numberPattern.find(rest)?.value?.let(LocalizedDecimalInput::parse)
        return Goal(target, hours)
    }

    internal fun normalize(raw: String): String = buildString {
        raw.trim().forEach { char ->
            when (char) {
                'أ', 'إ', 'آ' -> append('ا')
                'ة' -> append('ه')
                'ى' -> append('ي')
                in '٠'..'٩' -> append('0' + (char - '٠'))
                '٫' -> append('.')
                'ـ' -> Unit
                in '\u064B'..'\u0652' -> Unit
                else -> append(char)
            }
        }
    }

    private fun has(text: String, vararg terms: String) = terms.any(text::contains)

    private fun notEnough(count: Int) =
        "مش كفاية بيانات: محتاج ${RideInsights.MIN_RIDES} رحلات مكتملة على الأقل، وعندك $count."

    private fun money(value: Double) = value.roundToInt().toString()

    private fun number(value: Double) =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}
