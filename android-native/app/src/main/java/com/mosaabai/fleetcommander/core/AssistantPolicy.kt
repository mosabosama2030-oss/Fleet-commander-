package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.operations.RideHistoryFacts
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import java.util.Locale

/**
 * Deterministic safety boundary for the first native slice.
 * It deliberately does not calculate money, read platform data, or execute operations.
 */
object AssistantPolicy {
    /**
     * [rideHistory] is the captain's own manually logged rides, read locally. When it is supplied,
     * an earnings question is answered from it on the device; when it is null the answer stays
     * "not connected", exactly as before.
     */
    fun reply(
        prompt: String,
        rideHistory: List<RideHistoryRecord>? = null,
        nowEpochMillis: Long = 0L,
    ): String {
        val text = prompt.trim()
        if (text.isEmpty()) {
            return "اكتب سؤالك الأول، أو استخدم زر الصوت بعد مراجعة صلاحية الميكروفون."
        }

        val normalized = text.lowercase(Locale.ROOT)
        return when {
            isEarningsQuestion(prompt) ->
                earningsReply(rideHistory, nowEpochMillis)

            containsAny(normalized, "اقبل", "أقبل", "ارفض", "سيب", "الغ", "ألغي", "ابدأ الشيفت", "اقفل الشيفت") ->
                "تنفيذ أو قبول أو رفض الرحلات غير مفعّل. لم أضغط أي زر ولم أغيّر أي سجل؛ القرار والتنفيذ يظلان تحت تحكمك."

            containsAny(normalized, "زحمة", "الطلب", "منطقة", "أروح", "اروح", "أقرب", "مناطق") ->
                "مفيش مصدر طلب أو زحام حي متصل حاليًا، ومفيش تتبع موقع شغال. أقدر أشرح طريقة تقييم المنطقة، لكن مش هقدم توقعًا على إنه مباشر."

            else ->
                "أنا نواة Fleet Commander المحلية. أقدر أوضح حدود النسخة وطريقة استخدامها، لكن لسه مفيش نموذج ذكاء حي أو بيانات تشغيل متصلة. أي معلومة محتاجة بيانات فعلية هقولك إنها غير متاحة بدل ما أخمن."
        }
    }

    /** True for the questions this policy answers as earnings questions (also used to route them). */
    fun isEarningsQuestion(prompt: String): Boolean =
        containsAny(prompt.trim().lowercase(Locale.ROOT), "دخل", "ربح", "كسب", "صافي", "أجرة", "إيراد", "مصروف", "فلوس")

    private fun earningsReply(rideHistory: List<RideHistoryRecord>?, nowEpochMillis: Long): String {
        if (rideHistory == null) {
            return "بيانات الدخل والرحلات والمصروفات غير متصلة في هذه النسخة. مش هخمن أرقام أو أديك قرار مالي من غير بيانات ومعادلات معتمدة."
        }
        val lines = RideHistoryFacts.describe(RideHistoryFacts.windows(rideHistory, nowEpochMillis))
        if (lines.isEmpty()) {
            return "مفيش رحلات مكتملة مسجلة في سجلك لسه، فمش هقدر أحسب دخل. سجّل رحلاتك المكتملة مع تكاليفها الفعلية في سجل الرحلات وهحسب لك الصافي والمتوسط."
        }
        return buildString {
            append("ده اللي عندي من رحلاتك المسجلة يدويًا (حساب محلي على جهازك):\n")
            lines.forEach { append("- ").append(it).append('\n') }
            append("الصافي = الدفع الفعلي − الوقود − الصيانة − التكاليف الأخرى. الرحلة اللي تكاليفها ناقصة مش بتدخل في الصافي، ومفيش أرقام تانية من عندي.")
        }
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any(text::contains)
}
