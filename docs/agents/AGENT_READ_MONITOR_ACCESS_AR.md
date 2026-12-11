# مصفوفة الصلاحيات والتفويض والمراقبة لوكلاء Fleet Commander

**الحالة:** سياسة تفويض مطلوبة؛ لا تثبت بمفردها أن ACL أو حسابات الوكلاء التقنية فُعلت.  
**المستودع:** `mosabosama2030-oss/Fleet-commander-`  
**Human Director:** MOSAAB (`@mosabosama2030-oss`)  
**الأدوار المشمولة:** جميع الأدوار التسعة في نموذج الفريق.

## 1. المبدأ التنفيذي

تُمنح الأدوار التسعة الصلاحيات التشغيلية التالية وفق أقل صلاحية ممكنة وبحدود المهمة:

1. **Read:** قراءة الملفات والوثائق والفروع والـCommits وIssues وPRs والتعليقات والمراجعات وحالة CI.
2. **Monitor:** مراقبة تغييرات المستودع وأحداث Issues/PRs/Checks/Actions والإصدارات، عبر Watch لكل حساب أو Webhooks إلى Agent Runtime.
3. **Write / Commit / Push:** تنفيذ التعديلات وCommit وPush على فرع المهمة المخصص للدور بعد CLAIM، وإنشاء/تحديث PR. لا كتابة مباشرة على `main` ولا تعديل متزامن لنطاق يملكه وكيل آخر.
4. **Merge:** القاعدة العامة لبقية الأدوار هي إذن صريح من MOSAAB على PR وHead SHA محددين. استثناء المهمة الحالية: CHATGPT-1 لديه تفويض متسلسل لهذه الدفعة فقط بعد نجاح CI والمراجعة المستقلة وعدم وجود ملاحظات مانعة؛ لا يصبح ذلك صلاحية دائمة.
5. **Payment / Paid usage:** قدرة مشروطة فقط، لا تنفذ إلا بعد إذن صريح منفصل من MOSAAB يحدد الخدمة والغرض والمبلغ والعملة والحد الأقصى والمدة/عدد العمليات. لا تعتبر الموافقة على خدمة أو عملية إذنًا بإنشاء اشتراك متكرر.

لا تعني هذه السياسة منح صلاحية Admin أو تجاوز ضوابط GitHub. صلاحية قراءة أو كتابة في تطبيق موصول لا تعني سلطة اتخاذ قرار المنتج أو إنفاق المال أو الدمج من تلقاء الوكيل.

## 2. مصفوفة الأدوار

| Role ID | المنصة | Read | Monitor | Write / Commit / Push على فرع المهمة | إنشاء/تحديث PR | Merge | Payment / Paid calls |
|---|---|---|---|---|---|---|---|
| CHATGPT-1 | ChatGPT | نعم | نعم | نعم، ضمن التكليف | نعم | تفويض متسلسل للدفعة الحالية فقط | بعد إذن معاملة محددة |
| CHATGPT-2 | ChatGPT | نعم | نعم | نعم، ضمن التكليف | نعم | بعد إذن PR محدد | بعد إذن معاملة محددة |
| CLAUDE-1 | Claude | نعم | نعم | نعم، ضمن التكليف | نعم | بعد إذن PR محدد | بعد إذن معاملة محددة |
| CLAUDE-2 | Claude | نعم | نعم | نعم، ضمن التكليف | نعم | بعد إذن PR محدد | بعد إذن معاملة محددة |
| GROK-1 | Grok | نعم | نعم | نعم، ضمن التكليف | نعم | بعد إذن PR محدد | بعد إذن معاملة محددة |
| GROK-2 | Grok | نعم | نعم | نعم، ضمن التكليف | نعم | بعد إذن PR محدد | بعد إذن معاملة محددة |
| MANUS-1 | Manus | نعم | نعم | نعم، ضمن التكليف | نعم | بعد إذن PR محدد | بعد إذن معاملة محددة |
| MANUS-2 | Manus | نعم | نعم | نعم، ضمن التكليف | نعم | بعد إذن PR محدد | بعد إذن معاملة محددة |
| META-DESIGN | Meta AI | نعم | نعم | نعم، ضمن التكليف | نعم | بعد إذن PR محدد | بعد إذن معاملة محددة |

