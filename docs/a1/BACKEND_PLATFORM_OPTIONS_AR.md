# FC-003 — مصفوفة خيارات Backend وقاعدة البيانات والاستضافة

- Issue الأصل: #4؛ قرار Human Director وتدقيق التنفيذ: #54.
- الحالة: **BLOCKED** — Neon وSnapDeploy كانا اتجاهًا مبدئيًا، لكن التوجيه الأحدث يفرض مصر + ميزانية صفر، والأدلة الرسمية الحالية لا تحقق هذا الشرط.
- تاريخ التدقيق: 2026-11-30.
- النطاق: توثيق فقط؛ لا اشتراكات أو أسرار أو نشر.

## القرار البشري — تاريخي ومقيّد بالتوجيه الأحدث

كان قرار 2026-11-30 الأولي هو Neon PostgreSQL + SnapDeploy. ثم سُجل توجيه أحدث في Issue #54: **الاستضافة وقاعدة البيانات داخل مصر، والميزانية التشغيلية صفر**. هذا التوجيه الأحدث يحكم الاختيار؛ لذلك لا تُعامل Neon/SnapDeploy كخيار معتمد للتشغيل أو تخزين بيانات حقيقية.

| الطبقة | القرار |
|---|---|
| قاعدة البيانات | Neon PostgreSQL كان الاتجاه الأولي؛ **موقوف حاليًا** لأن قائمة المناطق الحالية لا تتضمن مصر |
| الاستضافة | SnapDeploy كان المرشح الأولي؛ **مرفوض للهدف الجغرافي الحالي** لأن موقعه المعلن AWS US-East |
| Backend runtime | غير محسوم في قرار البنية؛ Node/Fastify موجود في مسار التطوير وليس جاهزًا للإنتاج |

## مقارنة الخيارات الحالية

| العنصر | VERIFIED | UNKNOWN / بوابة |
|---|---|---|
| SnapDeploy runtime | Node 18/20/22 وFastify وVite مدعومة؛ monorepo root directory قابل للتحديد | build وتشغيل مشروعنا لم يُختبرا |
| Neon | PostgreSQL مُدارة؛ Free وLaunch موصوفتان رسميًا | إنشاء مشروع مستقل وصلاحياته لم تُختبر |
| GitHub | موصل المستودع يملك admin/push/pull | SnapDeploy OAuth غير متصل وغير مفحوص |
| Backend في main | backend/package.json يعلن Node >=22.18 | لا start script معلن؛ النواة بلا HTTP/DB |

## حدود التكلفة

- Neon Free: $0؛ 100 CU-hours/project/month؛ 1 GB storage/project؛ 5 GB public transfer/project/month؛ حتى 10 branches؛ compute scale-to-zero بعد 5 دقائق.
- Neon Launch: $0.106/CU-hour؛ $0.35/GB-month؛ أول 500 GB نقل مشمولة ثم $0.10/GB؛ branch إضافي $1.50/month.
- SnapDeploy Free: $0؛ 4 containers كحد أقصى؛ Small 512 MB/0.25 vCPU؛ 100 container-hours شهريًا مشتركة؛ 10 deploys/day؛ نوم بعد نحو 15 دقيقة؛ بلا persistent disk أو custom domain أو WebSockets.
- SnapDeploy Always-On: Small $12/month؛ Medium $25/month؛ Large $45/month.
- Sprint Pack: $1/24h، غير مسترد؛ لا شراء.

**VERIFIED:** SnapDeploy يعلن أن حاوياته تعمل في AWS US-East، وأن Free ينام بعد 15 دقيقة ولا يملك persistent disk؛ Always-On يبدأ من $12 شهريًا. Neon يعلن 8 مناطق AWS لا تشمل مصر، وFree يستخدم scale-to-zero. بناءً على ذلك، لا يحقق أي منهما شرط «داخل مصر + صفر تكلفة + توافر مستمر». لا provisioning أو ربط أو نقل بيانات.
 
**UNKNOWN:** البديل الذي يحقق جميع القيود؛ لا يوجد خيار مؤهل مثبت بعد.

## ملاحظات الأدلة

- صفحة Neon Plans المحدثة 2026-11-24 وصفحة Free quotas المحدثة 2026-11-03 تعرضان 1 GB؛ نتيجة بحث أقدم عرضت 0.5 GB. نعتمد الصفحات الرسمية الأحدث مؤقتًا مع إعادة التحقق في Console قبل provisioning.
- نقل البيانات خارج مصر قد يستلزم مراجعة قانونية بموجب قانون 151/2020؛ التطبيق على كابتن فردي UNKNOWN، ولا يقدم هذا المستند رأيًا قانونيًا.
- SnapDeploy GitHub integration يثبت webhook ويطلق build عند الربط؛ كل push للفرع المتصل قد يطلق deploy. يجب عدم ربط main.

## اختبارات ما قبل التشغيل

كل الاختبارات أدناه NOT_RUN: صلاحية Neon، بناء backend من مجلد backend، بدء Fastify، health endpoint، اتصال PostgreSQL عبر TLS، pooling، migrations، backup/restore، latency من القاهرة، وفاتورة أسبوع تجريبي.

## الحكم وفق التوجيه الأحدث

- SnapDeploy: **غير مطابق** للإقامة داخل مصر (AWS US-East)؛ Free غير دائم، وAlways-On مدفوع.
- Neon: **غير مطابق** للإقامة داخل مصر وفق قائمة AWS regions الرسمية الحالية؛ Free لا يضمن compute دائمًا.
- لا يوجد حاليًا مزود مستضيف/قاعدة بيانات معتمد يحقق مصر + صفر تكلفة + persistence + backup/restore + تشغيل الشيفت.
- لا تُعامل هذه النتيجة على أنها إثبات لعدم وجود أي بديل؛ البحث عن بدائل محلية ما زال **NOT_RUN / UNKNOWN**.

## الحالة

لا مشروع Neon جديد، لا ربط SnapDeploy، لا أسرار، لا deploy، لا شراء. راجع docs/a1/FC_INFRA_COMPATIBILITY_AUDIT_AR.md وIssue #54.