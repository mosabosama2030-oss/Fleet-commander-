# FC-ANDROID-01 — خطة Capacitor 8 للتطبيق المتكامل

**الحالة:** PROPOSED — وثيقة تخطيط معتمدة النطاق، وليست تصريحًا بتجاوز بوابات المنتج أو تشغيل خدمات.
**Human Director:** MOSAAB
**App ID:** com.mosaabai.fleetcommander
**Build target:** Android
**Build environment:** GitHub-hosted CI (مستضاف خارج مصر بموافقة MOSAAB لهذا الغرض فقط)
**Product scope:** Integrated — تطبيق متكامل مع API ومصادقة وتخزين دائم؛ ليس مجرد WebView shell.
**Framework:** Capacitor 8

## 1. قرار الاعتماد وحدوده

### قرارات VERIFIED
- MOSAAB اعتمد Capacitor 8 لهذا المسار.
- App ID المعتمد حرفيًا: com.mosaabai.fleetcommander.
- مكان البناء المعتمد: hosted.
- نطاق الإصدار المستهدف: integrated.
- التسليم عبر فرع وPull Request فقط.
- لا دمج، ولا نشر إنتاجي، ولا تعديل أسرار أو إعدادات إنتاج، ولا تفعيل خدمة مدفوعة دون موافقة منفصلة.

### تفسير القرار
- Hosted build يعني أن عملية compile/test لإنتاج Android artifact يمكن أن تعمل على GitHub-hosted runner خارج مصر. لا يعني اختيار مزود استضافة التطبيق أو API أو قاعدة البيانات.
- Integrated release يحدد الهدف النهائي ومعايير القبول؛ ولا يثبت أن مكونات التكامل الحالية جاهزة.
- لا يغيّر هذا القرار قرارات A0 الأخرى ولا يغلق G0/G1 تلقائيًا.

## 2. خط الأساس الفعلي

| المجال | الحالة على main وقت إعداد الخطة | الدليل / الأثر |
|---|---|---|
| Web UI | VERIFIED — واجهة HTML عربية RTL أولية | web/index.html يصرّح بأنها معاينة غير متصلة ببيانات حقيقية |
| Root Node app | VERIFIED — لم يُعثر على package.json أو lockfile في جذر المستودع | لا يمكن تشغيل npm install أو Capacitor من الجذر حاليًا |
| Capacitor | VERIFIED — capacitor.config.ts غير موجود | لم يبدأ إعداد Capacitor على main |
| Android project | UNKNOWN — لم يُثبت وجود Gradle project في خط الأساس الذي فُحص | يلزم جرد كامل قبل إنشاء أو تعديل ملفات Android |
| Backend | VERIFIED — backend/package.json يصف domain-core بلا HTTP أو DB | يوجد test/typecheck scripts فقط |
| Auth / persistence | UNKNOWN كقدرة متكاملة على main | لا يُعلن تكامل أو حفظ دائم قبل إثبات التنفيذ والاختبار |
| Product decisions | VERIFIED — تعليمات المستودع تجعل A0/G0 أولوية وتحجب التنفيذ المعتمد على قرارات مفتوحة | يلزم فحص سجل القرارات الحي قبل كل مرحلة تنفيذ |
| Parallel mobile track | VERIFIED — Issue #75 يصف مشروع Expo/React Native مُدارًا منفصلًا ويستبعد APK/AAB | لا تُعدّل مساحة Expo ولا تخلط مخرجاتها بهذا المسار |

**النتيجة:** لا يوجد أساس مثبت لبناء APK متكامل الآن. المتاح حاليًا هو اعتماد مسار هندسي وتوثيقه؛ التنفيذ البرمجي يتطلب اجتياز البوابات أدناه.

## 3. المعمارية المستهدفة

```text
Android device
  └─ Capacitor 8 runtime
      ├─ Web UI (Arabic RTL)
      ├─ Native adapters (only explicitly approved permissions)
      └─ HTTPS API client
           └─ Authenticated API boundary
                ├─ Captain identity and authorization
                ├─ Domain services (shift / trips / expenses / reports)
                ├─ Persistent database (provider and region TBD)
                └─ Server-side AI adapter (disabled until separate approval)
```

