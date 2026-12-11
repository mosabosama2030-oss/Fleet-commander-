# FC-ADVISOR-03 — حارس سياق المستشار وملخص الأولويات

## الحالة والنطاق
- Issue: #93.
- الفرع: `agent/CHATGPT-1/FC-ADVISOR-03`.
- الأساس: FC-ADVISOR-02، commit `1305af7105e1f7ec6231a2250f4d808039efcc84` (PR #92، ما زال Draft).
- الوحدة: `backend/src/intelligence/advisor-briefing.ts`.
- التنفيذ Pure / deterministic؛ لا ساعة أو شبكة أو GPS أو تخزين أو نموذج لغوي أو API منصة.

## 1. Runtime Context Guard
الدالة العامة `buildAdvisorBriefing(input: unknown)` لا تثق في أنواع TypeScript وقت التشغيل، وتتحقق من:

- كائن الإدخال الأساسي: مفاتيح معروفة فقط، وخصائص own data properties فقط؛ ترفض getters/setters وحقولًا غير معروفة.
- حالة السائق والوردية: القيم المحصورة المعتمدة في عقد FC-ADVISOR-02.
- نتيجة العرض: تركيب rejected/evaluated/blocked، أسباب القرار، رموز أخطاء الإدخال، ومفاتيح المقاييس.
- المقاييس: أعداد صحيحة آمنة غير سالبة للحقول التجميعية، وحقول الأساس الحسابي معروفة، وزمن موجب.
- المصفوفات: كثيفة ومحدودة الطول دون holes أو خصائص إضافية.

**الفشل الآمن:**
- `driving` أو `unknown` ينتج بطاقة سلامة واحدة، `mode=safety_only`، و`canInteract=false` و`nextAction=null`.
- سياق غير صالح أو مفقود أو غير متسق ينتج `context_rejected` وبطاقة سلامة واحدة.
- لا يحاول المستشار إصلاح البيانات بالتخمين ولا يعيد تفسير نتيجة WAIT كقرار آخر.

هذا تحقق بنيوي للمدخلات، وليس إثباتًا تشفيريًا لمصدر البيانات أو لصلاحية اعتماد السياسة. يجب على المستدعي عدم تمرير نتيجة غير موثوقة على أنها قرار خادم موثوق.

## 2. Priority Briefing
الخرج يجمع:
- `status`: `safety_only` أو `context_rejected` أو `action_required` أو `informational`.
- `mode` و`canInteract`.
- `priority` و`headline` و`summary` و`nextAction`.
- `evidence` والبطاقات الأصلية بعد التحقق.

ترتيب الأولوية: `critical > high > normal > info`. عند التعادل يحتفظ بالبطاقة الأولى في تسلسل المستشار. لا يعاد ترتيب البطاقات نفسها؛ يحدد أعلى عنصر فقط العنوان والملخص والخطوة التالية.

نتيجة `ACCEPT` أو `SKIP` تبقى وصفًا لنتيجة محرك قواعد غير مفعّلة تشغيليًا؛ هذه الوحدة لا تنفذ قبولًا أو تخطيًا ولا تعطي أوامر لتطبيقات النقل.

## 3. الحدود المالية والتشغيلية
- لا تعديل على DEC-03 أو عتبات الأجرة أو الوقود أو العمولة.
- `knownContributionPerHourMinor` يظل مساهمة معروفة وفق أساس حساب محدود، وليس صافي ربح أو دخلًا فعليًا بالساعة.
- لا إضافة سياسة إنتاجية أو مصادقة اعتماد جديدة؛ حقول الاعتماد الوصفية في المحرك ليست توقيعًا تشفيريًا.
- لا قراءة إشعارات أو شاشة أو OCR أو Accessibility أو GPS أو تكامل Uber/DiDi.
- لا LLM أو مزود خارجي أو مفتاح API أو خدمة مدفوعة أو DB أو نشر.

## 4. الاختبارات
ملف الاختبار: `backend/test/advisor-briefing.test.ts`.

يغطي: null / unknown driver state / driving safety gate / invalid shift / unknown keys / accessor properties / malformed offer / invalid metrics / WAIT / rejected intake / ACCEPT caveat / fatigue priority / determinism / no mutation.

أوامر التحقق في مجلد `backend`:
- `npm test`
- `npm run typecheck`

الحالة في هذا التوثيق لا تعني أن الاختبارات نُفذت محليًا. يجب تسجيل نتائج GitHub Actions على SHA النهائي لهذا الفرع قبل اعتبار الحزمة FIXED_AND_TESTED. اختبارات الهاتف وواجهة Web ليست ضمن هذه الحزمة.

## تصنيف الدليل
- VERIFIED: عقود FC-ADVISOR-01 وFC-ADVISOR-02 هي أساس الدخل والمخرجات.
- PROPOSED: حارس وقت التشغيل وواجهة الملخص هما تحسين هذه الحزمة.
- UNKNOWN: أصالة مصدر بيانات السائق والوردية ونتيجة العرض عند حدود الاستدعاء؛ لا يوفر هذا الحارس إثبات مصدر.
- NOT_RUN: اختبار جهاز فعلي أو تكامل مع تطبيق نقل.
