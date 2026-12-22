# مصفوفة اختبار وقبول PR #160–#162 — GROK-2

## دليل تصنيف الأدلة
- **VERIFIED:** حقيقة مباشرة مثبتة بمصدر/Commit/CI محدد.
- **INFERRED:** استنتاج من الأدلة، وليس حقيقة تنفيذية مستقلة.
- **PROPOSED:** توصية أو قرار مقترح لا يصبح معتمدًا دون Human Director.
- **UNKNOWN / NOT RUN:** غير مثبت أو لم يُنفذ؛ لا يُعامل كنجاح.


**التاريخ:** 2026-12-21  
**Base SHA:** `7eb9597a081b033dbb002d5cc4ab9f786187a177`  
**الغرض:** تحويل مراجعة المعمارية إلى حالات قابلة للتنفيذ. هذه وثيقة اختبار مقترحة وليست إثبات تشغيل.

## 1. حالات التنفيذ الحالية

| النطاق | الرأس/التشغيل | النتيجة | ما لا تغطيه |
|---|---|---|---|
| PR #160 | `ab314d0281d420c12ff831f9c3c447be33906deb` / run 50162602979 | CI SUCCESS؛ PR merged | صلاحيات حقيقية بعد revoke، OEM، هاتف فعلي |
| PR #161 | `c51fc5fff3572fcebc9d1eba5affdc9b976a1da7` / run 50650987142 | CI SUCCESS؛ PR merged | GPS القاهرة، خريطة طرق، Uber/DiDi UI |
| PR #162 | `5b47c97bc8b9f328193ff5837e456b6796d81d71` / runs 50888913727 + 50888924207 | CI SUCCESS exact head | ضغط/تبديل تطبيقات على الهاتف، قبول القاهرة |
| PR #166 | `89985ba7186397fd3ae27608653baad9fad63a8e` / push 50889053073 + PR 50889062369 | CI SUCCESS exact head | هاتف فعلي / Play Console / القاهرة NOT RUN |
| هاتف فعلي / طريق | — | NOT RUN | كل الحالات أدناه التي تتطلب جهازًا |

CI job: `Kotlin Native unit tests and debug APK`؛ تضمنت الخطوات Run unit tests وAssemble Debug APK والتحقق من APK ورفع artifact. لا تعادل Release أو قبول جهاز.

## 2. مصفوفة الاختبار

