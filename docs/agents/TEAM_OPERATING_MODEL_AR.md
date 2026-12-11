# نموذج تشغيل فريق Fleet Commander متعدد الوكلاء

## القيادة
MOSAAB هو Human Director وصاحب القرار النهائي. ChatGPT-1 ينسق سجل المهام والتقارير، وينفذ الدمج التلقائي ضمن التفويض الحالي بعد المراجعة المستقلة ونجاح CI؛ لا يملك سلطة اعتماد قرارات المنتج أو النشر.

## مصفوفة صلاحيات الفريق

كل دور في جدول الفريق، بما فيه CHATGPT-1 وCHATGPT-2 وCLAUDE-1 وCLAUDE-2 وGROK-1 وGROK-2 وMANUS-1 وMANUS-2 وMETA-DESIGN، يخضع لمصفوفة الصلاحيات في `docs/agents/AGENT_READ_MONITOR_ACCESS_AR.md`.

القاعدة التشغيلية المقصودة: القراءة والمراقبة لكل الأدوار؛ والكتابة وCommit وPush وإنشاء PR على فروع المهمات المخصصة لكل دور بعد CLAIM. الدمج مفوض لـCHATGPT-1 في دفعة PRs الحالية بعد المراجعة المستقلة ونجاح CI على Head SHA الحالي وترتيب الاعتماديات؛ بقية الأدوار تحتاج تفويضًا منفصلًا، مع احترام قواعد GitHub. الدفع المالي يحتاج موافقة MOSAAB المنفصلة لكل معاملة.

هذه سياسة التفويض المطلوبة وليست إثباتًا أن GitHub ACL أو حسابات Runtime قد رُبطت. Role ID ليس GitHub username. يجب أن يكون لكل دور معرف GitHub/App مستقل أو سجل Actor موثوق، وألا تشترك الوكلاء في PAT واحد. لا يُعلن تفعيل أي صلاحية أو مراقبة إلا بعد اختبارها فعليًا.

## خريطة الأدوار

| Role ID | المنصة/الحساب | الملكية | حدود العمل |
|---|---|---|---|
| CHATGPT-1 | ChatGPT account 1 | Engineering Coordinator | تنسيق Issues، إزالة التكرار، خريطة الاعتماديات، التقرير الموحد |
| CHATGPT-2 | ChatGPT account 2 | QA & Security Lead | تدقيق مستقل، تهديدات، مراجعة PR، اختبارات قبول |
| CLAUDE-1 | Claude account 1 | Backend & Platform Architect | Backend/API/DB/Auth/hosting design ثم تنفيذ مفوض |
| CLAUDE-2 | Claude account 2 | Web-PWA & UX Engineer | Web/PWA/واجهة، تكامل العقود، Android packaging analysis |
| GROK-1 | Grok account 1 | Chief Architect | اتساق المعمارية، مراجعة المراجع والـ ADRs |
| GROK-2 | Grok account 2 | Test & Verification | Test strategy، regression، integration، تقارير إعادة الإنتاج |
| MANUS-1 | Manus account 1 | Product Workflow | User journeys، الحالات، متطلبات Captain، قرارات A0 |
| MANUS-2 | Manus account 2 | Operations & Release | CI/operations/runbooks/staging acceptance |
| META-DESIGN | Meta AI | Visual Design Studio | الهوية، moodboard، design tokens، assets، مرجع مرئي |

الأدوار منطقية وليست GitHub usernames. لا يمكن استخدام assignee أو @mention لحساب مزود AI قبل معرفة اسم مستخدم GitHub وصلاحية وصوله.

## الملكية ومنع تضارب الملفات
- لا يوجد أكثر من مالك تنفيذي واحد لكل Issue.
- لا يعمل وكيلان في الفرع نفسه أو على نفس الملفات بالتزامن.
- مشاركة الوثائق مسموحة عبر PR؛ تعديل الملف المشترك يحتاج تنسيقًا مع مالكه.
- المعماري يوصي؛ مالك المنتج يعتمد. المراجع يراجع ولا يوافق على عمله بنفسه.
- لا يبدأ التنفيذ المالي قبل اعتماد DEC-03 وقواعد العملة/المصروفات ذات الصلة.
- لا يبدأ بناء المنتج قبل G0، ولا تنفيذ يتطلب قرارات تقنية قبل G1.
- الاستثناء: يمكن تنفيذ إعدادات الحوكمة/التوثيق/CI الآمنة التي لا تحسم منتجًا أو تنشئ تكلفة.

