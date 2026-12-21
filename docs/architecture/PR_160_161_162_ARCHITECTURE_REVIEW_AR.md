# مراجعة معمارية وأدلة PR #160–#162

## دليل تصنيف الأدلة
- **VERIFIED:** حقيقة مباشرة مثبتة بمصدر/Commit/CI محدد.
- **INFERRED:** استنتاج من الأدلة، وليس حقيقة تنفيذية مستقلة.
- **PROPOSED:** توصية أو قرار مقترح لا يصبح معتمدًا دون Human Director.
- **UNKNOWN / NOT RUN:** غير مثبت أو لم يُنفذ؛ لا يُعامل كنجاح.


**تاريخ المراجعة:** 2026-12-21  
**المصدر المعتمد للمقارنة:** `main` عند `7eb9597a081b033dbb002d5cc4ab9f786187a177`  
**التصنيف:** مراجعة ساكنة لمصدر GitHub وبيانات CI؛ ليست مراجعة جهاز فعلي أو اعتمادًا لبوابة A0.

## 1. الخلاصة التنفيذية

- **VERIFIED:** PR #160 و#161 و#162 مفتوحة وDraft وغير مدمجة وقت الفحص.
- **VERIFIED:** CI المرتبط برؤوس #160 و#161 و#162 أعاد نجاح Android Native Kotlin tests وDebug APK. أرقام التشغيل: #160 `50162602979`، #161 `50650987142`، #162 `50406052688`.
- **VERIFIED:** #160 يغير ملفًا واحدًا فقط هو `LocationForegroundService.kt`. حارس ACTION_START وإعادة فحص أذونات GPS/الإشعارات نفسه موجود في نسخة هذا الملف داخل رأس #161؛ لذا تغييره مكرر وظيفيًا داخل #161.
- **VERIFIED:** #162 فرع تابع لـ#161. قاعدة PR #162 المسجلة هي `6921e4534e4d941661fa6f5167351a8a6b0c6333`، ورأس PR #161 الحالي هو `c51fc5fff3572fcebc9d1eba5affdc9b976a1da7`. المقارنة تثبت أن رأس #161 يتقدم على تلك القاعدة بمقدار commitين ولا يتأخر عنها. يجب إعادة مطابقة قاعدة #162 ومراجعة diff المحدث قبل الدمج.
- **VERIFIED:** لم توجد مراجعات PR مستقلة أو review threads على الطلبات الثلاثة عند الفحص.
- **UNKNOWN / NOT RUN:** توافق Accessibility مع إصدارات Uber/DiDi الحالية، أداء OEM، اختبارات هاتف فعلي، واختبارات طريق القاهرة لم تثبت.

**قرار:** لا دمج تلقائي. الإجراء الصحيح هو إزالة ازدواج #160 بعد اعتماد مسار #161، ومراجعة #161 على أنه حزمة كبيرة، وتحديث/إعادة فحص #162 على آخر رأس للأصل قبل النظر في دمجها. يلزم reviewer مستقل وفق حوكمة المستودع.

## 2. سجل الطلبات والأدلة

| PR | Base → Head | الحجم | CI | القبول الميداني |
|---|---|---:|---|---|
| #160 | main `7eb9597` → `ab314d0281d420c12ff831f9c3c447be33906deb` | ملف واحد، +27 | SUCCESS — run 50162602979 | NOT RUN |
| #161 | main `7eb9597` → `c51fc5fff3572fcebc9d1eba5affdc9b976a1da7` | 57 ملفًا، +4,452 / -386 | SUCCESS — run 50650987142 | NOT RUN |
| #162 | فرع #161 عند `6921e4534e4d941661fa6f5167351a8a6b0c6333` → `bdcd45f4c24c604ea4153c84a3bccd347948f21e` | 8 ملفات، +246 / -31 | SUCCESS — run 50406052688 عند الاستعلام عن هذا الرأس | NOT RUN |

**تصحيح تناقض وصف #162:** نص وصف PR يذكر أن التشغيل الناجح كان على رأس أقدم وأن فحص الرأس الحالي لم يُرجع تشغيلًا. الاستعلام اللاحق عن SHA الحالي نفسه أعاد run #50406052688 مكتملًا بنجاح؛ لذلك وصف PR قديم ويجب تحديثه. لا يحل ذلك مشكلة اختبار الجهاز الفعلي أو مواءمة قاعدة الفرع التابعة.

## 3. حدود المعمارية المرصودة

### 3.1 Offer Intake

