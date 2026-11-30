# FC-003 — مصفوفة خيارات Backend وقاعدة البيانات والاستضافة

- Issue الأصل: #4؛ قرار Human Director وتدقيق التنفيذ: #54.
- الحالة: **PARTIALLY_APPROVED** — Neon وSnapDeploy معتمدان مبدئيًا؛ تفاصيل التشغيل والتكلفة والخصوصية ما زالت محكومة بالبوابات.
- تاريخ التدقيق: 2026-11-30.
- النطاق: توثيق فقط؛ لا اشتراكات أو أسرار أو نشر.

## القرار البشري

| الطبقة | القرار |
|---|---|
| قاعدة البيانات | Neon PostgreSQL؛ مشروع Fleet Commander مستقل فقط |
| الاستضافة | SnapDeploy؛ دون ربط GitHub حتى مراجعة أثر OAuth والنشر |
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

**INFERRED:** يمكن استخدام الطبقتين المجانيتين لتجربة متقطعة فقط؛ لا ضمان لتوفر API طوال الشيفت. لا توجد تكلفة تشغيل كلية مؤكدة قبل قياس الحمل. لا اشتراك دون موافقة منفصلة.

## ملاحظات الأدلة

- صفحة Neon Plans المحدثة 2026-11-24 وصفحة Free quotas المحدثة 2026-11-03 تعرضان 1 GB؛ نتيجة بحث أقدم عرضت 0.5 GB. نعتمد الصفحات الرسمية الأحدث مؤقتًا مع إعادة التحقق في Console قبل provisioning.
- نقل البيانات خارج مصر قد يستلزم مراجعة قانونية بموجب قانون 151/2020؛ التطبيق على كابتن فردي UNKNOWN، ولا يقدم هذا المستند رأيًا قانونيًا.
- SnapDeploy GitHub integration يثبت webhook ويطلق build عند الربط؛ كل push للفرع المتصل قد يطلق deploy. يجب عدم ربط main.

## اختبارات ما قبل التشغيل

كل الاختبارات أدناه NOT_RUN: صلاحية Neon، بناء backend من مجلد backend، بدء Fastify، health endpoint، اتصال PostgreSQL عبر TLS، pooling، migrations، backup/restore، latency من القاهرة، وفاتورة أسبوع تجريبي.

## الحالة

لا مشروع Neon جديد، لا ربط SnapDeploy، لا أسرار، لا deploy، لا شراء. راجع docs/a1/FC_INFRA_COMPATIBILITY_AUDIT_AR.md وIssue #54.