### حدود الثقة
1. التطبيق لا يحمل مفاتيح مزودي الذكاء الاصطناعي أو أسرار الخادم.
2. كل وصول لبيانات الكابتن يمر عبر API موثّق ومخوّل؛ لا تُوثق هوية المستأجر من قيمة يرسلها المتصفح وحدها.
3. ملكية كل سجل تُفرض في الخادم، وتُختبر ضد الوصول المتبادل بين المستخدمين.
4. الخادم هو مصدر الحقيقة لعمليات الحفظ والنتائج المالية. لا تعرض الواجهة نجاحًا قبل استجابة مؤكدة.
5. التطبيق Online-only وفق قرار A0 الحالي؛ لا تُضف طابور مزامنة أو ادعاء Offline.
6. لا تُفعّل AccessibilityService أو التقاط الشاشة أو OCR أو GPS أو الإشعارات دون تصميم صلاحيات وموافقة مستقلة واختبارات خصوصية.
7. لا تستخدم واجهات Uber/DiDi غير الرسمية ولا تنفذ إجراء قبول/رفض رحلة آليًا.
8. استدعاء LLM يبقى server-side، معطلًا افتراضيًا، ولا يُفعّل أو يستهلك رصيدًا دون موافقة منفصلة.

## 4. تقسيم التنفيذ

### Phase 0 — Baseline and decision closure
- مراجعة AGENTS.md وسجل قرارات A0 وG0/G1 وPRs المفتوحة والفروع المتداخلة.
- حصر ما هو مدمج على main مقابل ما هو موجود في PRs غير المدمجة.
- تحديد مصدر API، المصادقة، قاعدة البيانات، الاستضافة التشغيلية، الإقامة الجغرافية للبيانات، وسياسة الاحتفاظ.
- تحديد إن كان هناك مشروع Android قائم قبل إنشاء آخر.
- **Gate G0:** لا انتقال قبل توثيق قرارات المنتج والأمان والتشغيل اللازمة للإصدار المتكامل، واعتماد MOSAAB لما بقي منها.

### Phase 1 — Web application foundation
- اعتماد نقطة دخول Web قابلة للبناء من CI ونسخة Node مدعومة ومثبتة.
- تعريف scripts واضحة: lint/typecheck/test/build.
- إضافة lockfile ومراجعة dependencies وتثبيت إصداراتها.
- التأكد من أن الواجهة لا تحتوي بيانات تشغيلية أو مالية وهمية.
- **Gate G1:** build reproducible، اختبارات الواجهة ناجحة، ولا توجد أسرار أو بيانات تجريبية مضللة.

### Phase 2 — Capacitor 8 shell
- إضافة Capacitor 8 إلى جذر التطبيق بعد حسم بنية Web output.
- ضبط appId = com.mosaabai.fleetcommander واسم التطبيق العربي/الإنجليزي المعتمد.
- تحديد webDir على مسار build output الفعلي، لا افتراضه.
- إنشاء Android project ومراجعة Gradle/SDK/JDK المتوافقة مع Capacitor 8.
- عدم إضافة native permissions أو plugins غير مطلوبة.
- **Gate G2:** debug APK يبنى على CI، ويثبت ويفتح على جهاز Android فعلي، وتعمل RTL والتنقل والكيبورد وsafe areas.

### Phase 3 — Authenticated API and persistence
- تثبيت API contract versioned ومُوثق.
- تنفيذ مصادقة آمنة ودورة حياة جلسة واضحة، دون أسرار داخل التطبيق.
- اختيار قاعدة البيانات ومزود الاستضافة التشغيلية بعد قرار منفصل؛ لا يفترض GitHub-hosted build مكان استضافة API.
- إضافة migrations قابلة للمراجعة وقيود ملكية السجلات.
- ربط تدفقات الشيفت والرحلات والمصروفات والتقارير فقط بعد إغلاق قرارات المجال ذات الصلة.
- **Gate G3:** اختبارات API integration ناجحة، حفظ/قراءة دائمين مثبتين، وعزل ملكية المستخدمين مثبت.

