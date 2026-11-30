# FC-INFRA-02 — تدقيق التوافق والصلاحيات والتكلفة (2026-11-30)

## الخلاصة

**VERIFIED:** MOSAAB اعتمد مبدئيًا Neon كقاعدة بيانات وSnapDeploy كاستضافة. الاختيار متوافق تقنيًا على مستوى دعم PostgreSQL وNode/Fastify/Vite، لكنه لا يعني أن نسخة Fleet Commander الحالية جاهزة للنشر.

**BLOCKERS:** لا توجد صلاحية SnapDeploy موثقة أو ربط GitHub، لا يوجد مشروع Neon مستقل، ولا يوجد إذن نشر/شراء. كما أن الخدمة الخلفية في main ليست بعد خادم HTTP/production كاملًا.

## التوافق الفني

| العنصر | الدليل | النتيجة |
|---|---|---|
| Node runtime | SnapDeploy يدعم Node 18/20/22؛ backend/package.json يعلن >=22.18 | VERIFIED — Node 22 متوافق |
| Framework | SnapDeploy يسرد Fastify وVite ضمن المدعوم | VERIFIED — دعم المنصة معلن |
| Monorepo | SnapDeploy يسمح بتحديد root directory لكل تطبيق | VERIFIED — يمكن توجيه backend إلى backend/ |
| PostgreSQL | Neon يوفر PostgreSQL وconnection string | VERIFIED — توافق بروتوكولي متوقع |
| Runtime secret | SnapDeploy يدعم runtime env vars ولا يضمّنها في bundle العام | VERIFIED — DATABASE_URL يجب أن يبقى runtime-only |
| تشغيل Backend الحالي | backend/package.json لا يحتوي start؛ نواة main موصوفة بلا HTTP/DB | VERIFIED — غير جاهز للنشر الآن |
| اتصال فعلي | لا يوجد مشروع Neon مستقل ولا deploy/connection test | UNKNOWN / NOT_RUN |

## التكلفة

### Neon Free
- $0 شهريًا.
- 100 CU-hours لكل مشروع شهريًا.
- 1 GB PostgreSQL storage لكل مشروع؛ 20 GB حد حسابي إجمالي منشور.
- 5 GB public network transfer لكل مشروع شهريًا.
- 10 فروع للمشروع.
- scale-to-zero بعد 5 دقائق.
- عند بلوغ حد compute أو egress قد يتوقف compute حتى التجديد أو الترقية.

### Neon Launch
- $0.106 لكل CU-hour.
- $0.35 لكل GB-month تخزين.
- 500 GB نقل عام مشمول؛ ثم $0.10/GB.
- فرع زائد $1.50/branch-month.
- لا حد أدنى شهري معلن.

### SnapDeploy Free
- $0؛ حتى 4 حاويات.
- 512 MB RAM / 0.25 vCPU.
- 100 container-hours شهريًا مشتركة على مستوى الحساب.
- 10 deploys/day (5 لكل 12 ساعة).
- نوم بعد نحو 15 دقيقة خمول؛ الاستيقاظ نحو 60 ثانية عبر زيارة متصفح.
- لا persistent disk؛ لا custom domain أو WebSockets على Free.
- الخدمات الآلية لا توقظ الحاوية النائمة.

### SnapDeploy Always-On
- Small: $12/شهر لكل حاوية (512 MB / 0.25 vCPU).
- Medium: $25/شهر (2 GB / 1 vCPU).
- Large: $45/شهر (4 GB / 2 vCPU).
- Sprint Pack: $1 لمرة واحدة لمدة 24 ساعة؛ غير مسترد.

**INFERRED:** تجربة أولية متقطعة قد تبدأ دون تكلفة باستخدام الطبقتين المجانيتين، لكن خدمة قيادة أثناء الشيفت لا ينبغي اعتبارها موثوقة مع نوم SnapDeploy ونفاد 100 ساعة. لا تشتري Always-On قبل قياس الاستخدام وموافقة صريحة.

## اختلاف بيانات Neon

نتيجة بحث قديمة لصفحة Neon Plans عرضت 0.5 GB، بينما النسخة الرسمية المفتوحة والمحدّثة 2026-11-24، وصفحة Free Quotas المحدّثة 2026-11-03، تعرضان 1 GB لكل مشروع و20 GB إجماليًا. نعتمد المعلومة الأحدث في هذا التقرير مع إعادة التحقق من Console قبل الإنشاء.

## الصلاحيات

- GitHub: VERIFIED — صلاحيات admin/push/pull على المستودع.
- Neon: VERIFIED — ADMIN على مشروع Omarai الحالي فقط؛ لا يثبت ذلك وجود مشروع Fleet Commander أو قرار استخدامه. ممنوع استخدام مشروع Omarai.
- Neon project creation: UNKNOWN — لم تُختبر.
- SnapDeploy account permission, billing state, GitHub OAuth grant: UNKNOWN — لم يتم الدخول أو الربط.
- SnapDeploy يطلب OAuth scope repo؛ الربط يثبت webhook ويطلق أول build، وكل push للفرع المرتبط يعيد النشر. لهذا لا تربط main أو staging قبل الموافقة المحددة.

## المخاطر والبوابات

1. مراجعة قانونية لنقل بيانات الموقع/الدخل خارج مصر بموجب قانون 151/2020 ولائحته؛ UNKNOWN، لا يصدر هذا التقرير رأيًا قانونيًا.
2. اعتماد قرارات المال والموقع والاحتفاظ والعملة قبل تشغيل الوظائف ذات الصلة.
3. تحديد staging branch معزول وعدم ربط main.
4. تأكيد صلاحيات SnapDeploy وNeon المستقلة ومراجعة الفوترة.
5. إضافة نقطة تشغيل production وstart script وhealth check إلى Backend، ثم اختبار اتصال Neon/pooling/migrations في بيئة تجريبية بعد موافقة.
6. وضع سقف إنفاق وتنبيهات ونسخ احتياطي واختبار استعادة.
7. موافقة MOSAAB المنفصلة قبل إنشاء الموارد أو إدخال الأسرار أو النشر أو الدفع.

## الحالة الفعلية

- Neon project: NOT_CREATED.
- SnapDeploy linked repository/container: NOT_LINKED.
- Deploy: NOT_RUN.
- Secrets / migrations / production settings: NOT_RUN.
- Paid services: NOT_PURCHASED.
- Tests: NOT_RUN — توثيق فقط.

## المصادر الرسمية

- https://snapdeploy.dev/docs/supported-technologies
- https://snapdeploy.dev/docs/free-tier
- https://snapdeploy.dev/docs/github
- https://snapdeploy.dev/docs/environment-variables
- https://snapdeploy.dev/pricing
- https://neon.com/docs/introduction/plans
- https://neon.com/docs/introduction/free-plan-limits-and-quotas
