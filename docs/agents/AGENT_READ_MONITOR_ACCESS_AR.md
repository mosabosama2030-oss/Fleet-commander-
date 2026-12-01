# سياسة الوصول والقراءة والمراقبة لجميع وكلاء Fleet Commander

**الحالة:** سياسة تشغيلية مقترحة للتطبيق والتحقق — لا تمثل بحد ذاتها تغييرًا في ACL أو تثبيت GitHub Apps.  
**المستودع:** `mosabosama2030-oss/Fleet-commander-`  
**الأساس الذي تمت مراجعته:** `8ba4511629cb6f64e21ce9a7537c034cf77a9660`

## 1. القرار

يُعتمد **Read-only + Monitoring** كحد أدنى موحد لكل أدوار الوكلاء التسعة المدرجة أدناه:

- قراءة المستودع والملفات والوثائق والفروع والـCommits.
- الاطلاع على Issues وPull Requests والتعليقات والمراجعات.
- مراقبة حالات CI وChecks وCommit Statuses ونتائج GitHub Actions.
- متابعة إصدارات المستودع وتغييراته.

لا تمنح هذه السياسة أي صلاحية كتابة أو إدارة أو دمج أو نشر. ولا تحول الدور التشغيلي إلى GitHub account أو username.

## 2. الأدوار المشمولة

| Role ID | المنصة | القراءة | المراقبة |
|---|---|---|---|
| CHATGPT-1 | ChatGPT | مطلوبة | مطلوبة |
| CHATGPT-2 | ChatGPT | مطلوبة | مطلوبة |
| CLAUDE-1 | Claude | مطلوبة | مطلوبة |
| CLAUDE-2 | Claude | مطلوبة | مطلوبة |
| GROK-1 | Grok | مطلوبة | مطلوبة |
| GROK-2 | Grok | مطلوبة | مطلوبة |
| MANUS-1 | Manus | مطلوبة | مطلوبة |
| MANUS-2 | Manus | مطلوبة | مطلوبة |
| META-DESIGN | Meta AI | مطلوبة | مطلوبة |

**تنبيه هوية:** Role IDs أعلاه أسماء تشغيلية فقط. لا يُفترض أنها GitHub usernames أو أسماء GitHub Apps. يجب ربط كل Role بهوية فعلية أو تثبيت تطبيق موثوق قبل وصف وصوله بأنه مفعّل.

## 3. ما هو متاح فعليًا الآن

- **VERIFIED:** المستودع عام (`visibility=public`). لذلك محتوى المستودع العام قابل للقراءة دون إضافة الوكلاء كـCollaborators.
- **VERIFIED:** أسماء الأدوار التسعة موجودة في `docs/agents/TEAM_OPERATING_MODEL_AR.md`.
- **VERIFIED:** GitHub يتيح لكل حساب ضبط Watch/Notifications من قائمة Watch في صفحة المستودع؛ الاشتراك في الإشعارات مرتبط بالحساب نفسه.
- **UNKNOWN:** لم يتم التحقق من GitHub username أو GitHub App installation مستقل لكل Role من الأدوار التسعة.
- **UNKNOWN:** لم يتم التحقق من أن كل حساب فعّل Watch أو أن لكل وكيل Agent Runtime يستقبل الأحداث ويشغّل النموذج.
- **NOT CONFIGURED / NOT VERIFIED:** لا يوجد في هذا التغيير اختبار end-to-end يثبت وصول حدث GitHub إلى كل وكيل ثم استجابته.

إذًا: القراءة العامة متاحة، لكن لا يصح الإعلان أن المراقبة الفردية أو تشغيل الوكلاء تلقائيًا قد فُعّل لجميع الحسابات.

## 4. إعداد المراقبة لكل حساب بشري/وكيل متصل

على كل حساب GitHub فعلي مرتبط بأحد الأدوار:

1. افتح صفحة المستودع.
2. من **Watch** اختر **All Activity**، أو اختر **Custom** وحدد على الأقل Issues وPull Requests وReleases والتنبيهات الأمنية عند الحاجة.
3. تحقق من ظهور المستودع في قائمة المستودعات التي يتابعها الحساب.
4. اختبر وصول إشعار بعد حدث تجريبي مناسب؛ لا تعتمد على ظهور زر Watch وحده كدليل على نجاح الإشعارات.