| ID | المجال | السيناريو / المدخل | المتوقع | مستوى التنفيذ | الحالة الحالية |
|---|---|---|---|---|---|
| GPS-01 | إذن الموقع | fine + notifications granted | يبدأ tracking بعد ACTION_START الصريح | Unit + Device | CI SUCCESS؛ Device NOT RUN |
| GPS-02 | إذن الموقع | coarse فقط حسب API level | القرار يطابق LocationTrackingPermissionPolicy | Unit + Device | CI SUCCESS؛ Device NOT RUN |
| GPS-03 | إذن الموقع | سحب fine/coarse أثناء التتبع ثم إعادة START | إعادة التحقق؛ منع/إيقاف آمن مع حفظ آخر aggregate | Device | NOT RUN |
| GPS-04 | FGS | null/unknown action | لا يبدأ tracking | Unit + Device | CI SUCCESS؛ Device NOT RUN |
| GPS-05 | FGS | ACTION_STOP أو ACTION_CLEAR_AND_STOP | يسمح بالإيقاف/المسح ولا يمنعه حارس START | Device | NOT RUN |
| GPS-06 | موقع | accuracy سيئة، timestamp رجعي، قفزة غير منطقية | رفض النقطة وعدم اختراع مسافة | Unit | CI SUCCESS |
| GPS-07 | gap | انقطاع أكثر من 60 ثانية | تثبيت anchor جديد، لا تُحسب المسافة المفقودة | Unit + Device | CI SUCCESS؛ Device NOT RUN |
| GPS-08 | H3 | تغيير خلية عند الحد الفاصل | لا يعتمد التغيير قبل ملاحظتين متتاليتين مقبولتين | Unit + Drive | CI SUCCESS؛ Drive NOT RUN |
| INTAKE-01 | Package gate | حدث من package غير Uber/DiDi | لا قراءة ولا event | Unit + Device | CI SUCCESS جزئي؛ Device NOT RUN |
| INTAKE-02 | Accessibility | عقد password | لا يُضاف النص للنتيجة | Unit/Instrumentation | CI يغطي parser/سياسة جزئية؛ Instrumentation NOT RUN |
| INTAKE-03 | Bounds | أكثر من 220 node أو 1,200 char | traversal محدود ولا crash ولا تسريب عقد | Unit/Device | NOT RUN على Android framework |
| INTAKE-04 | Lifecycle | root null أو package mismatch أو مغادرة شاشة العرض والعودة | لا crash؛ لا يبقى fingerprint قديم يمنع عرضًا جديدًا | Instrumentation + Device | NOT RUN |
| INTAKE-05 | Consent | تشغيل الخدمة دون إفصاح/موافقة داخلية | لا تبدأ الخدمة قبل الإفصاح والموافقة المطلوبة | UI/Device/Play | NOT VERIFIED؛ Release blocker |
| INTAKE-06 | Privacy | parser/log/error path | لا raw screen/notification text في التخزين أو logs | Unit + source audit | جزئي؛ يلزم تدقيق كل مسارات الأخطاء |
| INTAKE-07 | Source disable | تعطيل Access service من Android | يتوقف event intake وتظهر حالة disabled بعد refresh | Device | NOT RUN |
| INTAKE-08 | Real UI | Uber/DiDi عرض فعلي، عربي/إنجليزي، نافذة منبثقة | استخراج الحقول الصحيحة ومعنى المسافة دون نقر | Device | NOT RUN |
| INTAKE-09 | Queue bound | root بعقد أبناء كثيرة جدًا (>220) | عدد العقد المزارة + الموضوعة في الطابور لا يتجاوز 220 | Unit + Device | Unit CI SUCCESS على #162 head 66fee؛ Device NOT RUN |
| INTAKE-10 | Password subtree | عقدة password ذات descendants نصية | لا تقرأ العقدة ولا تزور descendants | Unit policy + Device | Unit CI SUCCESS على #162 head 66fee؛ Android framework NOT RUN |
| INTAKE-11 | Text bound | CharSequence أكبر من 1,200 حرف | قص قبل materialization؛ لا يتجاوز buffer الحد | Unit/source + Device | Source fix؛ CI SUCCESS على #162 head 66fee؛ Device NOT RUN |
| INTAKE-12 | Stale Accessibility node | نافذة التطبيق تتغير/عقدة تختفي أثناء traversal أو recycle | getter/getChild/recycle failure لا يسبب crash؛ password uncertainty تمنع traversal | Unit/source audit + Device | Source guard + CI SUCCESS exact #162/#166; Device NOT RUN |
| INTAKE-13 | Notification extras | CharSequence ضخم أو unparcel/getCharSequence يرمي exception | قص قبل String conversion؛ كل جزء وعدد الأجزاء والجسم الكلي bounded؛ تجاهل القيمة غير القابلة للقراءة | Unit + Device | Policy regression tests + CI SUCCESS exact #162/#166; Device NOT RUN |
| DEDUPE-01 | Cross-source | نفس العرض في Notification وAccessibility خلال 8s | صف واحد/نشر واحد | Unit | CI SUCCESS |
| DEDUPE-02 | Difference | اختلاف fare أو currency أو provider أو route | لا دمج | Unit | CI SUCCESS جزئي |
| DEDUPE-03 | Distance | اختلاف distance meaning أو قيمة بعد rounding | لا دمج إلا وفق policy | Unit | CI SUCCESS |
| DEDUPE-04 | Partial | نقص fare/route أو distance meaning UNKNOWN | يحتفظ بالحدث الجزئي ولا يخمن | Unit | CI SUCCESS |
| DEDUPE-05 | Ordering | timestamp قديم أو خارج نافذة 8s | لا يعد duplicate وفق حدود الدالة | Unit | CI SUCCESS |
| DEDUPE-06 | Concurrency | مزودان يكتبان في وقت واحد | serialized persistence-before-publish | Instrumentation/Stress | Unit path present; storage stress NOT RUN |
| DEDUPE-07 | Numeric overflow | fare/distance = NaN/Infinity/Double.MAX_VALUE أو overflow بعد scaling | لا تكوين signature متصادم؛ يحتفظ بالحدث الجزئي/غير الصالح دون دمجه | Unit | Overflow regression CI SUCCESS على #162 head 66fee |
| ECON-01 | Economics | عرض بلا fare basis أو commission أو pickup/return costs | NEEDS_DATA؛ لا ACCEPT/SKIP | Unit | CI SUCCESS |
| ECON-02 | Economics | card.offerId لا يطابق live offer id | NEEDS_DATA؛ لا يستخدم الحساب القديم | Unit | CI SUCCESS |
| ECON-03 | Money | NaN/Infinity/negative/implausible costs | INVALID/NEEDS_DATA | Unit | CI SUCCESS |
| ECON-04 | A0 financial gate | thresholds or net definitions unapproved | لا تعتبر النتيجة قاعدة مالية معتمدة أو توصية إنتاجية | Human + QA | NOT APPROVED |
| DRIVE-01 | Phase priority | PASSENGER_ONBOARD مع عرض حي | CONTINUE_PASSENGER_TRIP | Unit | CI SUCCESS |
| DRIVE-02 | Phase priority | APPROACHING_PICKUP_UNPAID مع عرض حي | CONTINUE_TO_PICKUP | Unit | CI SUCCESS |
| DRIVE-03 | Phase unknown | لا phase محددة | NEEDS_DATA | Unit | CI SUCCESS |
| DRIVE-04 | Freshness | عرض أقدم من حد freshness | لا يُعرض كعرض حي صالح | Unit | CI SUCCESS |
| DRIVE-05 | Stability | MOVE إلى zone واحدة | ملاحظتان بفاصل ومدة الثبات المحددة | Unit + Drive | CI SUCCESS؛ Drive NOT RUN |
| DRIVE-06 | Safety | GPS stale أو route stale/غير مؤكد | HOLD_POSITION / NEEDS_DATA | Unit | CI SUCCESS |
| DRIVE-07 | Stop | STOP_AND_WAIT | لا تؤخره بوابة ثبات حركة | Unit | CI SUCCESS |
| DRIVE-08 | No actions | كل الحالات | confirmation=true وautomatic=false ولا performAction | Unit + Static | CI SUCCESS جزئي؛ Static audit مطلوب |
| DRIVE-09 | UI | المركبة تتحرك بسرعة أعلى من threshold | Voice-only؛ لا تفاعل شاشة | Device | NOT RUN |
| H3-01 | Evidence | لا توجد عينة شخصية مطابقة للخلية | خلية محايدة، لا طلب سوق افتراضي | Unit + Device | CI SUCCESS؛ Device NOT RUN |
| H3-02 | Source | named zone لا يطابق H3 key | لا يربط بعينة H3 خطأ | Unit | CI SUCCESS |
| H3-03 | Road context | القاهرة خارج بيانات H3 | لا يدعي map/traffic/live demand | Human review | LIMIT DOCUMENTED |
| A11Y-01 | Play policy | غير accessibility tool | disclosure + affirmative consent + Play declaration | Release gate | NOT VERIFIED |
| API-01 | Contract | Android/Web payloads | contract tests بعد اعتماد A0-14/15 | API CI | NOT STARTED |

