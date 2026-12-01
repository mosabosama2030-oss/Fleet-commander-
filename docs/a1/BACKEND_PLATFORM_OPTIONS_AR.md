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

## الحكم وفق التوجيه الأحدث

- SnapDeploy: **غير مطابق** للإقامة داخل مصر (AWS US-East)؛ Free غير دائم، وAlways-On مدفوع.
- Neon: **غير مطابق** للإقامة داخل مصر وفق قائمة AWS regions الرسمية الحالية؛ Free لا يضمن compute دائمًا.
- لا يوجد حاليًا مزود مستضيف/قاعدة بيانات معتمد يحقق مصر + صفر تكلفة + persistence + backup/restore + تشغيل الشيفت.
- لا تُعامل هذه النتيجة على أنها إثبات لعدم وجود أي بديل؛ البحث عن بدائل محلية ما زال **NOT_RUN / UNKNOWN**.

## الحالة

لا مشروع Neon جديد، لا ربط SnapDeploy، لا أسرار، لا deploy، لا شراء. راجع docs/a1/FC_INFRA_COMPATIBILITY_AUDIT_AR.md وIssue #54.