### Phase 4 — Integrated app behavior
- توصيل الواجهة بالعقود الحقيقية وإزالة حالات المعاينة التي قد تُفهم على أنها بيانات فعلية.
- حالات تحميل/نجاح/فشل/إعادة محاولة مع منع الإرسال المكرر.
- الحفاظ على مدخلات المستخدم عند فشل الشبكة، وعدم عرض نجاح قبل تأكيد الخادم.
- ربط الوظائف المعتمدة فقط؛ تبقى الوظائف المحجوبة ظاهرة كغير متاحة بوضوح.
- **Gate G4:** رحلة قبول متكاملة من تسجيل الدخول إلى قراءة/كتابة البيانات المصرح بها على بيئة اختبار.

### Phase 5 — Release candidate and signed build
- إعداد GitHub Actions باستخدام runner مستضاف، مع صلاحيات workflow الدنيا وpinning للإجراءات الخارجية.
- عدم تمرير secrets إلى خطوات غير موثوقة أو PRs من forks.
- استخدام Android signing secrets فقط بعد موافقة منفصلة وإعدادها في GitHub Secrets؛ لا تخزين keystore أو كلمات المرور في Git.
- بناء artifact قابل للتنزيل كـworkflow artifact؛ لا نشر إلى متجر أو استضافة إنتاجية.
- **Gate G5:** build release موقّع ومتحقق منه، SBOM/dependency review، secret scan، وسجل artifact/hash.
- **Gate G6:** قبول MOSAAB النهائي قبل أي نشر أو توزيع عام.

## 5. بوابات الاختبار ومعايير النجاح

| Gate | الاختبارات المطلوبة | معيار النجاح | الحالة الآن |
|---|---|---|---|
| G0 — Decisions | مراجعة A0/G0، API/auth/DB/hosting/data residency/retention | قرارات موثقة وموافق عليها | PARTIAL / BLOCKED |
| G1 — Web | lint, typecheck, unit tests, production build, dependency audit | كل الفحوص ناجحة من clean checkout | NOT_RUN |
| G2 — Android | Capacitor sync, Gradle debug build, install/launch, RTL, keyboard, safe area, back navigation | بناء وتثبيت وتشغيل فعلي على جهاز | NOT_RUN |
| G3 — Backend | API contract tests, auth/session, persistence, migrations, tenant isolation, authorization negatives | نجاح جميع اختبارات التكامل والعزل | NOT_RUN |
| G4 — Integrated | login → authenticated API → persisted write → read-back, retries, timeout, offline/network loss | لا نجاح زائف ولا فقد غير معلن للمدخلات | NOT_RUN |
| G5 — Release | release build, signing verification, secret scan, dependency/SBOM review, artifact hash | artifact موقّع قابل للتحقق ولا أسرار مكشوفة | NOT_RUN |
| G6 — Human acceptance | مراجعة MOSAAB للـPR والـartifact والمخاطر | موافقة صريحة منفصلة | NOT_RUN |

### مصفوفة حالات الفشل الإلزامية
- انقطاع الإنترنت قبل الطلب وأثناءه وبعده وقبل استلام الرد.
- انتهاء الجلسة، رمز غير صالح، وعدم امتلاك المستخدم للسجل المطلوب.
- HTTP 4xx/5xx، مهلة الخادم، استجابة JSON غير صالحة، وتكرار الطلب.
- إغلاق التطبيق أو استئنافه أثناء عملية غير مكتملة.
- عدم منح إذن Android اختياري؛ يجب أن تستمر الوظائف غير المعتمدة على الإذن دون تعطل.
- أحجام شاشة مختلفة، اتجاه RTL، لوحة المفاتيح العربية، تكبير الخط، وقارئ الشاشة.

## 6. Hosted CI policy

**المعتمد:** GitHub-hosted runners لبناء واختبار Android خارج مصر لهذا المسار.

**ليس معتمدًا ضمن هذا القرار:**
- مزود استضافة API أو قاعدة البيانات أو خدمات تشغيل التطبيق.
- اشتراك مدفوع أو ترقية خطة أو تجاوز حصص GitHub المجانية.
- نشر APK/AAB أو رفعه إلى متجر.
- استخدام خدمة خارجية لإدارة أسرار الإنتاج أو بيانات المستخدمين.