## 3. مجموعات قبول جهاز/طريق إلزامية

### A. هاتف Android المستهدف
1. ثبت/شغل التطبيق على نسخة Android الفعلية، ثم أعد تشغيل الهاتف والتطبيق.
2. راجع حالة Notification Access وAccessibility Service وأذونات GPS/الإشعارات بعد المنح وبعد السحب.
3. اختبر Uber Driver فقط ثم DiDi Captain فقط؛ تأكد من عدم التقاط تطبيقات أخرى.
4. اختبر شاشة عروض عادية، شاشة حساب/إعدادات، عرض جزئي، عرض مكتمل، وإخفاء العرض ثم عودته.
5. افحص عدم وجود clicks أو gestures أو screenshots، وراجع inbox/logs للتأكد من عدم بقاء نص الشاشة الخام.
6. اختبر وصول مصدرين متزامنين وتكرار/إعادة تشغيل الخدمة.
7. اختبر GPS مع مبانٍ مرتفعة، فقد GPS، دقة رديئة، انقطاع طويل، وإذن مسحوب.

### B. قبول طريق القاهرة
- المسار: قيادة آمنة داخل نطاق تشغيل يحدده المدير؛ لا اختبار أثناء انشغال السائق بالتفاعل مع الهاتف.
- سجّل مرجع GPS مستقلًا، عداد السيارة، زمن الإشارات، مناطق H3، ووقت بداية/نهاية كل مرحلة.
- افصل البحث الفارغ، الذهاب إلى pickup، والراكب داخل السيارة.
- قارن المسافة المرصودة بالعداد؛ راجع الفجوات دون ملئها بتقدير غير مؤكد.
- نفّذ تجارب STOP/WAIT وMOVE كتوصيات فقط؛ لا تنفذ سلوكًا غير آمن لإثبات المحرك.
- لا تعلن دقة أو وفرًا ماليًا قبل عينة كافية ومقارنة موثقة.

