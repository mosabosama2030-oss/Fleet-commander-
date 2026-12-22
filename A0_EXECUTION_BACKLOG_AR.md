# سجل مهام إغلاق A0 — Fleet Commander

- المستودع: `mosabosama2030-oss/Fleet-commander-`
- الفرع: `docs/a0-captain-requirements`
- الحالة: `WORKING REGISTER — A0 OPEN`
- تاريخ التحديث: 2026-11-13
- المالك النهائي للقرارات: Human Director
- المرجع: `A0_REQUIREMENTS_AR.md` و`ENGINEERING_EXECUTION_PLAN_AR.md`

> هذا السجل يحوّل A0 من قائمة أسئلة إلى مهام قابلة للتتبع. لا يعني إدراج المهمة أنها نُفذت. كل حالة أدناه مبنية على الدليل المتاح الآن، وأي اعتماد منتج أو قاعدة مالية يظل للمدير البشري.

## 1. قرارات مثبتة — لا يعاد فتحها دون طلب

| القرار | الحالة | أثره |
|---|---|---|
| المستخدم المستهدف: كابتن فردي | VERIFIED — قرار بشري | لا إدارة أسطول أو عدة كباتن في الإصدار الأول |
| المنصات: Web + Android | VERIFIED — قرار بشري | واجهتان للوظائف الأساسية نفسها |
| الاتصال: Online-only | VERIFIED — قرار بشري | لا Offline mode ولا مزامنة مؤجلة |
| PR #1 يبقى مفتوحًا حتى اكتمال مهامه ومراجعتها | VERIFIED — توجيه بشري | ممنوع الإغلاق أو الدمج في هذه المرحلة |

## 2. قواعد العمل على السجل

- `VERIFIED`: تدعمه معاينة مباشرة أو قرار بشري موثق.
- `INFERRED`: استنتاج من الأدلة، وليس قرارًا معتمدًا.
- `PROPOSED`: اقتراح ينتظر المراجعة.
- `UNKNOWN`: لا توجد أدلة كافية أو يلزم قرار بشري.
- `NOT RUN`: لم يُنفذ الاختبار أو الإجراء.
- لا تتحول أي مهمة إلى `DONE` إلا بعد إرفاق ناتج قابل للفحص ومعيار قبول واضح.
- لا يُنسخ كود من مستودعات المراجع إلى Fleet Commander في A0.
- لا يبدأ بناء المنتج قبل إغلاق بوابة A0 وموافقة Human Director.
- لا تُستخدم معادلة مرجعية كقاعدة مالية لمجرد أنها موجودة في تطبيق سابق.

## 3. قائمة المهام التنفيذية