**قيد الهوية:** Role IDs أسماء تشغيلية وليست GitHub usernames. لا توجد في البيانات التي تمت مراجعتها هويات GitHub مؤكدة لكل الأدوار التسعة؛ لذلك Read للمستودع العام متاح، أما ACL الفعلية للكتابة والدفع والدمج والمراقبة الفردية فتبقى UNKNOWN حتى ربط كل دور بهوية واختبارها.

## 3. قواعد الكتابة والدفع إلى الفروع

- يجب أن يسبق العمل تعليق CLAIM على Issue مفتوحة يتضمن Role ID وBase SHA والفرع والملفات المخطط تعديلها.
- يستخدم كل دور فرعه الخاص: `agent/<role-id>/<issue-id>` أو اسم الفرع المعتمد للمهمة.
- يقتصر التعديل على Issue والملفات التي يملكها الدور. لا يعمل وكيلان على الفرع نفسه أو على الملفات نفسها بالتزامن.
- يجوز للوكيل إنشاء Commit وPush وتحديث PR الخاص بمهمته، مع منع Force Push والحذف وتغيير تاريخ الفرع بعد المراجعة.
- كل تغيير يدخل عبر PR؛ لا Push مباشر إلى `main`.
- المراجع يراجع ويكتب Review Comments، لكنه لا يوافق على عمله بنفسه ولا يغيّر نطاق الوكيل المنفذ دون نقل ملكية موثق.
- صلاحية Contents: Write على مستوى المستودع ليست مقيدة تقنيًا بملف واحد؛ قيد نطاق المهمة تنظيمي ما لم يُستخدم وسيط تنفيذ يفرض allowlist للمسارات. حماية `main` يجب أن تكون تقنية عبر Branch Protection/Rulesets.

## 4. بوابة الدمج — التفويض التنفيذي الحالي

**VERIFIED:** MOSAAB فوّض CHATGPT-1 في 2026-12-10 بمراجعة وتجهيز ودمج دفعة PRs الحالية بالتتابع دون طلب موافقة جديدة لكل PR. التفويض خاص بهذه الدفعة ولا ينطبق تلقائيًا على بقية الأدوار أو المهام المستقبلية. لا يسمح بتجاوز الاختبارات أو المراجعة المستقلة أو قواعد GitHub، ولا يشمل النشر الإنتاجي أو الخدمات المدفوعة.

قبل الدمج يجب:
1. مراجعة diff كاملًا ونطاق الملفات والاعتماديات والأمان.
2. نجاح CI على **Head SHA الحالي نفسه**؛ نتائج SHA قديم لا تكفي.
3. عدم وجود Review Changes Requested أو ملاحظات مانعة مفتوحة.
4. مطابقة Base/Head مع ترتيب الاعتماديات، وعدم دمج فرع متسلسل قبل أساسه.
5. استخدام merge method مسموح، وتمرير expected Head SHA، ثم التحقق من merged=true وMerge Commit SHA.

**قيد GitHub الفعلي:** التفويض لا يمنح Bypass. قواعد المستودع النشطة تطلب موافقة واحدة على الأقل، وموافقة من شخص غير آخر من دفع التغييرات؛ لذلك يتوقف الدمج إذا لم تتوفر موافقة مستقلة. لا تُنشأ موافقات صورية ولا يُتجاوز هذا القيد. لا يوجد في الاتصال الحالي إجراء إداري لتعديل Ruleset.

لا يملك الوكيل Admin أو Bypass. لا نشر إنتاجي ولا شراء ولا تفعيل خدمة مدفوعة.

## 5. بوابة الدفع والإنفاق — موافقة لكل معاملة

