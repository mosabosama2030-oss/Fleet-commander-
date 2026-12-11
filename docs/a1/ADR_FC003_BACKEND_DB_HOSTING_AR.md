# ADR-FC003 — Backend وقاعدة البيانات والاستضافة

- الحالة: **BLOCKED_BY_LATEST_HUMAN_CONSTRAINT — الاتجاه المبدئي Neon + SnapDeploy لا يحقق حاليًا شرط الاستضافة/البيانات داخل مصر بميزانية صفر وفق الأدلة العامة المتاحة. لا يوجد مزود معتمد للإنتاج.**
- Issue القرار والتدقيق: #54 (FC-INFRA-02).
- أصل المقارنة: #4 / PR #13 (مُدمج في main؛ لا يعني أن توصياته أصبحت قرارات بشرية).
- سلطة الاعتماد النهائي والدمج والنشر: MOSAAB وحده.

## القرار البشري المبدئي (VERIFIED)

| الطبقة | القرار | النطاق |
|---|---|---|
| قاعدة البيانات | **Neon — PostgreSQL** | مشروع Fleet Commander مستقل؛ يمنع استخدام مشروع Omarai |
| الاستضافة | **SnapDeploy** | مرشح الاستضافة للتطبيق/API؛ لا ربط GitHub أو نشر حتى اجتياز البوابات أدناه |
| Backend runtime | **غير محسوم بهذا القرار** | Fastify/Node هو الموجود في مسار التطوير، لكن اختيار الاستضافة لا يحسم عقد التشغيل أو جاهزية الخدمة |