| ID | الأولوية | المهمة | الحالة الحالية | شرط الإغلاق |
|---|---|---|---|---|
| A0-01 | P0 | تثبيت نطاق المستخدم والمنصات والاتصال | DONE — VERIFIED | القرار البشري موثق في المتطلبات وهذا السجل |
| A0-02 | P0 | تدقيق المراجع السابقة وفصل ما يصلح عن ما لا يصلح | PARTIAL — مراجعة PR #160–#162 موثقة مع رؤوس SHA ونتائج CI؛ لا يغلق ذلك تدقيق المراجع الكامل أو قبول الهاتف/الطريق | إعادة فحص الملفات الفعلية من مصادر مثبتة SHA، وتوثيق نتائج ثابتة قابلة لإعادة الإنتاج |
| A0-03 | P0 | توثيق دورة عمل الكابتن الفعلية من بداية اليوم إلى إغلاقه | BLOCKED — INPUT REQUIRED | سيناريو واقعي منقح، يشمل الحالات العادية والاستثنائية |
| A0-04 | P0 | حسم عدد المركبات وربط المركبة بالشيفت | UNKNOWN — HUMAN DECISION | قرار صريح: مركبة واحدة أم عدة مركبات، وقواعد التبديل/التاريخ |
| A0-05 | P0 | حسم مصادر الرحلات والإيرادات | UNKNOWN — HUMAN DECISION | تحديد الإدخال اليدوي/الملفات/مصدر رسمي، والحقول المطلوبة ومصدر الحقيقة |
| A0-06 | P0 | اعتماد نموذج الأجر والتسعير | BLOCKED — INPUT REQUIRED | قواعد فعلية مكتوبة لكل نوع شيفت/منصة/عقد مع أمثلة رقمية معتمدة |
| A0-07 | P0 | تعريف النهار والليل واليوم التشغيلي | UNKNOWN — HUMAN DECISION | أوقات البداية والنهاية، التعامل مع عبور منتصف الليل، والمنطقة الزمنية |
| A0-08 | P0 | تعريف المصروفات والخصومات والحوافز | UNKNOWN — HUMAN DECISION | قائمة التصنيفات، الإلزامية، قواعد الإضافة/الخصم، وسياسة التعديل |
| A0-09 | P0 | تعريف معنى الدخل والصافي والمستحق | BLOCKED — DEPENDS ON A0-05..08 | قاموس مالي يميز إجمالي الدخل، المصروف، الخصم، العمولة، المستحق، والمدفوع |
| A0-10 | P1 | تحديد آلية التسوية وإثبات استلام المستحقات | UNKNOWN — HUMAN DECISION | تحديد من يسجل ومن يؤكد، وحالات pending/confirmed/rejected، وما يعد دليلاً |
| A0-11 | P0 | اعتماد حالات الشيفت وقواعد التصحيح بعد الإغلاق | UNKNOWN — HUMAN DECISION | قواعد الفتح/الإغلاق/الإلغاء/التعديل/إعادة الفتح وسجل التدقيق |
| A0-12 | P1 | سياسة صور العداد والمرفقات | UNKNOWN — HUMAN DECISION | هل الصور إلزامية؟ أنواع الملفات، الحجم، الخصوصية، الاحتفاظ والحذف |
| A0-13 | P0 | اعتماد المصادقة واستعادة الحساب | UNKNOWN — HUMAN DECISION | وسيلة الدخول، التحقق، الاستعادة، انتهاء الجلسة والإبطال |
| A0-14 | P0 | اعتماد نموذج البيانات والعلاقات والقيود | PROPOSED — DRAFT EXISTS | ERD نهائي يحدد المفاتيح والملكية والقيود والتواريخ والحذف |
| A0-15 | P0 | تصميم عقد API مشترك للويب وAndroid | PROPOSED — مسودة غير ملزمة موجودة في docs/api/A0_15_API_CONTRACT_DRAFT_AR.md؛ لا OpenAPI معتمدة ولا جاهزية تنفيذ قبل إغلاق A0-13/14 والقرارات التابعة | OpenAPI/contract draft يغطي حالات الاستخدام، المصادقة، الأخطاء، idempotency والترقيم |
| A0-16 | P1 | اختيار تقنية Web وتقنية Android | UNKNOWN — HUMAN DECISION | مقارنة موثقة للتكلفة والصيانة والأداء والأمان وإمكانية الوصول، ثم قرار بشري |
| A0-17 | P0 | تحديد المتطلبات الأمنية والخصوصية | PARTIAL — مبادئ الخصوصية موجودة؛ PR #166 المفتوح يضيف إفصاحًا وموافقة محلية وقفل سحب آمن، لكنه غير مدمج؛ Play Console وthreat model والاحتفاظ والحذف لم تُغلق | threat model، ملكية السجلات، جلسات، uploads، logs، retention، deletion |
| A0-18 | P1 | تحديد أهداف الأداء والتوفر وحدود الاستخدام | UNKNOWN | قيم رقمية معقولة بعد تحديد الاستضافة وعدد المستخدمين وحجم الملفات |
| A0-19 | P1 | تحديد النسخ الاحتياطي والاستعادة والمراقبة | UNKNOWN | RPO/RTO مبدئيان، سياسة backup، اختبار restore، health/alerting |
| A0-20 | P0 | بناء مصفوفة القبول والاختبارات | PARTIAL — استراتيجية ومصفوفة GROK-2 موجودتان؛ CI يثبت اختبارات الوحدة وDebug APK على رؤوس محددة فقط؛ اختبار الهاتف والطريق NOT RUN | حالات اختبار مرقمة وبيانات متوقعة تغطي الحساب والصلاحيات والفشل والتقارير |
| A0-21 | P1 | تحديد حدود مساعد ذكاء الكابتن وخوارزميات دعم القرار؛ دون افتراض MCP | PROPOSED — DESIGN DRAFT ADDED | اعتماد نطاق «توصية لا تنفيذ ذاتي»، وحالات الاستخدام، وحدود البيانات والصلاحيات |
| A0-22 | P0 | مراجعة اكتمال A0 وتوقيع الاعتماد | NOT STARTED | كل P0 مغلق أو مستثنى بقرار موثق، المخاطر المتبقية معلنة، موافقة Human Director |
| A0-23 | P1 | اعتماد حالات استخدام وكيل ذكاء الكابتن وأولوياتها | NOT STARTED | قائمة أسئلة/قرارات محددة للكابتن، مع المدخلات والمخرجات والمخاطر ومعايير الفائدة |
| A0-24 | P0 | تعريف مصادر بيانات الخوارزميات وحقوق الوصول وجودتها | NOT STARTED | قاموس مصادر يحدد المصدر والمالك والحقول والتحديث والموافقة والقيود؛ يمنع الوصول غير الرسمي للمنصات |
| A0-25 | P1 | تثبيت خوارزميات MVP وخطوط الأساس وحالات Cold Start | PROPOSED — SPEC EXISTS | مراجعة ALG-01..ALG-17 وتحديد ما يدخل أول إصدار وما يؤجل، واعتماد بيانات كل خوارزمية |
| A0-26 | P1 | اعتماد تقييم Offline ومعايير قبول الخوارزميات | NOT STARTED | خطة تقسيم زمني للبيانات، خطوط مقارنة، مقاييس خطأ وثقة، replay، وشروط منع الإطلاق |
| A0-27 | P1 | إعداد بحث تفصيلي عن خوارزميات وباك إند Uber وDiDi من مصادر عامة | DONE — DOCUMENTED | تقرير بروابط أصلية وأدلة وتواريخ وحدود VERIFIED/INFERRED/UNKNOWN |
| A0-28 | P1 | تصنيف خوارزميات الشركات حسب ملاءمتها للكابتن الفردي | PARTIAL — MAPPING DOCUMENTED | اعتماد Human Director لقائمة MVP وما يؤجل وما يستبعد |
| A0-29 | P0 | مراجعة حقوق وخصوصية مصادر البيانات والخرائط والمنصات | NOT STARTED | سجل مصادر ومالك وحق وصول وحقول وغرض واحتفاظ؛ لا scraping/API غير رسمي |
| A0-30 | P1 | اعتماد دالة الهدف ومقاييس المنفعة والسلامة للتوصيات | NOT STARTED | تعريف الوقت والتكلفة والدخل المعروف والسلامة ومعايير قبول قابلة للقياس |


