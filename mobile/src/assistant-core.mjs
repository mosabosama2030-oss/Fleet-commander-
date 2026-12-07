const OPERATIONAL_TERMS = /(?:شيفت|رحل|مصروف|دخل|إيراد|مركب|عداد|تحويل|تسوي|صافي|ربح|حالة العمل)/u;
const COMMAND_TERMS = /(?:ابدأ|بدء|انه|إنه|اقفل|سجل|أضف|الغ|إلغاء)/u;
const DATA_QUERY_TERMS = /(?:بيانات|متصل|حسابي|سجلي|معلوماتي|اليوم|أرباح|أجرة|إجمالي|دخل|إيراد|مصروف|صافي|ربح|عداد|حالة الشيفت|حالة الوردية)/u;
const HOW_TO_TERMS = /(?:كيف|طريقة|استخدم|أستخدم|أعمل|اعمل|ابدأ|أبدأ)/u;

/** @typedef {"idle" | "checking" | "listening" | "processing" | "speaking" | "unsupported" | "permission-denied" | "error"} VoiceState */

/** @param {VoiceState} state @returns {VoiceState} */
export function voiceStateAfterRecognitionEnd(state) {
  return state === "listening" || state === "processing" ? "idle" : state;
}

/** @param {string | undefined} code @returns {"permission-denied" | "error"} */
export function voiceStateAfterRecognitionError(code) {
  return code === "not-allowed" ? "permission-denied" : "error";
}

/** @param {string} text */
export function safeAssistantReply(text) {
  const normalized = text.trim().toLocaleLowerCase("ar-EG");
  if (!normalized) {
    return "اكتب سؤالك أو استخدم الميكروفون، ثم راجع النص قبل المتابعة.";
  }

  if (COMMAND_TERMS.test(normalized) && OPERATIONAL_TERMS.test(normalized)) {
    return "وصل طلبك، لكن تنفيذ الشيفتات والرحلات والمصروفات غير موصول في هذه النسخة. لم يبدأ أو يتغير أي سجل.";
  }

  if (/(?:حسابي|سجلي|معلوماتي|بياناتي|متصل)/u.test(normalized)) {
    return "لا تتصل هذه النسخة بحساب أو بيانات أسطول حقيقية، ولا تحفظ سجل محادثة دائمًا. لم يُنفذ أي إجراء.";
  }

  if (DATA_QUERY_TERMS.test(normalized)) {
    return "لا أستطيع عرض أو تأكيد بيانات تشغيلية في هذه النسخة؛ لا يوجد اتصال بسجل الشيفتات أو الرحلات. لم يُنفذ أي إجراء. راجع البيانات من مصدرها المعتمد.";
  }

  if (HOW_TO_TERMS.test(normalized)) {
    return "يمكنك الكتابة أو تجربة الميكروفون بعد توفر التعرف العربي المحلي على جهازك. هذه نسخة واجهة أولية فقط؛ لا تنفذ عمليات ولا تتصل ببيانات حقيقية.";
  }

  return "أستطيع استقبال سؤالك نصًا أو صوتًا، لكن الردود هنا إرشادية محدودة وليست ذكاءً اصطناعيًا متصلًا. لا توجد بيانات أسطول حية، لذلك لن أخمّن أرقامًا أو حالة تشغيل.";
}

/** @param {string | undefined} code */
export function speechErrorMessage(code) {
  switch (code) {
    case "not-allowed":
      return "لم يُمنح إذن الميكروفون أو التعرف الصوتي. يمكنك المتابعة بالكتابة.";
    case "language-not-supported":
      return "التعرف العربي المحلي غير متاح على هذا الجهاز. لم نرسل الصوت لخدمة بديلة؛ استخدم الكتابة.";
    case "service-not-allowed":
      return "خدمة التعرف المحلي غير متاحة. لم نستخدم خدمة بديلة؛ استخدم الكتابة.";
    case "no-speech":
    case "speech-timeout":
      return "لم يصل كلام واضح. حاول مرة أخرى أو اكتب سؤالك.";
    case "audio-capture":
    case "interrupted":
      return "تعذر استخدام الميكروفون الآن. تحقق من إعدادات الجهاز أو استخدم الكتابة.";
    case "network":
      return "تعذر إكمال التعرف على الجهاز. لم يُحفظ التسجيل؛ يمكنك المتابعة بالكتابة.";
    case "busy":
    case "too-many-requests":
      return "خدمة التعرف مشغولة مؤقتًا. انتظر قليلًا أو استخدم الكتابة.";
    case "aborted":
      return "تم إيقاف الاستماع.";
    default:
      return "تعذر التعرف على الكلام. استخدم الكتابة أو حاول مرة أخرى.";
  }
}

/** Requires an exact Egyptian Arabic locale match, not merely a supported locale. @param {readonly string[]} locales */
export function hasInstalledEgyptianArabic(locales) {
  return locales.some((locale) => locale.trim().replaceAll("_", "-").toLowerCase() === "ar-eg");
}