## 4. معايير خروج QA

لا يُعلن FIXED_AND_TESTED إلا إذا:
- نجح اختبار الوحدة على exact head المعني.
- نجحت build + APK verification على exact head.
- تمت مراجعة مستقلة للديف.
- تم إتمام اختبار الجهاز للحالات التي تعتمد Android framework/third-party app.
- تم إتمام قبول الطريق أو وسمه بوضوح NOT RUN مع منع الإصدار الميداني.
- كل قيمة مالية أو policy threshold تحمل مصدرًا معتمدًا أو تظهر UNKNOWN.
- لم يتغير أي قرار A0 أو قاعدة مالية دون موافقة Human Director.

**STATUS:** TEST_MATRIX_PROPOSED / CI_VERIFIED_FOR_LISTED_HEADS / DEVICE_AND_CAIRO_ACCEPTANCE_NOT_RUN / QA_SIGNOFF_PENDING.


## 5. اختبار موافقة قراءة الشاشة — PR #166

**Current reconciled head:** `89985ba7186397fd3ae27608653baad9fad63a8e`  
**Base:** PR #162 exact head `5b47c97bc8b9f328193ff5837e456b6796d81d71`.

**Current-head CI:** push run `50889053073` and pull_request run `50889062369` — **SUCCESS** on exact current head. Unit tests, Debug APK assembly, APK verification and artifact upload all SUCCESS.

**Current #162 intake CI:** push run `50888913727` and pull_request run `50888924207` — **SUCCESS** on exact #162 head, including the shared notification-text and stale-node hardening.

| ID | السيناريو | المتوقع | الحالة |
|---|---|---|---|
| CONSENT-01 | لا توجد موافقة أو نسخة قديمة | AccessibilityService لا تجلب root ولا تقرأ النص | Source gate present; CI SUCCESS; Device NOT RUN |
| CONSENT-02 | موافقة النسخة الحالية | السماح بقراءة الحقول بعد package allowlist | Version helper + UI grant; CI SUCCESS; Device NOT RUN |
| CONSENT-03 | سحب الموافقة قبل callback | لا يبدأ screen read بعد اكتمال السحب | Shared consent lock; concurrency unit test CI SUCCESS; Device NOT RUN |
| CONSENT-04 | سحب الموافقة أثناء bounded read أو بين parsing وpersist | تنتظر عملية السحب القسم الحرج؛ وبعد اكتمالها لا يُحفظ/ينشر حدث جديد | Read and final append/publish are gated; concurrency unit CI SUCCESS; Device NOT RUN |
| CONSENT-05 | تغيّر disclosure version | الموافقة القديمة لا تُقبل | Unit test; CI SUCCESS |
| CONSENT-06 | الخدمة مفعّلة في Android دون موافقة داخل التطبيق | لا قراءة حتى موافقة Fleet Commander | Static gate; Device NOT RUN |
| CONSENT-07 | الرجوع من إعدادات Android | Refresh يعرض حالة الخدمة والموافقة | UI path present; Device NOT RUN |

**Failure/fix trace:** run `50877644772` على الرأس السابق `7079adabe5231039fd1248f67f4a5be85da5b927` فشل في Kotlin compilation بسبب مرجع `appContext`؛ عُرّف application context في الرأس الحالي ثم نجح run `50878738777`.

