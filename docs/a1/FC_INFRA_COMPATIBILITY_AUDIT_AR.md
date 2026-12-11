# FC-INFRA-02 — تدقيق التوافق والصلاحيات والتكلفة (تحديث 2026-12-03)

## الخلاصة

**VERIFIED:** MOSAAB اعتمد مبدئيًا Neon وSnapDeploy في 2026-11-30، ثم سُجل توجيه أحدث في Issue #54 يفرض موقع الاستضافة داخل مصر والميزانية صفر. وفق صفحات المزودين الرسمية المحدثة حاليًا، Neon لا يعرض منطقة مصر ضمن مناطقه القابلة لإنشاء المشاريع، وSnapDeploy يصرح أن حاوياته على AWS US-East. لذلك الاتجاه المبدئي **غير مطابق حاليًا لشرط الإطلاق**، رغم التوافق البروتوكولي.

**BLOCKERS:** لا توجد صلاحية SnapDeploy موثقة أو ربط GitHub، ولا يوجد إذن نشر/شراء أو تشغيل إنتاجي. يوجد الآن مشروع Neon مستقل `fleet-commander-free`، لكنه في Frankfurt خارج مصر، وقاعدة بياناته بلا جداول أو بيانات مستخدمين؛ لذلك لا يرفع حظر استخدامه للبيانات الحقيقية. ما زال شرط مصر + ميزانية صفر غير مستوفى، ولا توجد خدمة إنتاجية أو طبقة تخزين دائمة متصلة بـ`main`.

## التوجيه الحاكم الأحدث: مصر + ميزانية صفر (VERIFIED — 2026-11-30)

هذا القيد أحدث من قرار Neon/SnapDeploy المبدئي، وهو الحاكم:
- مكان الخادم وقاعدة البيانات داخل مصر.
- الميزانية التشغيلية صفر.
- Full scope، مع منع أي provisioning أو نقل بيانات أو خدمة مدفوعة دون موافقة منفصلة.

### تحقق جغرافي من صفحات المزودين الرسمية — 2026-12-01

- **Neon — VERIFIED:** صفحة Regions الرسمية (Last updated Nov 21, 2026) تسرد: AWS US East (N. Virginia)، US East (Ohio)، US West (Oregon)، Europe (Frankfurt)، Europe (London)، Asia Pacific (Singapore)، Asia Pacific (Sydney)، South America (São Paulo). **لا توجد مصر ضمن المناطق الثماني المعروضة.** صفحة المنطقة: https://neon.com/docs/introduction/regions
- **SnapDeploy — VERIFIED:** صفحة About تقول صراحة إن الحاويات تعمل على AWS US-East. **لا يطابق موقع الاستضافة داخل مصر.** https://snapdeploy.dev/about
- **SnapDeploy Free — VERIFIED:** 100 container-hours شهريًا، نوم بعد نحو 15 دقيقة، ولا persistent disk؛ scripts وCI والنداءات الآلية لا توقظ الحاوية النائمة. https://snapdeploy.dev/docs/free-tier وhttps://snapdeploy.dev/docs/faq
- **SnapDeploy Always-On — VERIFIED:** Small يبدأ من $12/month لكل حاوية؛ يخالف ميزانية صفر. https://snapdeploy.dev/docs/faq
- **Neon Free — VERIFIED:** $0، لكن autosuspend/scale-to-zero والحصص الشهرية قائمة، فضلًا عن عدم وجود منطقة مصر وفق صفحة Regions.

### الاستنتاج التنفيذي

1. Neon + SnapDeploy لا يحققان شرط «داخل مصر» وفق الأدلة الرسمية الحالية. مشروع Neon الموجود بالفعل يبقى معزولًا بلا بيانات؛ لا تستخدمه لبيانات الكابتن أو التشغيل الحقيقي ولا تنقل بيانات إليه.
2. SnapDeploy Free لا يحقق تشغيلًا متصلًا موثوقًا على مدار الشيفت، والطبقة الدائمة مدفوعة.
3. لا يوجد بديل مصري مجاني مؤهل تم التحقق منه بعد؛ **UNKNOWN / NOT_RUN** وليس حكمًا بعدم وجوده.
4. لا يقدم هذا التقرير رأيًا قانونيًا حول نقل البيانات خارج مصر.
5. يلزم البحث عن مزود مصري أو استضافة ذات منطقة داخل مصر وقاعدة بيانات دائمة مجانية حقًا، مع إثبات النسخ الاحتياطي والاستعادة والتوافر قبل كتابة إعدادات الإنتاج.

## التوافق الفني