هذا كان اعتمادًا لاتجاه تقني مبدئي فقط، وليس اعتمادًا نهائيًا. وقد جاء بعده توجيه Human Director أحدث بتاريخ 2026-11-30 (Issue #54): نطاق الاستكمال Full، الميزانية صفر، وموقع الاستضافة المطلوب مصر. هذا التوجيه الأحدث هو الحاكم، ويمنع اعتبار Neon + SnapDeploy اختيارًا نهائيًا حتى يثبتان التوافق مع الإقامة المحلية والتكلفة الصفرية.

لا يمنح أي من القرارين إذنًا بإنشاء موارد أو فروع قاعدة بيانات، أو حفظ أسرار، أو ربط مستودع GitHub، أو بدء build/deploy، أو شراء خطة/رصيد.

## التوجيه الحاكم الأحدث — مصر وميزانية صفر (VERIFIED)

وفق تحديث Human Director المسجل في تعليق Issue #54 بتاريخ 2026-11-30:
- نطاق العمل المطلوب: Full.
- الميزانية التشغيلية: **0 دولار**؛ لا اشتراكات أو خطط مدفوعة أو تجارب مدفوعة.
- موقع الاستضافة المطلوب: **داخل مصر**، وينطبق شرط الإقامة على قاعدة البيانات والبيانات التشغيلية أيضًا.
- لا يُعد اختيار Neon + SnapDeploy الأولي استثناءً من هذه القيود. أي استثناء أو نقل بيانات خارج مصر يحتاج موافقة بشرية منفصلة.

### نتيجة التحقق الجغرافي من المصادر الرسمية — 2026-12-01

- **VERIFIED — Neon:** صفحة المناطق الرسمية، المحدثة في 2026-11-21، تسرد ثماني مناطق AWS: شمال فرجينيا، أوهايو، أوريغون، فرانكفورت، لندن، سنغافورة، سيدني، وساو باولو. لا تظهر منطقة داخل مصر ضمن المناطق القابلة لإنشاء مشروع جديد. المنطقة ثابتة للمشروع بعد إنشائه. المصدر: https://neon.com/docs/introduction/regions
- **VERIFIED — SnapDeploy:** صفحة About الرسمية تنص أن الحاويات تعمل على AWS US-East؛ هذا ليس استضافة داخل مصر. المصدر: https://snapdeploy.dev/about
- **VERIFIED — SnapDeploy Free:** 100 container-hours شهريًا مشتركة، والحاوية تنام بعد نحو 15 دقيقة خمول، ولا يوجد persistent disk. الاستيقاظ التلقائي موصوف للزيارات عبر المتصفح، وليس ضمانًا لاتصال API متواصل. المصدر: https://snapdeploy.dev/docs/free-tier
- **VERIFIED — SnapDeploy Always-On:** يبدأ من 12 دولارًا شهريًا للحاوية الصغيرة، وهو خارج قيد الميزانية صفر. المصدر: https://snapdeploy.dev/docs/faq
- **VERIFIED — Neon Free:** لا يفرض سعرًا شهريًا، لكنه يستخدم scale-to-zero وحصص compute/transfer؛ كما أن غياب منطقة مصر يظل مانعًا مستقلًا حتى لو كانت التكلفة صفرًا.

### الحكم

1. **SnapDeploy غير مطابق لشرط موقع الاستضافة داخل مصر** وفق موقعه المعلن (AWS US-East).
2. **Neon غير مطابق لشرط قاعدة بيانات داخل مصر** وفق قائمة المناطق الرسمية الحالية التي لا تعرض مصر.
3. SnapDeploy Free لا يضمن توافر API أثناء الشيفت، كما أن Always-On مدفوع؛ لذلك لا يحقق معًا التشغيل المستمر والميزانية صفر.
4. Neon + SnapDeploy يظلان **اتجاهًا تقنيًا مبدئيًا سابقًا فقط**، ولا يجوز إنشاء مشروع أو إضافة `DATABASE_URL` أو ترحيل بيانات إليهما تحت القيود الحالية.
5. لم يثبت حتى الآن وجود بديل مجاني يحقق في آن واحد: خادمًا وقاعدة بيانات داخل مصر، تشغيلًا موثوقًا أثناء الشيفت، تخزينًا دائمًا، نسخًا احتياطيًا واستعادة، وضوابط أمان مقبولة. هذه النقطة **UNKNOWN**؛ لا نستنتج عدم وجود بديل من عدم العثور عليه بعد.
6. لا يُعد هذا المستند رأيًا قانونيًا. أي معالجة لبيانات الموقع والدخل تتطلب مراجعة مستقلة لقانون حماية البيانات المصري قبل إدخال بيانات حقيقية.

## التوافق التقني

- **VERIFIED:** SnapDeploy يدعم Node.js/Fastify تقنيًا، لكن صفحة الشركة الرسمية تحدد موقع الحاويات في AWS US-East؛ التوافق التقني لا يتجاوز شرط الإقامة داخل مصر.
- **VERIFIED:** Neon يوفر PostgreSQL مُدارة، لكن قائمة مناطقه الرسمية الحالية لا تتضمن مصر. التوافق البروتوكولي مع SnapDeploy لا يثبت ولا يحقق الإقامة المحلية.
- **INFERRED:** يمكن استضافة Backend في SnapDeploy وربطه بقاعدة Neon عبر DATABASE_URL، بشرط وجود نقطة تشغيل وscript مناسبين وإعداد health check وTLS وإدارة pool.
- **VERIFIED:** `main` ما زال بلا نقطة تشغيل Backend مدمجة. PR #41 مفتوح/Draft ويحتوي في فرعه تشغيل Fastify تطويريًا فقط؛ لا يثبت جاهزية إنتاجية ولا يغيّر حقيقة أن main غير مدمج معه.
- **VERIFIED:** PR #41 مفتوح وDraft ويقترح مسارات Fastify تطويرية؛ لا يعادل دمجها أو اعتمادها كخادم إنتاجي أو اتصالها بقاعدة بيانات.
- **UNKNOWN:** أي بديل مجاني داخل مصر يحقق المتطلبات كاملة. لم يُنفذ build أو deploy أو اتصال DB أو قياس latency؛ ويظل SnapDeploy/Neon غير مطابقين للشرط الجغرافي وفق وثائقهما الحالية.

## حدود التكلفة الحالية — أسعار الصفحات الرسمية وقت التدقيق 2026-11-30

### Neon

- **VERIFIED — Free:** $0 شهريًا؛ 100 CU-hours لكل مشروع شهريًا، تخزين PostgreSQL حتى 1 GB لكل مشروع (وبحد حسابي إجمالي منشور 20 GB)، نقل عام 5 GB لكل مشروع شهريًا، حتى 10 فروع للمشروع، compute ينام بعد 5 دقائق خمول، وسجل استعادة فورية حتى 6 ساعات.
- **VERIFIED — Launch عند تجاوز المجاني:** لا حد أدنى شهري معلن؛ compute بسعر $0.106 لكل CU-hour، والتخزين $0.35 لكل GB-month، والنقل بعد 500 GB بسعر $0.10/GB، والفروع الزائدة $1.50 لكل branch-month.
- **ملاحظة:** صفحة الخطط المحدثة 2026-11-24 وصفحة حصص المجاني المحدثة 2026-11-03 تتفقان على 1 GB تخزين للمشروع. نتيجة بحث أقدم عرضت 0.5 GB؛ نعتمد الصفحات المفتوحة الأحدث، ويجب إعادة التحقق من لوحة الفوترة قبل أي provisioning.
- **مخاطر المجاني:** عند استنفاد compute أو النقل قد يُعلّق compute حتى التجديد أو الترقية؛ وعند تجاوز حد التخزين تتوقف عمليات الكتابة التي تزيد الحجم. المجاني ليس ضمان تشغيل دائم.

### SnapDeploy

- **VERIFIED — Free:** $0؛ حتى 4 حاويات بالحساب، Small فقط (512 MB RAM / 0.25 vCPU)، 100 container-hours شهريًا مشتركة على مستوى الحساب، و10 عمليات deploy يوميًا (5 لكل 12 ساعة متحركة). الحاوية تنام بعد نحو 15 دقيقة خمول وتحتاج قرابة 60 ثانية للاستيقاظ بزيارة متصفح. لا يوجد persistent disk؛ نظام الملفات يعاد ضبطه عند restart/redeploy/wake. لا custom domain أو WebSockets على Free.
- **VERIFIED — Always-On:** Small $12 شهريًا لكل حاوية؛ Medium $25 (2 GB / 1 vCPU)؛ Large $45 (4 GB / 2 vCPU). هذه أسعار شهرية منشورة قبل الضرائب/التحويل البنكي إن وجدت.
- **VERIFIED:** Sprint Pack بقيمة $1 لمدة 24 ساعة، غير مسترد حسب صفحة الأسعار/الشروط؛ لا شراء.
- **نتيجة تشغيلية:** Free يصلح لاختبار محدود/عرض متقطع، لكنه لا يضمن Backend دائمًا متاحًا؛ الاستدعاءات الآلية لا توقظ الحاوية النائمة. خدمة Captain أثناء الشيفت قد تتطلب Always-On لاحقًا، لكن لا نوصي بشرائه الآن.
- **التكلفة المجمعة:** يمكن بدء تجربة محدودة نظريًا بـ$0 على الطبقتين المجانيتين، لكن ذلك لا يساوي تشغيلًا موثوقًا 24/7. الحد الأدنى المنشور لاستضافة API دائمة على SnapDeploy هو $12/شهر لحاوية Small، إضافة إلى أي استهلاك Neon مدفوع؛ لا توجد فاتورة إجمالية مؤكدة قبل تحديد نمط الاستخدام وقياسه.

## صلاحيات الحسابات — ما ثبت وما لم يثبت

- **VERIFIED:** GitHub connector لديه صلاحيات المستودع admin/push/pull؛ ويمكنه إنشاء فرع وPR.
- **VERIFIED:** اتصال Neon الحالي يعرض مشروعًا واحدًا باسم Omarai SnapDeploy Admin بصلاحية ADMIN. هذا المشروع يخص Omarai ولا يجوز استعماله لـFleet Commander.
- **UNKNOWN:** صلاحية إنشاء مشروع Neon جديد ضمن المؤسسة/الحساب لم تُختبر؛ لم يتم إنشاء مشروع.
- **UNKNOWN:** SnapDeploy login/GitHub OAuth/صلاحيات ربط هذا المستودع/صلاحيات الحساب/حالة الفوترة لم تُفحص؛ لا يوجد SnapDeploy connector متصل في جلسة التنفيذ.
- **VERIFIED من وثائق SnapDeploy:** ربط GitHub يطلب scope repo ويثبت webhook؛ الربط يطلق أول build، وكل push للفرع المرتبط يطلق deploy جديدًا. لذا لن نربط main أو أي فرع قبل مراجعة OAuth والفرع الهدف وخطة منع النشر غير المقصود.

## بوابات ما قبل أي تفعيل (كلها ما زالت مفتوحة)

1. تأكيد صلاحية SnapDeploy للحساب وقراءة صفحة الفوترة وحدود الحاوية، دون الضغط على Deploy/Subscribe.
2. تحديد فرع staging مستقل؛ لا تربط main. راجع أن push إلى الفرع لن ينشر تلقائيًا إلى مستخدمين.
3. تأكيد صلاحية إنشاء مشروع Neon مستقل باسم Fleet Commander، والمنطقة المتاحة، وشروط الخطة الحالية. لا تستخدم مشروع Omarai.
4. مراجعة قانونية مستقلة لانطباق قانون حماية البيانات المصري 151/2020 واللائحة التنفيذية على نقل بيانات الدخل/الموقع خارج مصر. **UNKNOWN**؛ هذا ADR لا يقدم رأيًا قانونيًا ولا يقرر أن النقل مسموح.
5. إغلاق قرارات A0 ذات الصلة بالمال والموقع والاحتفاظ والعملة، وعدم تفعيل financial/GPS runtime قبلها.
6. إثبات أن أي بديل يعمل داخل مصر وبكلفة تشغيل صفر، مع نسخة احتياطية واستعادة قابلتين للاختبار؛ لا يُقبل خيار يتطلب Always-On أو تخزينًا مدفوعًا.
7. إضافة تشغيل إنتاجي واضح للخادم وhealth endpoint، وفحوص اتصال قاعدة البيانات والـpooling والـmigration في بيئة تجريبية بعد موافقة منفصلة.
8. مراجعة مستقلة لـPR واختبارات فعلية؛ MOSAAB وحده يدمج ويأذن بالنشر.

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

## الحالة التنفيذية

- GitHub issue #54 وPR #55 مخصصان لتحديث الوثائق فقط. التوجيه الحاكم الحالي: مصر + 0 دولار.
- Neon project provisioning: **NOT_RUN — ممنوع قبل إثبات منطقة مصر وموافقة منفصلة**.
- SnapDeploy GitHub linking: **NOT_RUN — موقع US-East لا يطابق القيد الحالي**.
- Build/deploy/staging/production: **NOT_RUN**.
- Secrets / DATABASE_URL / migrations: **NOT_RUN — لا تُضف إعدادات لهذا الاتجاه تحت القيد الحالي**.
- Paid subscriptions or purchases: **NOT_RUN**.
- لا يوجد ادعاء باختبار اتصال أو نشر ناجح.

## المصادر الرسمية

- SnapDeploy supported technologies: https://snapdeploy.dev/docs/supported-technologies
- SnapDeploy free tier: https://snapdeploy.dev/docs/free-tier
- SnapDeploy GitHub integration: https://snapdeploy.dev/docs/github
- SnapDeploy environment variables: https://snapdeploy.dev/docs/environment-variables
- SnapDeploy pricing: https://snapdeploy.dev/pricing
- Neon plans (updated 2026-11-24): https://neon.com/docs/introduction/plans
- Neon Free quotas (updated 2026-11-03): https://neon.com/docs/introduction/free-plan-limits-and-quotas
