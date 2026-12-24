package com.mosaabai.fleetcommander.core

import java.util.Locale

/**
 * Deterministic local captain assistant.
 * Never invents money, demand, GPS, or platform data.
 * Never claims to execute ride actions.
 * Used when no live LLM model is activated, and as the safety baseline.
 */
object AssistantPolicy {
    fun reply(prompt: String): String {
        val text = prompt.trim()
        if (text.isEmpty()) {
            return "اكتب سؤالك، أو استخدم الصوت بعد التأكد من صلاحية الميكروفون. أنا القائد المحلي: أوضح الحدود وأوجّهك بدون أرقام مخترعة."
        }

        val normalized = text.lowercase(Locale.ROOT)
        return when {
            isFinancial(normalized) ->
                "بيانات الدخل والرحلات والمصروفات غير متصلة تلقائيًا في هذه النسخة. مش هخمن أرقام أو أديك قرار مالي من غير بيانات ومعادلات معتمدة منك. سجّل الشيفت والرحلات يدويًا من الشاشات، وبعدين اسأل على أساس اللي محفوظ محليًا."

            isExecution(normalized) ->
                "تنفيذ أو قبول أو رفض الرحلات غير مفعّل. لم أضغط أي زر ولم أغيّر أي سجل؛ القرار والتنفيذ يظلان تحت تحكمك فقط."

            isDemandOrZone(normalized) ->
                "مفيش مصدر طلب أو زحام حي متصل حاليًا، ومفيش توقع سوق مدعوم كحقيقة. أقدر أوضح طريقة تقييم المنطقة (مسافة فاضية، وقت، هدف الشيفت، جودة الإشارة) لكن مش هقدم توقعًا على إنه مباشر."

            isShift(normalized) ->
                "الشيفت المحلي موجود كسجل على الجهاز. ابدأ/اقفل الشيفت من شاشة الشيفت، وراجع المسافة والوقت هناك. أنا مش هخمّن هدفك أو صافيك من غير أرقام أنت دخلتها أو المحرك حسبها من بياناتك."

            isOffer(normalized) ->
                "العروض تظهر من الإشعارات/إمكانية الوصول بعد موافقتك الصريحة، وتُحفظ مشفّرة محليًا. التقييم الاقتصادي يظهر في لوحة العروض عند اكتمال المدخلات؛ مش هقبل أو أرفض عنك، ومش هخمن أجرة ناقصة."

            isModelOrLlm(normalized) ->
                "لتفعيل الذكاء الحي: افتح الإعدادات → أدخل مفتاح Groq أو Gemini على الخطة المجانية فقط → احفظ لاكتشاف الكتالوج → أكّد Free-tier → اختبر نموذجًا ثم فعّله. بدون ذلك أرد محليًا فقط، ولن تُرسل رسائلك لأي مزود."

            isPrivacy(normalized) ->
                "المحادثة المحلية مشفرة على الجهاز. عند تفعيل نموذج خارجي يُرسل السؤال الحالي فقط (بدون سجل سابق وبدون موقع/عروض/شيفت). Gemini Free قد تستخدم المدخلات لتحسين المنتج؛ Groq قد تحتفظ بالمدخلات لفترة محدودة — راجع لوحة المزود."

            isHelp(normalized) ->
                "أنا نواة Fleet Commander. أوجّهك في: الشيفت المحلي، حدود العروض، تفعيل النموذج المجاني، والخصوصية. لا أقرأ Uber/DiDi مباشرة، لا أنفّذ قبول/رفض، ولا أخترع دخل أو طلب. اسأل بجملة واضحة عما تحتاجه."

            else ->
                "أنا القائد المحلي. أقدر أوضح حدود النسخة وطريقة الاستخدام، لكن لسه مفيش نموذج ذكاء حي مفعّل أو بيانات تشغيل كاملة في هذا الرد. أي معلومة محتاجة بيانات فعلية هقولك إنها غير متاحة بدل ما أخمن. لتفعيل الذكاء الحي راجع إعدادات المزود (مفتاح Free فقط)."
        }
    }

    private fun isFinancial(text: String): Boolean =
        containsAny(text, "دخل", "ربح", "كسب", "صافي", "أجرة", "إيراد", "مصروف", "فلوس", "عمولة", "ربحانة")

    private fun isExecution(text: String): Boolean =
        containsAny(text, "اقبل", "أقبل", "ارفض", "سيب", "الغ", "ألغي", "ابدأ الشيفت", "اقفل الشيفت", "اضغط")

    private fun isDemandOrZone(text: String): Boolean =
        containsAny(text, "زحمة", "الطلب", "منطقة", "أروح", "اروح", "أقرب", "مناطق", "تموضع", "إعادة تموضع")

    private fun isShift(text: String): Boolean =
        containsAny(text, "شيفت", "وردية", "هدف اليوم", "هدف الشيفت", "وقت الشيفت")

    private fun isOffer(text: String): Boolean =
        containsAny(text, "عرض", "عروض", "رحلة جاية", "أوردر", "order")

    private fun isModelOrLlm(text: String): Boolean =
        containsAny(text, "نموذج", "ذكاء", "groq", "gemini", "مفتاح", "api", "كتالوج", "llm")

    private fun isPrivacy(text: String): Boolean =
        containsAny(text, "خصوصية", "بياناتي", "تتبعت", "ترفع", "مزود", "google", "تشفير")

    private fun isHelp(text: String): Boolean =
        containsAny(text, "مساعدة", "ايه تقدر", "ماذا تستطيع", "ازاي استخدم", "كيف استخدم", "help")

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any(text::contains)
}