## دورة المهمة
1. PICK: اقرأ Issue المطابق للدور وتأكد أنه مفتوح وغير مطالب به.
2. CLAIM: علّق: `CLAIMED — ROLE — BASE SHA — planned paths`.
3. BRANCH: أنشئ `agent/<role>/<issue-id>` من أساس مناسب.
4. WORK: غيّر أقل نطاق يحقق معيار القبول.
5. VERIFY: شغّل الاختبارات ذات الصلة وسجل الناتج الفعلي.
6. PR: افتح PR مرتبطًا بـIssue. يمكن تفعيل Auto-merge بعد مراجعة diff والاختبارات وCI؛ لا تفعّله لفرع متسلسل قبل دمج أساسه على main.
7. HANDOFF: علّق بالـHead SHA، النتيجة، المخاطر، والـNext Role/Issue.
8. REVIEW: مراجع مستقل يراجع diff والاختبارات. التفويض الحالي يسمح لـCHATGPT-1 بدمج دفعة PRs الحالية بعد استيفاء البوابات؛ MOSAAB يحتفظ بسلطة قرارات المنتج وإغلاق المراحل.

## بروتوكول التسليم بين الوكلاء
صيغة التعليق:
- STATUS: READY_FOR_REVIEW / BLOCKED / PARTIAL
- ROLE:
- ISSUE:
- BASE_SHA:
- HEAD_SHA:
- CHANGED_PATHS:
- TEST_COMMANDS:
- ACTUAL_RESULTS:
- VERIFIED / UNKNOWN:
- RISKS:
- PR:
- NEXT_AGENT_ROLE:
- NEXT_ISSUE:

لا يعتبر Handoff مكتملًا بمجرد ذكر اسم وكيل؛ يجب أن يكون Issue التالي موجودًا ومحدد النطاق. لا يوقظ هذا التعليق حساب المزود تلقائيًا.

## سياسة GitHub
- `main` هو الفرع الافتراضي، ولا يعمل الوكلاء عليه مباشرة.
- **قواعد main — VERIFIED 2026-12-11:** Ruleset نشط `main-protection-fc-governance` يطلب موافقة واحدة، وموافقة من شخص غير آخر من دفع التغييرات، ومراجعة Code Owner عند وجود مالك مطابق؛ يمنع الحذف وnon-fast-forward، ولا توجد جهات Bypass. تفاصيل Branch Protection endpoint نفسها غير متاحة (403).
- تحقق من إعداد الحماية في صفحة Settings > Branches قبل الاعتماد عليها؛ لا تجعل Required Checks غير موجودة.
- كل تغيير عبر فرع وPR.
- يسمح لكل وكيل بالـCommit والـPush إلى فرع المهمة المخصص بعد CLAIM؛ يمنع force-push والحذف وتجاوز الفرع المحمي.
- CHATGPT-1 مفوض بالدمج التلقائي في دفعة PRs الحالية بعد مراجعة diff كاملًا، ونجاح CI على Head SHA الحالي، ومراجعة مستقلة، وترتيب الاعتماديات؛ التفويض لا يتجاوز Ruleset، ولذلك يتوقف الدمج عند غياب الموافقة المستقلة المطلوبة.
- لا شراء أو شحن رصيد أو اشتراك أو استخدام خدمة مدفوعة قبل إذن مستقل يحدد الخدمة والغرض والحد الأقصى والمبلغ والعملة والمدة/عدد العمليات.
- لا صلاحية للوكيل على Admin أو Branch Protection أو Secrets أو Environments أو Production Deployments. النشر والحذف وتغيير الأسرار تحتاج تفويضًا مستقلًا وصريحًا من MOSAAB.
- لا يراجع الوكيل عمله بنفسه. إذا كان منفذ PR هو آخر من دفع التغييرات، يجب أن تأتي الموافقة المطلوبة من مراجع آخر لديه Write access.
- PR #1 مدمج بالفعل في `main` منذ 2026-11-19؛ لا يُعامل كطلب مفتوح.
- الفروع غير المدمجة لا تُعامل كأنها جزء من main؛ افحص الفرق والـSHA دائمًا.

## سلم الأولويات
P0 مانع/أمان/قرار يحجب بوابة؛ P1 أساس المنتج؛ P2 تحسين مهم؛ P3 لاحق. الحالات: VERIFIED/INFERRED/PROPOSED/UNKNOWN وFIXED_AND_TESTED/PARTIAL/NOT_RUN/NOT_REQUIRED.

## معيار الاكتمال
لا تغلق Issue إلا بعد PR مقبول، أدلة الاختبار، إغلاق الملاحظات، وعدم وجود مخاطر حرجة مخفية. يجوز لـCHATGPT-1 تنفيذ Merge تلقائيًا لدفعة PRs الحالية بعد استيفاء البوابات؛ بقية الأدوار تحتاج تفويضًا صريحًا منفصلًا. لا يتجاوز أي وكيل Ruleset.