| العنصر | الدليل | النتيجة |
|---|---|---|
| Node runtime | SnapDeploy يدعم Node 18/20/22؛ backend/package.json يعلن >=22.18 | VERIFIED تقنيًا فقط؛ الموقع الجغرافي غير مطابق |
| Framework | SnapDeploy يسرد Fastify وVite ضمن المدعوم | VERIFIED — دعم المنصة معلن |
| Monorepo | SnapDeploy يسمح بتحديد root directory لكل تطبيق | VERIFIED — يمكن توجيه backend إلى backend/ |
| PostgreSQL | Neon يوفر PostgreSQL؛ قائمة regions الحالية لا تعرض مصر | VERIFIED — تقنيًا متوافق، جغرافيًا غير مطابق |
| Runtime secret | SnapDeploy يدعم runtime env vars ولا يضمّنها في bundle العام | VERIFIED — DATABASE_URL يجب أن يبقى runtime-only |
| تشغيل Backend الحالي | backend/package.json لا يحتوي start؛ نواة main موصوفة بلا HTTP/DB | VERIFIED — غير جاهز للنشر الآن |
| موقع Egypt + zero cost | لا توجد منطقة مصر في Neon regions ولا SnapDeploy (US-East)؛ Always-On مدفوع | BLOCKED وفق القيود الحالية |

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

**VERIFIED:** Free قد يتيح تجربة متقطعة، لكنه ليس حلًا لشرط مصر أو التشغيل الدائم. Always-On مدفوع ولا يوافق ميزانية صفر.

## اختلاف بيانات Neon

نتيجة بحث قديمة لصفحة Neon Plans عرضت 0.5 GB، بينما النسخة الرسمية المفتوحة والمحدّثة 2026-11-24، وصفحة Free Quotas المحدّثة 2026-11-03، تعرضان 1 GB لكل مشروع و20 GB إجماليًا. نعتمد المعلومة الأحدث في هذا التقرير مع إعادة التحقق من Console قبل الإنشاء.

## الصلاحيات

- GitHub: VERIFIED — صلاحيات admin/push/pull على المستودع.
- Neon: VERIFIED — ADMIN على مشروع Omarai ومشروع Fleet Commander منفصل؛ يمنع استخدام مشروع Omarai لهذا المنتج.
- Neon project: VERIFIED — `fleet-commander-free`، المعرّف `broad-pine-61718063`، أُنشئ 2026-12-01T22:09:33Z (2026-12-02 00:09 بتوقيت القاهرة)، على `aws-eu-central-1` (Frankfurt)، وحساب Neon يعرض خطة `free_v3`.
- Neon branch/database: VERIFIED — فرع `main` وقاعدة `fleet_commander` ومالكها `fleet_commander_owner`؛ لا توجد جداول أو Views مستخدمين حتى فحص 2026-12-03.
- Neon compute: VERIFIED — نقطة قراءة/كتابة واحدة بحد أقصى 0.25 CU، وكانت خاملة/معلّقة عند الفحص. الاستخدام المسجل: 0 bytes written و0 bytes transferred؛ لا يعني ذلك خلو المشروع من استهلاك compute.
- Neon production authorization: BLOCKED — وجود المشروع لا يوافق على نقل البيانات أو يخالف شرط الإقامة داخل مصر؛ لا تستخدمه ولا تستخرج DATABASE_URL أو تضعه في SnapDeploy.
- SnapDeploy account permission, billing state, GitHub OAuth grant: UNKNOWN — لم يتم الدخول أو الربط.
- SnapDeploy يطلب OAuth scope repo؛ الربط يثبت webhook ويطلق أول build، وكل push للفرع المرتبط يعيد النشر. لهذا لا تربط main أو staging قبل الموافقة المحددة.

## المخاطر والبوابات

1. لا تنقل بيانات الموقع/الدخل خارج مصر تحت القيد الحالي. أي استثناء يحتاج قرارًا بشريًا ومراجعة قانونية مستقلة بموجب قانون 151/2020؛ هذا التقرير لا يقدم رأيًا قانونيًا.
2. البحث عن خادم وقاعدة بيانات في مصر بميزانية صفر، وتوثيق التوافر والتخزين والنسخ الاحتياطي والاستعادة.
3. تحديد staging branch معزول وعدم ربط main.
4. تأكيد صلاحيات SnapDeploy وNeon المستقلة ومراجعة الفوترة.
5. لا تكتب DATABASE_URL أو migrations لـNeon قبل إثبات بديل مستوفٍ لشرط مصر؛ نقطة تشغيل Fastify التطويرية على PR #41 ليست خادمًا إنتاجيًا.
6. وضع سقف إنفاق وتنبيهات ونسخ احتياطي واختبار استعادة.
7. موافقة MOSAAB المنفصلة قبل إنشاء الموارد أو إدخال الأسرار أو النشر أو الدفع.

## مرشحو الاستضافة داخل مصر — بحث أولي (2026-12-01)

هذه أسماء **مرشحين للفحص** فقط؛ لا تعني موافقة أو إثباتًا أن كل بيانات Fleet Commander ستبقى داخل مصر. يلزم عقد/تأكيد مكتوب لموقع كل workload (API وPostgreSQL والنسخ الاحتياطي والسجلات)، ودعم Node 22/Fastify وPostgreSQL، والتكلفة الكاملة، وSLA وBackup/Restore.