## 4. تفصيل حزم العمل وترتيب التنفيذ

### الحزمة A — استكمال أدلة المراجع (A0-02)
1. تثبيت SHA وURL لكل ملف مرجعي.
2. تنزيل الأرشيف الثنائي من GitHub وإعادة حساب SHA-256 ومقارنته بالمرجع المسجل.
3. إعادة استخراج الأرشيف في بيئة معزولة، وتسجيل قائمة الملفات.
4. إعادة فحص XML وJavaScript syntax، وتسجيل أوامر الفحص ونتائجها.
5. محاولة بناء Android فقط إذا توفرت JDK وAndroid SDK وGradle؛ وإلا توثيق سبب `NOT RUN`.
6. مراجعة إعدادات WebView والجسر والروابط والأذونات ومخاطر XSS.
7. عدم اعتماد أي نتيجة قديمة كأنها إعادة اختبار حديثة.

### الحزمة B — قواعد التشغيل والمال (A0-03..A0-11)
1. جمع مثال شيفت حقيقي بعد إزالة الأسماء وأرقام الهاتف واللوحات وأي معرفات.
2. تحويل المثال إلى جدول مدخلات ومخرجات دون افتراض أن مثالًا واحدًا يثبت قاعدة عامة.
3. جمع مثال ثانٍ مختلف: شيفت ليلي/مختلط أو شيفت كامل أو يوم به مصروفات وتسوية.
4. فصل مصادر الإيراد عن تعويض ساعات/كيلومترات، ومنع احتساب المبلغ مرتين.
5. كتابة قواعد حساب بصيغة نصية ومعادلات وأمثلة حدودية.
6. اعتماد كل قاعدة من Human Director قبل استخدامها في الاختبارات المرجعية.

### الحزمة C — المجال والبيانات والواجهات (A0-12..A0-16)
1. حسم عدد المركبات وطريقة ربطها بالشيفت.
2. إعداد قاموس بيانات لكل حقل: المعنى، النوع، الوحدة، المصدر، الإلزامية، والمالك.
3. إعداد ERD مع قيود الملكية والتفرد والعلاقات.
4. إعداد API contract أولي بعد تثبيت الحقول والحالات.
5. مقارنة خيارات Android: Native Kotlin، WebView آمن، أو إطار متعدد المنصات.
6. مقارنة خيارات Web، ثم اختيار الحل الذي يحقق صيانة مشتركة دون التضحية بالأمان أو UX.
7. عدم اعتبار وجود WebView في المرجع السابق قرارًا ملزمًا.

### الحزمة D — الضمانات التشغيلية (A0-17..A0-20)
1. threat model للأصول والجهات وحدود الثقة.
2. مصفوفة صلاحيات لكل عملية ولكل مورد.
3. سياسة جلسات وأسرار ومرفقات وسجلات.
4. تعريف سلوك الواجهة عند timeout و5xx وانقطاع الشبكة.
5. تعريف idempotency ومنع التكرار للعمليات المالية.
6. تحديد أهداف الأداء والتوفر والنسخ الاحتياطي بعد اختيار الاستضافة.
7. إعداد مصفوفة اختبارات تربط كل FR/NFR باختبار ونتيجة متوقعة.

