package com.mosaabai.fleetcommander.core

import java.util.Locale

/**
 * Deterministic safety boundary for the first native slice.
 * It deliberately does not calculate money, read platform data, or execute operations.
 */
object AssistantPolicy {
    fun reply(prompt: String): String {
        val text = prompt.trim()
        if (text.isEmpty()) {
            return "اكتب سؤالك الأول، أو استخدم زر الصوت بعد مراجعة صلاحية الميكروفون."
        }

        val normalized = text.lowercase(Locale.ROOT)
        return when {
            containsAny(normalized, "دخل", "ربح", "كسب", "صافي", "أجرة", "إيراد", "مصروف", "فلوس") ->
                "بيانات الدخل والرحلات والمصروفات غير متصلة في هذه النسخة. مش هخمن أرقام أو أديك قرار مالي من غير بيانات ومعادلات معتمدة."

            containsAny(normalized, "اقبل", "أقبل", "ارفض", "سيب", "الغ", "ألغي", "ابدأ الشيفت", "اقفل الشيفت") ->
                "تنفيذ أو قبول أو رفض الرحلات غير مفعّل. لم أضغط أي زر ولم أغيّر أي سجل؛ القرار والتنفيذ يظلان تحت تحكمك."

            containsAny(normalized, "زحمة", "الطلب", "منطقة", "أروح", "اروح", "أقرب", "مناطق") ->
                "مفيش مصدر طلب أو زحام حي متصل حاليًا، ومفيش تتبع موقع شغال. أقدر أشرح طريقة تقييم المنطقة، لكن مش هقدم توقعًا على إنه مباشر."

            else ->
                "أنا نواة Fleet Commander المحلية. أقدر أوضح حدود النسخة وطريقة استخدامها، لكن لسه مفيش نموذج ذكاء حي أو بيانات تشغيل متصلة. أي معلومة محتاجة بيانات فعلية هقولك إنها غير متاحة بدل ما أخمن."
        }
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any(text::contains)
}