| المرشح | الدليل الرسمي المتاح | ما لم يثبت / القرار الحالي |
|---|---|---|
| **Telecom Egypt / WE Business** | يعرض Data Center co-location وDedicated Hosting وIaaS وShared Hosting. صفحة IaaS تقول إن المنصة مستضافة في مراكز بيانات معتمدة؛ صفحة Dedicated Hosting تعرض إدارة خوادم وتوافر شبكة 99.9%. صفحة Shared Hosting تعرض Basic Linux بسعر 225 جنيهًا سنويًا و500MB/3GB. | السعر الظاهر يخص Shared Hosting، وليس دليلًا على Node/Fastify أو PostgreSQL أو VPS؛ لا توجد أسعار عامة معروضة لـIaaS/Dedicated. **ليس حل API صالحًا أو مجانيًا مثبتًا.** |
| **Link Data Center** | صفحة VPS الرسمية تعرض Linux/Windows وroot access، وتذكر أن السعر يبدأ من 329 جنيهًا شهريًا؛ وسجل مراكز البيانات المصري يذكر موقعين في الدقي والقاهرة الجديدة وخدمات Colocation/Virtualization. | سعر VPS المعلن مدفوع، فيخالف ميزانية صفر. موقع البيانات الفعلي للخدمة المختارة، PostgreSQL managed، Backup/Restore وSLA تحتاج تأكيدًا. |
| **Vodafone Egypt Business Cloud** | صفحة فودافون الرسمية تعرض Public Cloud وPrivate Cloud وColocation Hosting وتذكر مراكز بيانات بموقع ملائم في مصر؛ السجل المصري يذكر مركزين في 6 أكتوبر والقطامية. | لم يظهر سعر عام أو خطة مجانية؛ دعم Node/Fastify وPostgreSQL ومواقع النسخ الاحتياطية وشروط الإقامة تحتاج عرضًا مكتوبًا. |
| **Etisalat Misr Cloud** | سجل مراكز البيانات المصري يذكر مركزين في الجيزة والقرية الذكية وخدمات Colocation/Virtualization، ويشير إلى بوابة Etisalat Cloud. | البوابة لم تكن قابلة للقراءة في الفحص؛ أسعار IaaS/VPS وNode/PostgreSQL وموقع كل نسخة بيانات **UNKNOWN**. |
| **Raya Data Center** | سجل مراكز البيانات المصري يذكر مركزين في 6 أكتوبر والقاهرة الجديدة وخدمات Colocation/Virtualization. | الموقع الرسمي لم يستجب للفحص الحالي؛ أسعار VPS/IaaS وNode/PostgreSQL وSLA وBackup **UNKNOWN**. |

### حكم هذه الجولة

- **VERIFIED:** توجد شركات ومراكز بيانات داخل مصر تعرض خدمات استضافة/افتراضية وسحابة.
- **VERIFIED:** Link VPS يبدأ من 329 جنيهًا شهريًا؛ وهذا لا يوافق الميزانية صفر. WE Shared Basic بسعر 225 جنيهًا سنويًا لكنه لا يثبت قابلية تشغيل API Node أو قاعدة PostgreSQL.
- **UNKNOWN:** هل يقدم أي من المرشحين المذكورين خطة مجانية مستمرة ومناسبة لتشغيل Fastify وPostgreSQL داخل مصر مع تخزين دائم ونسخ احتياطي واستعادة.
- **PROPOSED:** ابدأ التحقق التجاري/الفني المكتوب مع WE Business وVodafone وLink Data Center، ثم Etisalat وRaya عند الحاجة؛ لا تنشئ حسابات أو تدفع أو ترسل بيانات حقيقية خلال هذه المرحلة.

### المصادر الأولية

- WE Business — [Data Center & Cloud Services](https://te.eg/en/web/te-business)، [IaaS](https://te.eg/en/web/te-business/virtual-private-servers)، [Dedicated Hosting](https://te.eg/en/web/te-business/dedicated-hosting)، [Shared Hosting والأسعار](https://te.eg/en/web/te-business/shared-hosting).
- Link Data Center — [VPS Hosting والأسعار](https://business.linkdatacenter.net/en/vps-hosting/)، [Virtual Machines](https://business.linkdatacenter.net/en/virtual-machine/)، [Hybrid Cloud](https://enterprise.linkdatacenter.net/en/hybrid-cloud-hosting/).
- Vodafone Egypt — [Cloud & Hosting](https://digitalstore.vodafone.com.eg/portal/ar/services/cloud&hosting).
- [سجل شركات الاستضافة ومراكز البيانات في مصر](https://fra.gov.eg/سجل-شركات-الاستضافة/).

## الحالة الفعلية

- Neon project: CREATED — مورد مستقل مجاني حاليًا، معزول وفارغ؛ المنطقة خارج مصر، ولا توجد جداول أو بيانات تشغيلية.
- Neon production/schema migration: NOT_RUN.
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