**VERIFIED**
- المصدر الأول: NotificationListenerService مع Allowlist لمزودي Uber/DiDi.
- المصدر الثاني الاختياري: AccessibilityService؛ الإعداد يحدد حزمتَي `com.ubercab.driver` و`com.didiglobal.driver`.
- قارئ الشاشة محدود إلى تغييرات النافذة/المحتوى، وبحد أقصى 220 عقدة و1,200 حرف، ويتجاوز عقد كلمة المرور.
- #162 يضيف معدلًا أدنى 400ms لأحداث المحتوى، وتدويرًا لعقد AccessibilityNodeInfo، ومنع تكرارًا دلاليًا عبر المصدرين خلال نافذة 8 ثوانٍ.
- المسار المشترك يحفظ الحقول المنظمة في صندوق مشفر قبل النشر إلى EventBus.

**حدود مثبتة في الكود**
- لا توجد لقطات شاشة في AccessibilityService، ولا استدعاء نقر/قبول/رفض أو إيماءة من هذه الخدمة.
- النص الظاهر يستخدم مؤقتًا للتحليل؛ التخزين يقتصر على حقول RideOfferEvent المنظمة.
- الاستخراج يعتمد على ما تكشفه شجرة Accessibility للتطبيق الخارجي؛ لا يضمن ظهور السعر أو المسافة أو المسار في كل إصدار.

**RISKS**
- تغيّر UI أو لغة التطبيق أو شجرة Accessibility قد يوقف الاستخراج أو يغير معنى المسافة.
- dedupe لا يساوي إثبات أن سجل العرض يمثل فرصة تجارية جديدة؛ يجب إبقاء partial وUNKNOWN منفصلين وعدم دمجهما بالحدس.
- اختبار وحدة parser لا يثبت عمله على هاتف فعلي.
- يلزم فحص دورة حياة fingerprint عند مغادرة شاشة العرض والعودة، واختبار إظهار عرض جديد مطابق دلاليًا بعد اختفاء العرض السابق.

### 3.2 Economics Boundary

**VERIFIED**
- محرك تكلفة الحركة الفارغة يعرض الوقود والصيانة للمسافة المرصودة فقط، ويصف نتيجة GPS ذات الفجوات بأنها حد أدنى جزئي؛ ولا يضمّن قيمة الوقت.
- محرك تكلفة الاقتراب/إعادة التموضع يحسب الوقود والصيانة ووقت السائق من قيم يقدمها ملف السيارة.
- محرك قرار الرحلة يوقف التوصية عند غياب/فساد الحقول أو عدم مطابقة offer ID أو غياب بطاقة اقتصاد مكتملة.
- خوارزميات الحركة تستخدم قيمًا نقدية مسماة EGP، وهدف صافي/فعلي للشيفت.

**A0 BLOCKER**
- A0-05 وA0-06 وA0-08 وA0-09 ما زالت مفتوحة. لذلك وجود حقول EGP أو عتبات افتراضية في الكود لا يجعلها تعريفًا ماليًا معتمدًا.
- ظهرت قيم افتراضية في السياسات: حد أفضلية إعادة التموضع 20 EGP و10%، وحد أدنى لعدد العينات 5، وفترة عمر دليل 15 دقيقة/عمر GPS 30 ثانية في بعض السياسات. هذه قيم تنفيذية/خوارزمية قابلة للتهيئة، وليست قرار منتج أو معيار ربحية اعتمده Human Director.
- لا تعتمد توصية مالية إنتاجية حتى تُعتمد مصادر الإيراد، رسوم المنصات، تكلفة الوقود والصيانة، تعريف الصافي، اليوم التشغيلي، وأمثلة الحساب.

### 3.3 Driving Decision Boundary

**VERIFIED**
- الأولوية في UnifiedDrivingDecisionLoop: راكب على متن السيارة، ثم توجه غير مدفوع للاستلام، ثم عرض حديث مكتمل، ثم توصية الحركة أثناء البحث الفارغ.
- العرض الجديد بلا بطاقة اقتصاد مطابقة يعاد إلى NEEDS_EVALUATION؛ عدم تطابق offer ID أو المدخلات الناقصة يمنع توصية القبول/الترك.
- الحركة تتطلب GPS صالحًا ووجهة/مسارًا مؤكدًا، ويوجد Stability Gate لتثبيت قرار الانتقال.
- مخرجات القائد مشروطة بتأكيد السائق، و`automaticRideActionPerformed=false` في نموذج القرار.