### الحزمة E — مساعد ذكاء الكابتن والبحث المرجعي وبوابة A0 (A0-21..A0-30)
- فصل مساعد دعم القرار عن الوكيل الذي ينفذ أفعالًا؛ الإصدار الأول المقترح يقدم توصيات فقط.
- مراجعة [CAPTAIN_INTELLIGENCE_ALGORITHMS_AR.md](CAPTAIN_INTELLIGENCE_ALGORITHMS_AR.md) و[UBER_DIDI_BACKEND_ALGORITHMS_RESEARCH_AR.md](UBER_DIDI_BACKEND_ALGORITHMS_RESEARCH_AR.md).
- تصنيف الخوارزميات إلى أساس D1، وتحليلات وتنبؤ D2، وتوصيات D3، وأبحاث مؤجلة.
- اعتماد مصادر البيانات وحقوقها وخصوصيتها؛ لا تكامل غير رسمي مع Uber أو DiDi.
- اعتماد خط أساس بسيط قبل ML؛ لا Deep RL في MVP لغياب بيانات سوق متعددة الأطراف.
- فصل الحساب المالي الحتمي عن النموذج اللغوي وربط كل توصية بسجلاتها وفترتها ومصدرها.
- اختبار التنبؤات والتوصيات Offline/Shadow قبل عرضها، وإظهار الثقة وحجم العينة وUNKNOWN عند نقص البيانات.
- لا تعتمد أي صلاحية كتابة أو فعل خارجي للوكيل قبل موافقة بشرية وحدود قابلة للتدقيق.
- لا يتطلب استخدام MCP في أدوات التطوير إنشاء MCP server أو MCP app للمنتج.

## 5. أسئلة الإدخال التي تمنع إغلاق A0

هذه ليست أسئلة تجميلية؛ إجاباتها تغير نموذج البيانات أو الحساب أو التدفق:

1. **عدد المركبات:** هل يمكن للكابتن تسجيل أكثر من سيارة في حسابه؟
2. **مصدر الإيراد:** هل يسجل الكابتن كل رحلة بنفسه، أم يسجل إجمالي دخل الشيفت، أم يرفع كشفًا من التطبيق/المنصة؟
3. **قواعد الحساب:** أرسل مثال شيفت واحدًا منقحًا يوضح الساعات، الكيلومترات، الدخل، المصروفات، الخصومات، وما استلمه الكابتن فعليًا.
4. **الليل والنهار:** هل توجد أسعار مختلفة؟ وما وقت بداية الليل ونهايته؟
5. **إغلاق الشيفت:** هل يمكن تعديل شيفت بعد إغلاقه؟ ومن يوافق على التعديل؟

لا تُطلب بيانات شخصية أو أسرار أو صور هويات. يمكن استبدال القيم والأسماء بمعرفات وهمية مع الحفاظ على الأرقام والعلاقات الحسابية.

## 6. تعريف بوابة إغلاق A0

لا تعتبر A0 مغلقة حتى تتحقق جميع النقاط التالية:

- [ ] القرارات البشرية الثلاثة الأساسية ثابتة ومذكورة.
- [ ] مراجعة المراجع تمت بأدلة حديثة قابلة لإعادة الإنتاج، مع فصل الفحص الساكن عن اختبار التشغيل.
- [ ] مسارات الاستخدام الأساسية والاستثنائية موثقة.
- [ ] قواعد المال معتمدة ومغطاة بأمثلة اختبار.
- [ ] مصادر الرحلات والإيرادات والتسويات محددة.
- [ ] نموذج البيانات والملكية والعلاقات معتمد.
- [ ] خيارات Web/Android تمت مقارنتها واتخذ المدير قرار التقنية.
- [ ] عقد API الأولي مكتمل.
- [ ] المتطلبات الأمنية والخصوصية والتشغيلية لها معايير قبول.
- [ ] مصفوفة التتبع تربط كل متطلب باختبار.
- [ ] قائمة UNKNOWN المتبقية مقبولة صراحة من Human Director.
- [ ] مراجعة حقوق وخصوصية مصادر الخرائط والمنصات وإشارات السوق.
- [ ] اعتماد هدف المنفعة ومقاييس السلامة التي تمنع تحسين الإيراد الظاهري على حساب الكابتن.
- [ ] موافقة Human Director الصريحة على الانتقال إلى A1/D1.

## 7. الحالة الفعلية الآن