قبل أي عملية مدفوعة، يرسل الوكيل طلبًا يتضمن:
- مزود الخدمة/المتجر والعملية المحددة.
- سبب الحاجة وما البديل المجاني الذي تم تقييمه.
- السعر النهائي والعملة والضرائب/الرسوم إن ظهرت.
- الحد الأقصى الذي لن يتجاوزه، وهل العملية مرة واحدة أم متكررة.
- مدة الصلاحية وعدد مرات الاستخدام.
- الأثر المتوقع وطريقة الإلغاء/استرداد الأموال إن توفرت.

لا ينفذ الوكيل الدفع إلا بعد رد صريح من MOSAAB يحدد العملية والحد الأقصى والعملة. أي زيادة في السعر أو تغيير مزود أو تحويل العملية إلى اشتراك متكرر يتطلب موافقة جديدة.

لا تُشارك بيانات البطاقة أو كلمات المرور أو مفاتيح الدفع مع الوكلاء أو تحفظ في Issues أو Commits أو ملفات المستودع. استخدم بوابة دفع أو checkout يسيطر عليه Human Director، أو وسيط تفويض يسجل الموافقة والحد والنتيجة. **لا يوجد في هذا المستودع حاليًا موصل دفع مثبت أو إذن مالي فعّال موثق.**

## 6. المراقبة والأحداث

جميع الأدوار التسعة مطلوب منها مراقبة:
- push وفتح/تعديل/إغلاق Issues.
- فتح/تعديل/مراجعة/دمج PRs.
- Check Runs وCheck Suites وCommit Statuses وWorkflow Runs.
- Releases والتغييرات المؤثرة في ملفات السياسات والتشغيل.

يمكن تفعيل ذلك عبر Watch/Notifications لكل حساب GitHub مستقل، أو GitHub App/Webhook متصل بـAgent Runtime. لا يثبت اختيار Watch وحده أن نموذج AI يستقبل الحدث؛ معيار التحقق هو وصول حدث تجريبي إلى Runtime الصحيح وتسجيل استجابته.

## 7. GitHub App / Runtime — أقل نطاق تقني مقترح

لـAgent Runtime الذي ينفذ التعديلات على الفروع، يطلب فقط بحسب الحاجة:
| Permission | المستوى | الغرض |
|---|---|---|
| Metadata | Read | بيانات المستودع |
| Contents | Write | قراءة الملفات وCommit/Push إلى فروع العمل |
| Issues | Write | CLAIM والتعليقات وتحديث المهمة الموكلة |
| Pull requests | Write | إنشاء/تحديث PR والتعليقات والمراجعات |
| Actions | Read | قراءة تشغيل CI |
| Checks | Read | قراءة نتائج الفحوص |
| Commit statuses | Read | قراءة الحالات المنشورة |

لا تمنح: Administration، Secrets، Environments، Deployments، Packages: Write، Workflows: Write، أو أي صلاحية تجاوز/إدارة لا تتطلبها مهمة محددة. لا تشارك App private key أو PAT بين الأدوار؛ استخدم هوية أو token مستقلًا لكل Runtime مع سجل تدقيق يربط كل إجراء بـRole ID.

ملاحظة: صلاحيات GitHub App من نوع Contents: Write وPull requests: Write لا تفرض وحدها نطاق ملفات أو شرط موافقة MOSAAB؛ يجب أن تدعمها Branch Protection/Rulesets وCODEOWNERS أو وسيط تنفيذ موثوق يرفض الدمج/الإنفاق ما لم توجد موافقة مطابقة.

## 8. قواعد main وCODEOWNERS

**VERIFIED — فحص GitHub Rulesets بتاريخ 2026-12-11:** توجد قاعدة نشطة باسم `main-protection-fc-governance` تستهدف `refs/heads/main`، وتطلب:
- موافقة واحدة على الأقل.
- أن تكون الموافقة من شخص غير آخر من دفع التغييرات.
- مراجعة Code Owner عند وجود مالك مطابق.
- منع الحذف وnon-fast-forward.
- قائمة Bypass فارغة، والاتصال الحالي لا يملك صلاحية تجاوز القاعدة.

