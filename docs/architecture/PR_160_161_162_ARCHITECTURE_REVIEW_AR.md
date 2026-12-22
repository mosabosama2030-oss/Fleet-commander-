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


## 7. الحالة بعد مزامنة main والاعتماديات — 2026-12-21

**VERIFIED — GitHub state**
- PR #160 merged by repository owner at merge commit e1eba10ad31b59ccce908bf51b8978925ac3b2f5.
- PR #161 merged by repository owner at main head fa12fb82eeeb603fa8bf50535e664db1a2655578.
- PR #162 remains OPEN / DRAFT, base main fa12fb82..., current head 5b47c97bc8b9f328193ff5837e456b6796d81d71. Compare says ahead 19 / behind 0; no main commits missing.
- PR #166 remains OPEN / DRAFT, base #162 at 5b47c97..., current head 89985ba7186397fd3ae27608653baad9fad63a8e. Compare says ahead 24 / behind 0; diff contains only the five consent-specific files.
- PR #164 remains OPEN / READY, base main fa12fb82..., current documentation head will be revalidated after this update.

**VERIFIED — CI exact heads**
- #162 push run 50888913727: SUCCESS.
- #162 pull_request run 50888924207: SUCCESS.
- #166 push run 50889053073: SUCCESS.
- #166 pull_request run 50889062369: SUCCESS.
- All four exact-head runs completed Kotlin Unit Tests, Debug APK assembly, APK verification and artifact upload.
- Main head fa12fb82... also passed run 50885295817.

## 8. Intake / privacy hardening delivered

**VERIFIED IN SOURCE + CI on exact current heads**
- Accessibility traversal counts both queued and visited nodes (max 220), preventing a wide parent from filling an unbounded queue.
- Password nodes and descendants are excluded; if password state cannot be read from a stale node, traversal fails closed.
- Stale Accessibility node property reads, child retrieval and recycle operations are guarded; transient window replacement must not crash or expand the traversal.
- CharSequence values from Accessibility and Notification extras are clipped before converting to String; notification body is bounded per-part, by part count and total length.
- Notification extras/parcels that fail to read are skipped safely.
- Numeric fare/distance dedupe conversion rejects NaN, infinity, non-positive, overflow and out-of-range values before Long conversion.
- Explicit consent is versioned; a process-wide lock serializes grant/revoke, screen read/parse and final encrypted append+publish. Revocation waits for an in-flight critical section.
- Notification-source persistence/publication keeps its pre-existing coroutine context; screen-source append/publish runs under the final consent critical section.
- Source audit found no performAction, dispatchGesture, performGlobalAction, screenshot or OCR APIs in the inspected intake/service/ingestor files.

**UNKNOWN / NOT RUN**
- Physical Android handset, actual Uber Driver / DiDi Captain UI variations, OEM process/lifecycle behavior, accessibility revocation under real OS callbacks, Play Console declaration, legal/privacy/retention review and Cairo-road acceptance.
- CI does not equal field acceptance and does not authorize release.

**STATUS:** #160/#161 MERGED BY OWNER / #162 + #166 OPEN DRAFT / EXACT-HEAD CI SUCCESS / A0 OPEN / DEVICE AND PLAY ACCEPTANCE NOT RUN / NO MERGE / NO DEPLOY.

## 9. متابعة سلسلة intake والموافقة — 2026-12-22

### الحالة الحالية — VERIFIED

- #162 هو أساس intake على main head fa12fb82eeeb603fa8bf50535e664db1a2655578، branch head 5b47c97bc8b9f328193ff5837e456b6796d81d71.
- #168 مبني على #162؛ يجمع تنفيذ الموافقة السابق من #166 مع إصلاح retry للعرض الثابت بعد فشل الإدخال.
- #170 مبني على #168 head 7662769ae940ad5a15f5284780fa12fac6a6b8eb؛ head الحالي 960ae37374396b90e695a8e72fd55c3a5e621617.
- #166 باقٍ OPEN / DRAFT لكنه ليس مسار دمج إضافيًا إلى جانب #168؛ محتوى الموافقة متضمن في #168. لا تُدمج الاثنين معًا.
- #164 فرع توثيقي مستقل فوق main، ولا يغيّر product code.
- لا توجد مراجعات PR مستقلة مسجلة في #162/#164/#166/#168/#170 عند آخر فحص.

### الإصلاح الأمني الإضافي — INFERRED / FIXED IN SOURCE

فحص مسار الموافقة كشف احتمالًا في الكود السابق: snapshot كان يُقرأ أثناء موافقة صحيحة، ثم ينتقل إلى coroutine غير متزامنة، وكان الحفظ النهائي يكتفي بالتحقق من كون الموافقة الحالية صحيحة. revoke ثم regrant قبل تنفيذ coroutine قد يجعل snapshot القديم يُقبل تحت موافقة جديدة. هذا INFERRED من control flow ولم يُعد إنتاجه على هاتف.

في #170 أصبح لكل grant/revoke ناجح consent generation مختلف. تلتقط قراءة الشاشة generation وتقدمه إلى ingestor؛ الحفظ المشفر والنشر لا يحدثان إلا إذا كان الجيل نفسه ما زال مقبولاً داخل القفل النهائي. كما أن فشل SharedPreferences.commit() لا يغيّر generation. تمت إضافة اختبارات للرفض بعد revoke/regrant ولحالة فشل commit.

### إفصاح البيانات — VERIFIED IN SOURCE

- الحقول المهيأة للحفظ تشمل وقت رصد العرض، ولا يوجد في نموذج العرض الحالي حقل pickup ETA/time.
- تم تصحيح نص الإفصاح كيلا يدعي استخراج وقت الالتقاط، وتم رفع disclosure version إلى 2. بذلك لا تُقبل موافقة محفوظة للنسخة 1، ويُطلب من المستخدم قبول النص المصحح.
- مسار CharSequence في قراءة Accessibility يستخدم الآن helper محدودًا وآمنًا من الاستثناءات بدل الوصول المباشر إلى length/subSequence.

### CI — VERIFIED ON EXACT HEAD

PR #168 head 7662769ae940ad5a15f5284780fa12fac6a6b8eb: pull_request run 51110752011 SUCCESS.
PR #170 head 960ae37374396b90e695a8e72fd55c3a5e621617:
- push run 51118370339 SUCCESS.
- pull_request run 51118396055 SUCCESS.
- كلا التشغيلين أكمل Kotlin unit tests، Debug APK assembly، APK verification وartifact upload.

### حدود القبول — UNKNOWN / NOT RUN

اختبارات CI ليست قبول هاتف. Physical handset/OEM lifecycle، تكامل Uber/DiDi الحقيقي، Play Console declaration، legal/privacy/retention، وCairo-road acceptance لم تُنفّذ. A0 يبقى OPEN. لا دمج ولا نشر ولا Release في هذا التحديث.