# ADR-FC003 — Backend وقاعدة البيانات والاستضافة

- الحالة: **PARTIALLY_APPROVED — قرار البنية التحتية المبدئي معتمد من MOSAAB بتاريخ 2026-11-30؛ تفاصيل التشغيل والإطلاق لا تزال محجوبة.**
- Issue القرار والتدقيق: #54 (FC-INFRA-02).
- أصل المقارنة: #4 / PR #13 (مُدمج في main؛ لا يعني أن توصياته أصبحت قرارات بشرية).
- سلطة الاعتماد النهائي والدمج والنشر: MOSAAB وحده.

## القرار البشري المبدئي (VERIFIED)

| الطبقة | القرار | النطاق |
|---|---|---|
| قاعدة البيانات | **Neon — PostgreSQL** | مشروع Fleet Commander مستقل؛ يمنع استخدام مشروع Omarai |
| الاستضافة | **SnapDeploy** | مرشح الاستضافة للتطبيق/API؛ لا ربط GitHub أو نشر حتى اجتياز البوابات أدناه |
| Backend runtime | **غير محسوم بهذا القرار** | Fastify/Node هو الموجود في مسار التطوير، لكن اختيار الاستضافة لا يحسم عقد التشغيل أو جاهزية الخدمة |

هذا اعتماد لاتجاه البنية فقط. لا يمنح إذنًا بإنشاء موارد أو فروع قاعدة بيانات، أو حفظ أسرار، أو ربط مستودع GitHub، أو بدء build/deploy، أو شراء خطة/رصيد.

## التوافق التقني

- **VERIFIED:** SnapDeploy يعلن دعم Node.js 18/20/22 وFastify وVite، كما يتيح تحديد root directory لتطبيقات monorepo. مشروع المستودع يحتوي backend/package.json ويعلن Node >=22.18؛ لذلك Node 22 متوافق من حيث الإصدار المعلن.
- **VERIFIED:** Neon يوفر PostgreSQL مُدارة، ومتغير اتصال PostgreSQL يمكن حقنه كمتغير تشغيل سري في SnapDeploy. الربط عبر TCP/TLS يحتاج اختبار اتصال فعلي لاحقًا؛ لم يُجرَ هذا الاختبار.
- **INFERRED:** يمكن استضافة Backend في SnapDeploy وربطه بقاعدة Neon عبر DATABASE_URL، بشرط وجود نقطة تشغيل وscript مناسبين وإعداد health check وTLS وإدارة pool.
- **VERIFIED:** backend/package.json على main لا يحتوي حاليًا على script باسم start أو نقطة تشغيل إنتاجية معلنة. كما أن نواة Backend المدمجة موصوفة بأنها بلا HTTP وبلا DB. لذلك **المستودع غير جاهز حاليًا لنشر Backend حي** لمجرد اختيار SnapDeploy وNeon.
- **VERIFIED:** PR #41 مفتوح وDraft ويقترح مسارات Fastify تطويرية؛ لا يعادل دمجها أو اعتمادها كخادم إنتاجي أو اتصالها بقاعدة بيانات.
- **UNKNOWN:** نجاح SnapDeploy في بناء وتشغيل هذه الشجرة الفعلية، والـhealth check، واتصال Neon من منطقة الحاوية، وزمن الاستجابة من القاهرة، وسلوك pooling تحت الحمل. لم يُنفذ deploy أو integration test.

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
6. اعتماد حدود إنفاق مكتوبة من MOSAAB، وفحص تنبيهات التكلفة والنسخ الاحتياطي/الاستعادة.
7. إضافة تشغيل إنتاجي واضح للخادم وhealth endpoint، وفحوص اتصال قاعدة البيانات والـpooling والـmigration في بيئة تجريبية بعد موافقة منفصلة.
8. مراجعة مستقلة لـPR واختبارات فعلية؛ MOSAAB وحده يدمج ويأذن بالنشر.

## الحالة التنفيذية

- GitHub issue #54 وbranch/PR مخصصان لتحديث الوثائق فقط.
- Neon project provisioning: **NOT_RUN**.
- SnapDeploy GitHub linking: **NOT_RUN**.
- Build/deploy/staging/production: **NOT_RUN**.
- Secrets / DATABASE_URL / migrations: **NOT_RUN**.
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