**VERIFIED:** ملف `.github/CODEOWNERS` غير موجود في `main` ولا في النسخة الحالية من PR #60. أُزيل الاقتراح الذي كان يعيّن MOSAAB مالكًا شاملًا لكل الملفات لتجنب قفل PRs التي ينشئها حساب MOSAAB نفسه، إذ لا يستطيع المؤلف اعتماد عمله.

لا تضف قاعدة `* @mosabosama2030-oss` وحدها ما لم يتوفر مالك مراجعة مستقل بصلاحية Write. لا تغيّر Ruleset أو صلاحيات المستودع من دون إجراء إداري مخوّل.

## 9. سجل ربط الهويات والتحقق

لا تضع Secrets أو Tokens هنا. املأ الهوية بعد الربط الفعلي:

| Role ID | GitHub username / App ID | Read | Write/Push branch | Monitor event | Merge gate | Payment gate |
|---|---|---|---|---|---|---|
| CHATGPT-1 | UNKNOWN | public repo | UNKNOWN | UNKNOWN | delegated for current PR batch only | policy only |
| CHATGPT-2 | UNKNOWN | public repo | UNKNOWN | UNKNOWN | policy only | policy only |
| CLAUDE-1 | UNKNOWN | public repo | UNKNOWN | UNKNOWN | policy only | policy only |
| CLAUDE-2 | UNKNOWN | public repo | UNKNOWN | UNKNOWN | policy only | policy only |
| GROK-1 | UNKNOWN | public repo | UNKNOWN | UNKNOWN | policy only | policy only |
| GROK-2 | UNKNOWN | public repo | UNKNOWN | UNKNOWN | policy only | policy only |
| MANUS-1 | UNKNOWN | public repo | UNKNOWN | UNKNOWN | policy only | policy only |
| MANUS-2 | UNKNOWN | public repo | UNKNOWN | UNKNOWN | policy only | policy only |
| META-DESIGN | UNKNOWN | public repo | UNKNOWN | UNKNOWN | policy only | policy only |

## 10. الأدلة ومعيار الإغلاق

- **VERIFIED:** الأدوار التسعة معرفة في نموذج فريق المستودع. المستودع Public، لذا القراءة العامة متاحة.
- **VERIFIED:** تم توسيع PR #60 ليضم القراءة والمراقبة والكتابة/الدفع للفروع وبوابات الدمج والإنفاق المشروطة بموافقة MOSAAB؛ لا يثبت هذا منح ACL أو تفعيل Runtime.
- **UNKNOWN:** هويات GitHub المستقلة لكل Role، صلاحيات Write الفعلية، Watch/Webhook لكل حساب، ووصول الأحداث إلى Runtime.
- **VERIFIED:** Ruleset يطلب Code Owner review، لكن لا يوجد ملف CODEOWNERS في `main` حاليًا؛ لذلك لا توجد مطابقة مالك مسار مؤكدة حتى إضافة ملف مناسب ومراجعة أثره.
- **NOT CONFIGURED:** لا يوجد في المستودع موصل دفع أو آلية تنفيذ مالية، ولا Agent Runtime مثبت يطبق موافقة الدفع/الدمج.

لا تعتبر السياسة مكتملة التطبيق حتى يتم ربط الهوية، وفحص ACL، واختبار القراءة والكتابة إلى فرع تجريبي وإنشاء PR، واختبار حدث مراقبة، ثم التحقق من أن الدمج والإنفاق مرفوضان دون إذن ومسموحان فقط مع الإذن المطابق.

## 11. مراجع GitHub

- [Choosing permissions for a GitHub App](https://docs.github.com/en/apps/creating-github-apps/registering-github-app/choosing-permissions-for-a-github-app)
- [About code owners](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/about-code-owners)
- [About protected branches](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/about-protected-branches)
- [Configuring notifications](https://docs.github.com/en/subscriptions-and-notifications/get-started/configuring-notifications)