**Acceptance status:** CI_VERIFIED_FOR_EXACT_HEAD / ANDROID_DEVICE_AND_UBER_DIDI_UI_NOT_RUN / PLAY_CONSOLE_NOT_VERIFIED / CAIRO_ROAD_ACCEPTANCE_NOT_RUN.

## 6. تحديث اختبار بوابة الموافقة وإعادة المحاولة — 2026-12-22

### سلسلة الاعتمادية

| الطبقة | PR | التبعية | الحالة |
|---|---:|---|---|
| جودة intake | #162 | main | CI سابق exact-head SUCCESS |
| موافقة + retry | #168 | #162 | CI exact-head 7662769... SUCCESS |
| consent generation + disclosure v2 | #170 | #168 | CI exact-head 960ae37374396b90e695a8e72fd55c3a5e621617 SUCCESS |
| وثائق A0/المعمارية | #164 | main | وثائق فقط؛ لا product CI |

PR #166 مسار سابق يحتوي موافقة الشاشة ذاتها التي جُمعت داخل #168. اتركه للمراجعة وقرار Human Director؛ لا تدمج #166 مع #168.

### مصفوفة consent-generation — VERIFIED SOURCE + CI

| ID | السيناريو | السلوك المطلوب | الاختبار/الدليل | حالة الدليل |
|---|---|---|---|---|
| GEN-01 | snapshot يقرأ تحت generation A | يحتفظ بهوية A طوال المعالجة | captured generation remains current | Unit CI SUCCESS |
| GEN-02 | revoke ثم regrant | generation يتغير ولا يقبل A | revokeAndRegrantRotateGenerationAndInvalidateQueuedSnapshot | Unit CI SUCCESS |
| GEN-03 | final write يحمل generation قديمًا | لا ينفذ append/publish action | staleGenerationCannotEnterFinalPersistenceCriticalSection / runIfCurrent | Unit CI SUCCESS |
| GEN-04 | SharedPreferences commit يفشل | لا يتغير generation | failedPreferenceCommitDoesNotRotateGeneration | Unit CI SUCCESS |
| GEN-05 | commit ناجح | تدوير generation | successfulPreferenceCommitRotatesGeneration | Unit CI SUCCESS |
| GEN-06 | الإفصاح يتغير من v1 إلى v2 | قبول v1 يُرفض وتتطلب الموافقة مجددًا | AccessibilityScreenConsentTest version gate | Unit CI SUCCESS |
| GEN-07 | CharSequence framework قديم/معطوب | لا ينهار parser/service على length/subSequence | bounded helper + safelySkipsCharSequencesThatThrow | Unit CI SUCCESS |
| GEN-08 | coroutine قديمة بعد revoke/regrant | رفض الحفظ والنشر؛ تحرير fingerprint الخاص بالمحاولة القديمة | captured token required at final encrypted append/publish | Static + unit CI; device NOT RUN |

### أدلة التشغيل الدقيقة — VERIFIED

- PR #168 head 7662769ae940ad5a15f5284780fa12fac6a6b8eb: pull_request run 51110752011 SUCCESS.
- PR #170 current head 960ae37374396b90e695a8e72fd55c3a5e621617:
  - Push run 51118370339: SUCCESS.
  - Pull-request run 51118396055: SUCCESS.
- كلا تشغيلَي #170 أكمل: Kotlin unit tests، Debug APK assembly، APK verification، artifact upload.

### حدود الاختبار — NOT RUN / UNKNOWN

- لم تُشغّل اختبارات Gradle محليًا خارج GitHub Actions.
- لا Android handset/instrumentation أو OEM lifecycle أو Uber/DiDi live app validation.
- لا Play Console declaration/review أو legal/privacy/retention acceptance.
- لا Cairo-road acceptance.
- لا independent security review مسجل حتى الآن.

QA STATE: EXACT_HEAD_CI_SUCCESS / CONSENT_GENERATION_UNIT_COVERAGE_PRESENT / INDEPENDENT_REVIEW_PENDING / DEVICE_ACCEPTANCE_NOT_RUN / A0_OPEN / NO_MERGE / NO_RELEASE.