ضوابط التنفيذ:
- قبل تفعيل workflow، افحص صلاحية Actions وحصص الدقائق والتكلفة المتوقعة؛ اجعل التكلفة المستهدفة صفرًا، وتوقف إذا تطلب الأمر دفعًا.
- استخدم triggers محدودة (pull_request وworkflow_dispatch) ولا تشغّل بناءً غير ضروري على كل حدث.
- استخدم permissions: contents: read افتراضيًا، وارفع الصلاحيات فقط عند ضرورة موثقة.
- ثبّت نسخ Actions إلى SHA موثوق عند إنشاء workflow.
- لا تضع مفاتيح API أو signing secrets في logs أو artifacts أو ملفات repository.
- افصل CI build عن deployment؛ لا يوجد deployment job في هذه الخطة.

## 7. المخاطر والقرارات المفتوحة

| ID | المسألة | الحالة | الإجراء المطلوب |
|---|---|---|---|
| R-01 | API production boundary غير مثبت على main | UNKNOWN | مراجعة PRs والعقود ثم اعتماد مسار الدمج/التنفيذ |
| R-02 | مصادقة المستخدم وإدارة الجلسة | UNKNOWN | اعتماد نموذج المصادقة والتهديدات |
| R-03 | مزود قاعدة البيانات واستضافتها وموقع البيانات | UNKNOWN | قرار MOSAAB منفصل؛ hosted build لا يحسمه |
| R-04 | قواعد الشيفت والمال والمصروفات والعملة والتقريب | OPEN per repository governance | إغلاق قرارات A0 ذات الصلة قبل بناء التدفقات |
| R-05 | حفظ بيانات التطبيق والاحتفاظ والحذف | UNKNOWN | اعتماد سياسة الاحتفاظ والخصوصية |
| R-06 | تعارض مسار Expo managed في Issue #75 | VERIFIED separate workspace | عدم لمس مشروع Expo؛ تأكيد أولوية Capacitor عند بدء تنفيذ متداخل |
| R-07 | Android SDK/JDK/Gradle compatibility | UNKNOWN until project setup | تثبيت matrix مدعومة واختبارها على runner |
| R-08 | توقيع الإصدار ومفاتيحه | NOT APPROVED | لا إنشاء/رفع signing secrets دون موافقة منفصلة |

## 8. تعريف الإصدار المتكامل

لا يسمى الإصدار Integrated أو Ready for Release إلا إذا تحققت جميع النقاط التالية:
1. APK/AAB مبني من مصدر معروف وcommit SHA مثبت.
2. App ID يطابق com.mosaabai.fleetcommander.
3. التطبيق يعمل على جهاز Android فعلي، بواجهة عربية RTL مستقرة.
4. المصادقة والخادم وقاعدة البيانات تعمل على بيئة اختبار معتمدة.
5. عمليات البيانات المدعومة تحفظ وتقرأ من قاعدة البيانات وتخضع لتفويض ملكية المستخدم.
6. لا توجد أسرار مزود أو خادم داخل APK أو web bundle.
7. اختبارات الوحدات والتكامل والأمان والبناء ناجحة، مع روابط تشغيل CI للرأس النهائي.
8. حالات الفشل لا تُنتج بيانات أو نجاحًا زائفًا.
9. لا تُفعّل صلاحيات Android غير اللازمة.
10. مراجعة MOSAAB النهائية وموافقته على التوزيع منفصلتان عن نجاح CI.

## 9. نطاق هذا PR

هذا التسليم **توثيق هندسي فقط**. لا يضيف Capacitor أو Android Gradle أو workflow أو API أو قاعدة بيانات أو مصادقة أو أسرارًا. التنفيذ البرمجي يبدأ في PR لاحق بعد G0 وتحديد الملكية والاعتماديات.

**Execution status:** PARTIAL — خطة موثقة؛ جميع بوابات البناء والتكامل والإصدار NOT_RUN.
**Tests:** NOT_RUN — لم يُنفذ build أو test command لأن هذا التغيير لا يضيف كودًا تنفيذيًا.
## تحديث التنفيذ — 2026-12-07