- A0-01: DONE — VERIFIED.
- A0-02: PARTIAL — فُحصت #160/#161/#162 من GitHub مع SHA ونتائج CI؛ تدقيق كل المراجع وملفات ZIP واختبار الهاتف/الطريق غير مكتمل.
- A0-03: BLOCKED — INPUT REQUIRED.
- A0-04: UNKNOWN — HUMAN DECISION.
- A0-05/06/08/09: UNKNOWN / BLOCKED — لا قواعد مالية معتمدة.
- A0-07/10/11/12/13: UNKNOWN / BLOCKED وفق الجدول.
- A0-14: PROPOSED — نموذج البيانات غير معتمد.
- A0-15: PROPOSED — مسودة API غير ملزمة موجودة؛ لا OpenAPI أو Backend/Auth معتمد.
- A0-16: UNKNOWN — HUMAN DECISION.
- A0-17: PARTIAL — #166 يضيف موافقة محلية وإفصاحًا وقفل السحب، لكنه غير مدمج؛ Play Console والاحتفاظ وThreat Model لم تُغلق.
- A0-18/19: UNKNOWN.
- A0-20: PARTIAL — مصفوفة اختبارات؛ CI على exact heads ناجح لـ#162 و#166 (الـhead السابق لمواءمة #166)، والهاتف/الطريق NOT RUN.
- A0-21: PROPOSED — حدود المساعد وNo Automatic Ride Actions تنتظر اعتماد Human Director.
- A0-22: NOT STARTED.
- A0-23: NOT STARTED.
- A0-24: NOT STARTED.
- A0-25: PROPOSED — كتالوج خوارزميات لم يعتمد MVP.
- A0-26: NOT STARTED.
- A0-27: DONE — بحث عام موثق؛ لا ادعاء بالوصول إلى الأنظمة الخاصة.
- A0-28: PARTIAL — خريطة ملاءمة، اعتماد MVP مفتوح.
- A0-29: NOT STARTED.
- A0-30: NOT STARTED.

- PR #160 و#161: CLOSED / MERGED بواسطة صاحب المستودع بتاريخ 2026-12-21؛ main = fa12fb82eeeb603fa8bf50535e664db1a2655578.
- PR #162: OPEN / DRAFT؛ head 66feeaea69fdd59f0b6c429c475401f1aee711c0، pull_request run 50886434582 وpush run 50886429876 كلاهما SUCCESS.
- PR #166: OPEN / DRAFT؛ تمت مواءمة فرعه مع #162 عبر merge commit ثنائي الأصل b155268f1122ddba4a14ceba42e4958d28795a58؛ CI push run 50887247179 وpull_request run 50887258840 كلاهما SUCCESS على exact head b155268f1122ddba4a14ceba42e4958d28795a58.
- لا توجد مراجعات مستقلة مسجلة على #162/#164/#166 وقت الفحص.
- لا يُعلن إصدار ميداني؛ هاتف Android وUber/DiDi الحالي وGoogle Play وقبول طريق القاهرة NOT RUN.

## 8. مصادر تقنية أولية موثقة