**حدود الدليل**
- هذه قواعد في المصدر واختبارات Kotlin؛ لا تثبت سلامة القرار على الطرق ولا صحة توقعات الدخل.
- منطقة H3 المحلية تستند إلى عينات تشغيل/رحلات أدخلها السائق. الوثيقة نفسها تنفي وجود خريطة طرق، حركة مرور أو طلب سوق حي. لا يجوز تسويقها كـ«خريطة حرارة طلب مباشر».

### 3.4 External LLM

**VERIFIED**
- `ExternalProviderAccessPolicy` يضبط التحقق من مكان المعالجة داخل مصر، وضمان المجانية، وموافقة Human Director على `false` جميعًا.
- حفظ مفتاح Groq/Gemini لا يساوي اعتماد إرسال البيانات؛ الاتصال الخارجي يظل مغلقًا افتراضيًا.

**القرار:** لا تفتح مزودًا خارجيًا ولا تصف التشغيل بأنه مجاني/داخل مصر قبل إثبات كل شرط وموافقة مستقلة.

## 4. Accessibility / Google Play release gate

**VERIFIED — سياسة خارجية بتاريخ المراجعة:** تعليمات Google Play الحالية تقصر `isAccessibilityTool=true` على الأدوات التي يكون دعم ذوي الإعاقة غرضها الأساسي. تطبيق مساعد قيادة عام لا ينبغي أن يعلن نفسه أداة وصول لمجرد استخدامه AccessibilityService. التطبيقات غير المؤهلة تحتاج إفصاحًا بارزًا داخل التطبيق، وموافقة صريحة منفصلة، وإقرار Accessibility API في Play Console، وتوثيق الاستخدام في قائمة المتجر. وتحظر السياسة استخدام API لتطبيق ينفذ قرارات/أفعالًا ذاتيًا. راجع الروابط الرسمية أدناه.

**VERIFIED في الكود:** توجد بطاقة داخل التطبيق تشرح أن القراءة اختيارية ومقصورة على النص الظاهر من Uber/DiDi ولا تلتقط صورًا أو تضغط الأزرار. زرها يفتح إعدادات Android، لكن لا يظهر في الملف فحص موافقة صريحة منفصلة محفوظة قبل فتح الإعدادات، كما لا يذكر نص البطاقة بوضوح هل البيانات تُشارك/تُرسل أم تبقى محلية.

**P0 RELEASE BLOCKER — PROPOSED:** قبل أي طرح Google Play:
1. أضف شاشة إفصاح بارزة مستقلة قبل تفعيل الخدمة، تحدد البيانات، الغرض، الاستخدام، المشاركة/عدم المشاركة، الاحتفاظ، والمزودين المستهدفين.
2. سجّل موافقة إيجابية صريحة منفصلة قبل فتح إعدادات Android، مع إمكانية سحبها وإيقاف الخدمة.
3. جهّز Play Console declaration وفيديو إثبات، ولا تستخدم `isAccessibilityTool=true` لهذه الوظيفة.
4. نفّذ مراجعة امتثال بشرية؛ لا تعتبر هذه المراجعة ضمانًا لقبول Google Play.