### تغييرات أضيفت بعد اعتماد الخطة
- أضيف package.json بجذر المستودع مع تثبيت مباشر لحزم Capacitor Core وAndroid وCLI على الإصدار 8.6.0.
- أضيف capacitor.config.json بالمعرّف com.mosaabai.fleetcommander وwebDir=web؛ الواجهة الحالية static HTML وليست تطبيقًا متصلًا بخادم.
- أضيف scripts/prepare-android.mjs لتوليد مشروع Android فقط عند غيابه، مع رفض الكتابة فوق مجلد Android غير صالح أو قائم.
- أضيفت اختبارات Node مدمجة للتحقق من App ID، وتطابق إصدارات Capacitor، ووجود صفحة RTL وأصول الواجهة.
- أضيف .github/workflows/android-build.yml لبناء Debug APK على GitHub-hosted runner ورفع ملف APK وpackage-lock الناتج أثناء CI كـartifact لمدة 7 أيام.
- أزيل trigger الدفع المباشر لتجنب تشغيل نسختين متوازيتين من البناء؛ بقي PR trigger وworkflow_dispatch.

### حدود هذه المرحلة
- هذا Debug bootstrap فقط لإثبات تغليف Web في Capacitor؛ ليس إصدار Integrated ولا يثبت اتصالًا بمستخدم أو API أو قاعدة بيانات.
- مشروع Android يُولّد مؤقتًا على runner إن لم يكن موجودًا؛ لم يُضف مجلد android/ المولّد إلى Git بعد. يلزم تثبيت المشروع native في المستودع بعد نجاح هذه المرحلة وقبل إضافة Plugins أو تخصيص Kotlin/Gradle.
- package-lock.json لم يُضف إلى الفرع حتى الآن؛ يولده CI ويضعه في artifact ليكون قابلًا للمراجعة والترحيل إلى المستودع. تثبيت الحزم المباشر exact، لكن شجرة الاعتماديات العابرة غير مثبتة في Git قبل إدخال lockfile.
- لم تُضف API أو مصادقة أو DB أو صلاحيات Android أو مزود LLM أو أسرار توقيع.

### حالة الاختبارات
- اختبارات Node المحلية: NOT_RUN؛ لا توجد نسخة محلية متاحة من المستودع في بيئة التنفيذ الحالية.
- GitHub Actions push run: بدأ فعليًا على commit 4288d78a0daf5795862d22538aae35e582dba177، وكان في مرحلة إعداد Android SDK عند آخر فحص.
- GitHub Actions pull_request run: بدأ فعليًا على الرأس نفسه، وكان في مرحلة إعداد Android SDK عند آخر فحص.
- بناء Gradle ووجود APK ورفع artifact: NOT_RUN حتى اكتمال الخطوات؛ لا يُعلن نجاح قبل النتيجة النهائية.

**الحالة الإجمالية:** PARTIAL — تم تأسيس Capacitor والإعدادات والاختبارات الأولية ومسار CI. الإصدار المتكامل ما زال BLOCKED على G0/G3/G4، وكل بوابات الاختبار النهائية لم تُغلق.

## 10. نتيجة أول بناء مستضاف — VERIFIED

### GitHub Actions run #47860810802
- Commit الذي بُني: 4288d78a0daf5795862d22538aae35e582dba177.
- النتيجة النهائية: SUCCESS.
- Node.js 22.18.0 وJava 21 وإعداد Android SDK: نجاح.
- npm install: نجاح.
- npm test: 5 tests، والنتيجة 5/5 ناجحة.
- Capacitor: إنشاء مشروع Android، ونسخ الأصول الثابتة وملف capacitor.config إلى native assets، وتحديث plugins: نجاح.
- Gradle: BUILD SUCCESSFUL in 1m 28s، 93 actionable tasks.
- التحقق من وجود android/app/build/outputs/apk/debug/app-debug.apk: نجاح.
- رفع artifact: نجاح؛ Artifact ID = 16078750970؛ الاسم fleet-commander-android-debug-4288d78a0daf5795862d22538aae35e582dba177؛ SHA-256 للـZIP = 063ed7044dfe02b8340cfa290fb7edc6fd7748cda6c1cad7d810ebb671e8ac12.
- مدة الاحتفاظ الظاهرة في GitHub: حتى 2026-12-14T16:01:37Z.
- فحص ZIP بعد التنزيل: unzip -t دون أخطاء. حجم ملف APK المستخرج 4,130,709 bytes، وSHA-256 = 32875165c98606a60e27c279bc4329738fbeb7ef4b4e1cb44f7eaadcb5e429e8.
- تمت قراءة assets/capacitor.config.json من APK والتحقق من appId وappName وwebDir؛ كما ظهر appId نفسه في strings للملف.
- تشغيل PR run #47860820710 أُلغي أثناء Gradle ولم ينتج artifact؛ لا يُحسب كنجاح مستقل.