- Android Developers — [Build web apps in WebView](https://developer.android.com/develop/ui/views/layout/webapps/webview): توضح وظيفة WebView، تمكين JavaScript، ربط JavaScript مع Android، ومعالجة التنقل.
- Android Developers — [Load in-app content](https://developer.android.com/develop/ui/views/layout/webapps/load-local-content): توصي باستخدام WebViewAssetLoader لتقديم الأصول المحلية من خلال HTTP(S) origin.
- Android Developers — [WebViews: Unsafe File Inclusion](https://developer.android.com/privacy-and-security/risks/webview-unsafe-file-inclusion): تحذر من file:// access غير الآمن وfile-based XSS، وتوصي ببدائل آمنة مثل WebViewAssetLoader وتعطيل الوصول غير الضروري للملفات.
- Android Developers — [Recommendations for Android architecture](https://developer.android.com/topic/architecture/recommendations): مرجع للمقارنة المعمارية؛ لا يفرض اختيارًا بعينه على Fleet Commander.

**الاستنتاج المنضبط:** WebView خيار قابل للدراسة وليس قرارًا. إذا اختير، فيجب أن تكون الأصول موثوقة ومحدودة، والتنقل الخارجي محكومًا بقائمة سماح، وملفات الجهاز غير متاحة افتراضيًا، والجسر أصغر ما يمكن ومقيدًا. لا يثبت هذا البحث أن المرجع السابق آمن أو قابل للبناء.

---
**تنبيه:** لا إغلاق ولا دمج لـPR #1، ولا بدء كود التطبيق، قبل تحقق بوابة A0 وموافقة Human Director.

## 9. مطابقة الأدلة الحية مع الكود وطلبات الدمج — تحديث 2026-12-21

### 9.1 حالة PRs الحالية — VERIFIED

| PR | الحالة الحالية | Base / Head | دليل التنفيذ |
|---|---|---|---|
| #160 | CLOSED / MERGED | main 7eb9597a → head ab314d02; merge commit e1eba10ad31b59ccce908bf51b8978925ac3b2f5 | دمج في 2026-12-21؛ لا تعاد محاولة دمجه |
| #161 | CLOSED / MERGED | main 7eb9597a → head c51fc5ff; merge commit fa12fb82eeeb603fa8bf50535e664db1a2655578 | دمج في 2026-12-21؛ main الحالي عند merge commit |
| #162 | OPEN / DRAFT | main fa12fb82 → head الحالي 5b47c97bc8b9f328193ff5837e456b6796d81d71 | فرع intake تابع للكود المدمج في #161؛ CI push 50888913727 وpull_request 50888924207 SUCCESS على exact head |
| #164 | OPEN / READY | main fa12fb82 → docs branch | وثائق فقط؛ يجب تحديث A0 من نسخة main الحالية قبل الدمج |
| #166 | OPEN / DRAFT | base branch #162 at 66feeaea69fdd59f0b6c429c475401f1aee711c0 → head current 89985ba7186397fd3ae27608653baad9fad63a8e | موافقة شاشة القراءة؛ CI push 50889053073 وpull_request 50889062369 SUCCESS على exact head؛ branch based on #162 exact head 5b47c97... |

ملاحظة: #160 و#161 أصبحا مدمجين في GitHub من صاحب المستودع؛ هذا ليس دمجًا نفذته هذه الجولة. لا يُدمج #162 قبل مراجعة diff ونتيجة CI الحالية، ولا يُدمج #166 منفصلًا عن #162.

### 9.2 أدلة CI وحدودها — VERIFIED

- #160: run 50162602979 SUCCESS على رأسه قبل الدمج.
- #161: run 50650987142 SUCCESS على رأسه قبل الدمج.
- Main بعد دمج #160/#161: push run 50885295817 SUCCESS على exact main head fa12fb82....
- #162 current head 5b47c97bc8b9f328193ff5837e456b6796d81d71: push run 50888913727 SUCCESS وpull_request run 50888924207 SUCCESS.
- #166 current head 89985ba7186397fd3ae27608653baad9fad63a8e: push run 50889053073 SUCCESS وpull_request run 50889062369 SUCCESS.
- All four #162/#166 runs completed Kotlin Unit Tests, Debug APK assembly, APK verification and artifact upload successfully on the exact heads above.
- Earlier heads and old run IDs remain historical evidence only; no result is transferred across SHAs.
- Debug CI does not prove signed Release, OEM compatibility, physical-device behavior, Play approval or Cairo road acceptance.

### 9.3 تغييرات جودة intake المضافة — VERIFIED SOURCE / CI SUCCESS ON EXACT CURRENT HEAD

- سياسة dedupe تقارن provider، fare/currency، distance meaning/value، pickup وdestination داخل نافذة 8 ثوانٍ؛ الأحداث الجزئية أو ذات معنى مسافة UNKNOWN لا تُدمج بالتخمين.
- Accessibility throttle يبقي انتقالات النوافذ فورية ويحد أحداث تغيّر المحتوى إلى 400ms.
- أصلح PR #162 إعادة تدوير عقد Accessibility، وأُضيف الآن حد أقصى لعدد العقد الموضوعة في الطابور، لا عدد العقد التي تتم زيارتها فقط.
- عقدة password تقطع قراءة النص واجتياز descendants.
- النص المادي من CharSequence يُقص إلى حد 1,200 حرف قبل تحويله إلى String.
- جرى رفض قيم fare/distance التي تتجاوز المجال القابل للتحويل الآمن إلى Long عند تكوين بصمة dedupe؛ يمنع تشبع التحويل من دمج قيم قصوى غير متكافئة.
- أضيفت اختبارات مستقلة لميزانية الطابور، password subtree، وتجاوز المجال الرقمي. CI SUCCESS على exact heads: #162 `5b47c97…` في 50888913727/50888924207، و#166 `89985ba…` في 50889053073/50889062369.

### 9.4 بوابات لم تُغلق — UNKNOWN / NOT RUN

1. A0-05/06/08/09: قواعد الإيراد والتسعير والمصروف والصافي لم يعتمدها Human Director.
2. A0-14: لا يوجد ERD معتمد يحدد العلاقات والملكية والقيود والحذف.
3. A0-15: API draft غير ملزم؛ لا Backend ولا Auth ولا OpenAPI تنفيذية معتمدة.
4. A0-17: لا Play Console declaration أو قرار احتفاظ/حذف أو threat model مكتمل.
5. A0-20: اختبار هاتف فعلي، Uber/DiDi UI الحالي، OEM/lifecycle، وقبول طريق القاهرة NOT RUN.
6. A0-22: لا توقيع إغلاق A0.

### 9.5 موافقة قراءة الشاشة — PR #166

- VERIFIED IN SOURCE: موافقة داخل التطبيق versioned، disclosure، grant/revoke، وقفل process-wide يغطي bounded read/parse وfinal consent check والحفظ المشفر والنشر.
- Current #166 head: `89985ba7186397fd3ae27608653baad9fad63a8e`; base is #162 current head `5b47c97bc8b9f328193ff5837e456b6796d81d71`.
- PUSH CI `50889053073` SUCCESS and PULL_REQUEST CI `50889062369` SUCCESS on the exact current head; tests, Debug APK, verification and artifact upload all SUCCESS.
- The current head includes stale-window fail-closed behavior, safe node recycle handling and bounded notification text extraction via the shared #162 policy.
- NOT RUN: Android handset/instrumentation، Play Console declaration/review، privacy/legal/retention review، Cairo-road acceptance.
- A0-17 remains PARTIAL; this PR does not authorize Accessibility release.

### 9.6 الحماية الحية لـmain والتعارض مع الوثائق — VERIFIED

- main محمي، ورأسه الحالي fa12fb82eeeb603fa8bf50535e664db1a2655578.
- Ruleset 28809713 نشط على refs/heads/main، وbypass_actors=[] وcurrent_user_can_bypass=never.
- القيم الحية: required_approving_review_count=0, required_reviewers=[], require_code_owner_review=false, require_last_push_approval=false, required_review_thread_resolution=false.
- هذه القيم لا تطابق وصفًا أقدم في docs/agents/AGENT_READ_MONITOR_ACCESS_AR.md وTEAM_OPERATING_MODEL_AR.md يقول إن موافقة واحدة مستقلة مطلوبة. لم تُعدّل Ruleset أو ملفات الحوكمة في هذه المهمة.
- PROJECT GUARDRAIL: تبقى المراجعة المستقلة شرطًا إجرائيًا بموجب تعليمات المشروع حتى لو لم يفرضها Ruleset حاليًا. لا يوجد Bypass ولا صلاحية لتعديل قواعد الحماية هنا.

### 9.7 تعارض صياغة Offline — CONFLICT / HUMAN DECISION

- التقرير المرسل في 2026-12-21 لخص القرار بأنه Offline = No.
- AGENTS.md على main يصف Local-first: تستمر الوظائف المحلية الحتمية والبيانات المخزنة محليًا دون اتصال، بينما العروض والطلب والنموذج الحي تحتاج اتصالًا.
- قد يعني الأول تعطيل العروض الحية دون اتصال، أو رفض offline mode بالكامل. لا يحسم هذا الملحق التفسير ولا يغير الكود؛ يلزم تطابق صريح مع سجل قرارات Human Director.

STATUS: MAIN_HAS_MERGED_GPS_STACK / INTAKE_AND_CONSENT_PR_CHAINS_ALIGNED / CURRENT_HEAD_CI_SUCCESS / A0_OPEN / DEVICE_ACCEPTANCE_NOT_RUN / NO_MERGE / NO_RELEASE.

## 9.8 تحديث سلسلة Intake / Consent بعد إصلاح إعادة المحاولة والسباق — 2026-12-22

### حالة الفروع وطلبات الدمج — VERIFIED

| PR | Base → Head | الحالة | الدليل الحالي |
|---|---|---|---|
| #162 | main fa12fb82eeeb603fa8bf50535e664db1a2655578 → 5b47c97bc8b9f328193ff5837e456b6796d81d71 | OPEN / DRAFT | طبقة جودة intake؛ CI السابق على exact head: push 50888913727 وpull_request 50888924207 SUCCESS |
| #164 | main fa12fb82... → docs branch 0ddcbe48605c785445b63858241d4e79dc54a67f قبل هذا التحديث | OPEN / READY | فرع توثيقي مستقل؛ لا توجد موافقة مراجعة مسجلة |
| #166 | #162 head 5b47c97... → 89985ba7186397fd3ae27608653baad9fad63a8e | OPEN / DRAFT | تنفيذ سابق لبوابة الموافقة؛ لا تدمجه بجانب #168 لأن محتوى الموافقة مكرر |
| #168 | #162 head 5b47c97... → 7662769ae940ad5a15f5284780fa12fac6a6b8eb | OPEN / DRAFT | يجمع بوابة موافقة #166 مع إصلاح retry الخاص بـ#167؛ CI pull_request 51110752011 SUCCESS على exact head |
| #170 | #168 head 7662769... → 960ae37374396b90e695a8e72fd55c3a5e621617 | OPEN / DRAFT | يضيف consent-generation guard، disclosure version 2 واختبارات failed-commit؛ CI push 51118370339 وpull_request 51118396055 SUCCESS على exact head |

ترتيب الاعتمادية المقترح: #162 → #168 → #170. PR #166 مسار سابق مكرر لطبقة الموافقة، ويُترك مفتوحًا للمراجعة/قرار Human Director؛ لا تدمج #166 و#168 معًا. PR #164 توثيقي مستقل على main.

### إصلاحات الالتقاط والخصوصية — VERIFIED IN SOURCE / CI

- #168: gate ذري لبصمة العرض؛ يسمح بإعادة محاولة العرض نفسه بعد فشل الإدخال المحلي، ولا يسمح لفشل قديم بمسح بصمة عرض أحدث؛ CancellationException يعاد رميه.
- #170: يلتقط ConsentGenerationGate هوية الجيل الذي صرّح بقراءة الشاشة، ثم يطلب الجيل نفسه عند الحفظ المشفر والنشر. revoke ثم regrant يغير الجيل ويجعل snapshot المعلّق من الجيل السابق غير صالح.
- لا يتم تدوير الجيل عند فشل حفظ تفضيلات الموافقة؛ أضيف اختبار لذلك، واختبار لرفض تنفيذ write action ببصمة جيل قديمة.
- استخدم استخراج CharSequence محدودًا ومحميًا من الاستثناءات في مسار شاشة Accessibility؛ فشل length/subSequence يؤدي إلى التخطي الآمن بدل إسقاط مسار الخدمة.
- تم تصحيح نص الإفصاح: الوقت المحفوظ هو وقت رصد العرض؛ النموذج الحالي لا يستخرج وقت الالتقاط أو ETA.
- رُفعت CURRENT_DISCLOSURE_VERSION إلى 2؛ النسخة 1 لا تُقبل بعد تحديث الإفصاح، وعلى المستخدم قبول الإفصاح المصحح صراحةً.
- CI الحالي لـ#170 على SHA 960ae37374396b90e695a8e72fd55c3a5e621617: push 51118370339 وpull_request 51118396055، وكلاهما SUCCESS في Kotlin unit tests وDebug APK assemble وAPK verification وartifact upload.

### تحليل السباق — INFERRED ثم FIXED IN PR #170

INFERRED من ترتيب الكود السابق، وليس من إعادة إنتاج على جهاز فعلي: كان فحص الموافقة وقراءة/تحليل الشاشة في critical section، ثم يحدث handoff غير متزامن، ثم فحص الموافقة مرة ثانية قبل الحفظ. إذا سُحبت الموافقة ثم مُنحت مجددًا قبل تنفيذ coroutine القديمة، فقد ينجح الفحص المنطقي لمجرد أن الموافقة الحالية عادت true. الإصلاح يربط الحدث بجيل الموافقة ذاته ويمنع قبول عمل من جيل سابق.

حدود الدليل: اجتياز unit tests وCI لا يثبت دورة حياة Android OEM أو سلوك callbacks الفعلية على الهاتف. المراجعة الأمنية المستقلة والاختبار الميداني لازمان.

### مراجعات وبوابات لم تُغلق — UNKNOWN / NOT RUN

- عدد المراجعات المستقلة المسجلة على PRs #162/#164/#166/#168/#170: صفر عند آخر فحص.
- Ruleset 28809713 نشط، لكن required_approving_review_count=0 وrequired_reviewers=[] وrequire_code_owner_review=false. هذا اختلاف عن شرط المراجعة الإجرائي في تعليمات المشروع؛ لا يُعد غياب الشرط التقني تصريحًا بتجاوز المراجعة المستقلة.
- اختبارات هاتف فعلي، OEM lifecycle، Uber Driver/DiDi Captain الحالي، سحب/إعادة منح Accessibility تحت callbacks النظام الفعلية: NOT RUN.
- Google Play declaration/review، legal/privacy review، retention/deletion decision، Cairo-road acceptance: NOT RUN / NOT VERIFIED.
- A0-05/06/08/09 وA0-14/15 وA0-17 وA0-22 تبقى وفق سجلها السابق؛ لا يتخذ هذا التحديث قرارًا ماليًا أو خلفيًا أو متعلقًا بالاحتفاظ.

MAIN STATUS — VERIFIED: main ما زال عند fa12fb82eeeb603fa8bf50535e664db1a2655578؛ لم يُكتب إلى main في هذه الجولة، ولم يُدمج PR أو يُنشر Release.

STATUS: INTAKE_RETRY_CI_VERIFIED / CONSENT_GENERATION_CI_VERIFIED / DISCLOSURE_V2_RECONSENT_REQUIRED / INDEPENDENT_REVIEW_PENDING / DEVICE_ACCEPTANCE_NOT_RUN / A0_OPEN / NO_MERGE / NO_RELEASE.