لا يستطيع ملف داخل GitHub فرض اشتراك Watch على حسابات مزودي الذكاء الاصطناعي نيابةً عنها. كل حساب يفعّل اشتراكه بنفسه، أو يستخدم تكاملًا/تطبيقًا مفوضًا.

## 5. إعداد GitHub App للمراقبة الآلية — أقل صلاحية

عند استخدام GitHub App أو Agent Runtime لمراقبة الأحداث، يوصى بمنح صلاحيات Repository التالية **Read-only فقط** بحسب الوظائف المستخدمة:

| GitHub App permission | المستوى | الغرض |
|---|---|---|
| Metadata | Read | بيانات المستودع الأساسية |
| Contents | Read | الملفات والـCommits |
| Issues | Read | Issues والتعليقات |
| Pull requests | Read | PRs والمراجعات والتعليقات |
| Actions | Read | حالة وتشغيل workflows |
| Checks | Read | Check runs وCheck suites |
| Commit statuses | Read | حالات CI المنشورة على commits |

اشترك التطبيق فقط في أحداث المراقبة التي يحتاجها:
`push`, `issues`, `issue_comment`, `pull_request`, `pull_request_review`, `pull_request_review_comment`, `check_run`, `check_suite`, `workflow_run`, `status`, `release`, `repository`.

يجب مطابقة صلاحيات التطبيق مع أنواع Webhook events التي يتيحها GitHub، وطلب الحد الأدنى اللازم. لا تضف صلاحيات Administration أو Contents: Write أو Issues: Write أو Pull requests: Write لهذا الغرض.

## 6. حدود المراقبة وسلطة التنفيذ

- وصول القراءة والمراقبة لا يسمح بتعديل الملفات أو الفروع أو Issues أو PRs.
- لا يمنح Triage أو Write أو Maintain أو Admin.
- لا يدمج أي وكيل PR، ولا يغلق مرحلة، ولا ينشر للإنتاج.
- أي صلاحية كتابة مستقبلية يجب أن تكون منفصلة ومحددة لوكيل تنفيذ واحد ومهمة/فرع بعينه، وبموافقة MOSAAB؛ ولا تمنحها هذه السياسة.
- GitHub Watch/Notifications توفر إشعارات للحساب، لكنها لا تشغّل نموذج AI في الخلفية تلقائيًا.
- التشغيل الآلي المستمر يتطلب Webhook receiver/Agent Runtime موثقًا، واختبار Dispatch فعليًا، وحدودًا للتكلفة والتزامن ومفتاح إيقاف.

## 7. سجل تحقق الهويات

يُملأ هذا السجل بعد ربط كل حساب فعليًا. لا تضع PATs أو App private keys أو أي أسرار هنا.

| Role ID | GitHub username أو App installation ID | Read access verified | Watch/Webhook verified | Last test (UTC) |
|---|---|---|---|---|
| CHATGPT-1 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |
| CHATGPT-2 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |
| CLAUDE-1 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |
| CLAUDE-2 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |
| GROK-1 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |
| GROK-2 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |
| MANUS-1 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |
| MANUS-2 | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |
| META-DESIGN | UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |

## 8. مراجع GitHub الرسمية

- [Configuring notifications](https://docs.github.com/en/subscriptions-and-notifications/get-started/configuring-notifications)
- [About notifications](https://docs.github.com/en/subscriptions-and-notifications/concepts/about-notifications)
- [Choosing permissions for a GitHub App](https://docs.github.com/en/apps/creating-github-apps/registering-github-app/choosing-permissions-for-a-github-app)
- [Modifying a GitHub App registration](https://docs.github.com/en/enterprise-cloud@latest/apps/maintaining-github-apps/modifying-a-github-app-registration)

## 9. معيار الإغلاق

لا تُغلق مهمة ربط الوكلاء إلا بعد توثيق هوية كل Role، والتحقق من قراءة المستودع، وتفعيل Watch أو Webhook للمراقبة، ثم نجاح اختبار event-to-agent فعلي لكل Agent Runtime مطلوب.  
حتى ذلك الحين تبقى الحالة **PARTIAL**: القراءة العامة متاحة، والمراقبة الفردية والتشغيل الآلي غير مثبتين.