روابط الأدلة:
- Run: https://github.com/mosabosama2030-oss/Fleet-commander-/actions/runs/47860810802
- Artifact: https://github.com/mosabosama2030-oss/Fleet-commander-/actions/runs/47860810802/artifacts/16078750970

### تحسين CI بعد البناء الأول
- تمت ترقية actions/upload-artifact من v4.6.2 إلى v7.0.2 المثبت على SHA كامل؛ إصدار v7 يستخدم Node 24، لإزالة تحذير Node 20 الذي ظهر في سجل البناء الأول.
- أضيف اختبار للتحقق من قواعد .gitignore الخاصة بـnode_modules ومخرجات Android وملفات signing و.env.
- ينتظر هذان التعديلان تشغيل PR CI على HEAD الجديد؛ لا تُنسب نتيجة run #47860810802 إلى التعديلات اللاحقة.

### قيود لم تُغلق
- package-lock.json الناتج محفوظ داخل artifact فقط ولم يُعتمد بعد كملف source في الفرع؛ لذلك لا تعتبر شجرة الاعتماديات العابرة مثبتة في Git بعد.
- مجلد android/ أُنشئ على runner ولم يُحفظ كمصدر native دائم في المستودع. يلزم اعتماد/تثبيت مشروع Android الناتج ومراجعته قبل Plugins أو تخصيص Kotlin/Gradle.
- APK هو Debug build فقط؛ لم يُختبر تثبيته أو تشغيله على جهاز Android فعلي ضمن هذه المهمة.
- لا يوجد تكامل تشغيلي مع Backend أو Auth أو قاعدة بيانات أو بيانات الرحلات. لا يحقق هذا build تعريف Integrated Release.

**حالة المرحلة:** Capacitor Android debug bootstrap = FIXED_AND_TESTED على commit المذكور أعلاه. Integrated release = BLOCKED / NOT_RUN حتى إغلاق G0 وG3 وG4.

## 11. إعادة التحقق على رأس PR النهائي — VERIFIED

GitHub Actions PR run #47861975261 على HEAD `dc3198b755a14e751be3368a4a3c487773a32b99` اكتمل بنتيجة SUCCESS بعد ترقية upload-artifact وإضافة اختبار .gitignore:
- الاختبارات: 6 total / 6 pass / 0 fail.
- Android SDK setup، dependency installation، Capacitor Android project generation، وweb sync: PASS.
- Gradle: BUILD SUCCESSFUL in 1m 5s.
- APK existence check ورفع artifact: PASS.
- upload-artifact v7.0.2 pinned SHA: cf430e030ddbb5b0abf93d22962f4752f3646cd9.
- Artifact ID: 16077827868؛ SHA-256 للـZIP: 366a58dd91cde38ef24539c2d4c7579daf3cce02becd8b7a449bba13f914dade؛ retention حتى 2026-12-14T16:06:55Z.
- تم تنزيل الـartifact وفحص ZIP دون أخطاء، ثم فحص capacitor.config.json داخل APK؛ App ID مطابق.
- SHA-256 للـAPK من هذا التشغيل: bcd6675c2146639fc3b737706fdc01354543fabc96206ee79fcc55fa4cc14463.

روابط:
- PR run: https://github.com/mosabosama2030-oss/Fleet-commander-/actions/runs/47861975261
- Artifact: https://github.com/mosabosama2030-oss/Fleet-commander-/actions/runs/47861975261/artifacts/16077827868

**الحالة:** Capacitor debug bootstrap = FIXED_AND_TESTED على رأس PR الحالي. لم يُجرَ تثبيت أو تشغيل على هاتف فعلي. Integrated application = BLOCKED / NOT_RUN على G0/G3/G4.