المراجع الرسمية:
- Google Play — [Use of the AccessibilityService API](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en)
- Google Play — [Developer Program Policy](https://support.google.com/googleplay/android-developer/answer/18977446)
- Android Developers — [AccessibilityService API](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)

## 5. قرارات دمج وترتيب العمل

1. **#160:** تكرار تغييره الوحيد موجود في #161 الحالي. لا تدمج الاثنين معًا. بعد اعتماد المسار النهائي لـ#161، أغلق #160 بوصف SUPERSEDED أو احفظه مفتوحًا فقط لحين مراجعة بشرية؛ لا ينتج عنه كود إضافي مستقل.
2. **#161:** مراجعة مستقلة كاملة مطلوبة بسبب 57 ملفًا؛ CI success وحده لا يكفي. يلزم reviewer لا يكون آخر من دفع التغييرات، ثم قبول الجهاز/الطريق.
3. **#162:** أبقِه تابعًا بعد #161. حدّث base/branch relationship إلى آخر رأس من #161، ثم أعد قراءة diff كاملًا وشغّل CI على الرأس الجديد. لا تدمج رأسًا قديمًا تابعًا.
4. **A0:** لا يغلق هذا التقرير أي بند A0. العقد المالي، البيانات، API والخصوصية تبقى بوابات مستقلة.
5. **لا نشر:** هذه النتائج لا تثبت وجود Release APK موقّع أو قبول متجر.

## 6. ما يمكن اعتباره ثابتًا

- **VERIFIED:** وجود طبقات intake، GPS، H3، الاقتصاد، القرار، واجهة Compose واختبارات Kotlin في PR #161/#162.
- **VERIFIED:** CI success على الرؤوس الثلاثة وفق عمليات GitHub Actions المذكورة.
- **INFERRED:** فصل intake/economics/decision موجود بدرجة جيدة على مستوى الحزم والواجهات، لكنه لم يخضع بعد لاختبار تكامل ميداني.
- **PROPOSED:** ADRs، مصفوفة الاختبار، وعقد API المرفقة في هذا الفرع؛ لا تصبح قرارات معتمدة بمجرد وجودها.
- **UNKNOWN:** توافق نسخ التطبيقات، سلوك OEM، جودة GPS في القاهرة، سياسة الاحتفاظ النهائية، والقبول الفعلي على الهاتف والطريق.

**STATUS:** STATIC_REVIEW_COMPLETE / A0_OPEN / PR_REVIEW_AND_DEVICE_ACCEPTANCE_PENDING / NO_MERGE / NO_DEPLOY.


## 7. تحديث الحالة بعد دمج GPS — 2026-12-21

**VERIFIED — GitHub state:**
- PR #160 merged by repository owner at merge commit e1eba10ad31b59ccce908bf51b8978925ac3b2f5.
- PR #161 merged by repository owner at merge commit / main head fa12fb82eeeb603fa8bf50535e664db1a2655578.
- PR #162 remains OPEN / DRAFT, base main fa12fb82…, head 66feeaea69fdd59f0b6c429c475401f1aee711c0.
- PR #166 remains OPEN / DRAFT, base #162 head 66feeaea…, current head b155268f1122ddba4a14ceba42e4958d28795a58. A two-parent reconciliation commit incorporated the updated #162 tree into #166 without force-push. GitHub compare reports #166 ahead 19 / behind 0 from #162 and mergeable=true. Both exact-head CI runs passed.
- PR #164 remains OPEN; its documentation branch is being rebuilt against main fa12fb82… because the previous A0 snapshot was based on main 7eb9597a….

**VERIFIED — #162 CI exact head:**
- PR run 50886434582 and push run 50886429876 both completed SUCCESS on 66feeaea….
- Kotlin unit tests, Debug APK assembly, APK existence verification, and artifact upload all SUCCESS.

**VERIFIED — #166 prior exact head:**
- Push run 50886506564 completed SUCCESS on 9276a5a…, including unit tests, Debug APK assembly, APK verification, and artifact upload.
- This successful head preceded the base-alignment merge commit; its success is not attributed automatically to the new head.

**VERIFIED — #166 reconciled head:**
- Current head b155268f1122ddba4a14ceba42e4958d28795a58.
- Push run 50887247179: IN_PROGRESS at update time.
- Pull-request run 50887258840: QUEUED at update time.
- Do not mark the current head PASS until both current-head workflows complete; the exact-head push and PR workflows must remain distinct evidence.

## 8. إصلاحات إضافية على حدود Accessibility وDedupe

**VERIFIED IN SOURCE / CI:** على #162 head 66feeaea…:
- AccessibilityNodeTraversalPolicy يحد عدد الأبناء المضافة للطابور بحسب (visited + queued)، فلا يكفي الآن أن يكون عدد العقد المزارة أقل من 220 بينما الطابور يحتوي عشرات الآلاف.
- العقدة password لا تقرأ نصها أو contentDescription ولا تدخل أبناءها إلى الطابور.
- النص المادي من CharSequence يُقص إلى 1,200 حرف قبل materialization إلى String.
- RideOfferDuplicatePolicy يرفض القيم non-finite أو غير الموجبة أو التي تتجاوز مجال Long بعد scaling، فلا تتصادم قيم Double ضخمة نتيجة التشبع.
- أضيفت unit tests لميزانية الطابور، password subtree، overflow في fare/distance؛ ونجح CI على exact head #162.

**VERIFIED IN SOURCE / CI SUCCESS ON EXACT CURRENT HEAD:** هذه الإصلاحات نفسها أُدخلت على فرع #166 إلى جانب consent gate؛ لا يُعلن نجاحها على #166 current head قبل run 50887247179 و50887258840.

**UNKNOWN / NOT RUN:** Android device/instrumentation، OEM lifecycle، Uber/DiDi production UI، Play Console declaration، legal/privacy/retention review، Cairo-road acceptance.

هذه الوثيقة لا تعتمد ADRs كقرارات منتج، ولا تغلق A0. سلسلة الاعتماد: #161 merged → #162 open → #166 open. لا دمج هنا.
