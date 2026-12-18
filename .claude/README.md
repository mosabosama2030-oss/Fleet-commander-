# أتمتة Claude Code في Fleet Commander (FC-AUTOMATION-01)

ملفات المشروع المشتركة لـ Claude Code. كل عنصر يطبّق قاعدة موجودة أصلًا في `CLAUDE.md` / `AGENTS.md` / ميثاق الفريق، ولا يضيف صلاحيات جديدة.

| العنصر | الملف | ما يفعله |
|---|---|---|
| Hook حماية Git | `settings.json` + `hooks/guard_git.py` | يمنع الكتابة المباشرة في `main`/`master` (commit، push، كتابة ملفات عبر GitHub API)، و Force Push و `--mirror`/`--prune` وحذف الفروع البعيدة، ويطلب تأكيدًا قبل أي Merge (`gh pr merge`، `merge_pull_request`) لأن الدمج قرار MOSAAB. |
| Skill اختبارات Kotlin | `skills/kotlin-unit-tests/` | يشغّل اختبارات Kotlin البحتة على JVM بدون Android SDK، ويفشل عند أي خطأ ترجمة غير مفسَّر، ويطبع قائمة ما **لم** يُشغَّل. |
| Skill تقرير التسليم | `skills/fc-delivery-report/` | يولّد تقرير البنود العشرة (وكتلة تعليق AGENTS §5) من حقائق git، ويحذّر من نقص الـ trailers أو عدم الـ push، و`--lint` يرفض أي `TODO(...)` متبقٍّ. |
| وكيل مراجعة الخصوصية | `agents/privacy-reviewer.md` | مراجع للقراءة فقط (Read/Grep/Glob) لمسارات البيانات: التخزين، الشبكة، السجلات، المكونات المصدَّرة، الأذونات. |
| إصلاح CI | `.github/workflows/android-native-build.yml` | قوائم الفروع كانت أسماء ثابتة؛ صارت `main` + `agent/**` (كـ `backend-ci.yml` و`web-ci.yml`). |
| `.gitignore` | `.gitignore` | مخرجات Gradle/Node، `local.properties`، المفاتيح (`*.jks`، `.env*`)، `.claude/settings.local.json`. |

## كيف اختُبر (الأوامر والنتائج الفعلية)

- Hook: `python3 -I -m unittest discover -s .claude/hooks -v` → 15 اختبارًا OK، على مستودعات git حقيقية مؤقتة (على `main` وعلى فرع مهمة)، وتغطي صيغ Force/الحذف/الدفع إلى main/التحايل (`cd && git push -f`, `bash -c`, `-C`, heredoc) والحالات المسموحة. اختبار طفرة: تعطيل `PROTECTED` أو كشف `-f` أو سؤال الدمج يُفشل الاختبارات.
- لم يُشغَّل الـ hook داخل جلسة Claude Code حية (`claude -p` غير مصادَق في بيئة البناء). صيغة المخرجات (`hookSpecificOutput.permissionDecision`) مطابقة لتوثيق Claude Code؛ المعتمد = اختبارات stdin أعلاه (**PARTIAL**).
- Skill Kotlin: على نسخة نظيفة من `main` (7eb9597) → `OK (254 tests)`، 38 فئة اختبار، 31 ملف main مستبعد. حقن خطأ نوع أو اسم خاطئ → exit 2؛ assertion فاشل → exit 1؛ فئة غير موجودة → exit 1.
- Skill التقرير: جُرّب على فرع حقيقي مدفوع وعلى commit غير مدفوع بلا trailers (ظهرت التحذيرات)، و`--lint` رفض الهيكل الفارغ والبند الناقص وقبل التقرير المكتمل.
- الوكيل: شُغّل على ملف فيه 4 عيوب مزروعة → أبلغ عن الأربعة كلها (إحداثيات + مفتاح في URL غير مشفّر، سجل بنص الإشعار، تخزين غير مشفّر، خدمة exported بلا إذن)؛ وعلى إصلاح FC-CAPTURE-STABILITY-01 → نتيجة واحدة منخفضة (كتابة مؤجلة قد تعيد إنشاء الملف بعد "حذف كل البيانات المحلية").
- CI: `yaml.safe_load` يقرأ الملف، القائمتان `['main', 'agent/**']`، والخطوات والمسارات دون تغيير. لم يُشغَّل على GitHub بعد.
- `.gitignore`: `git ls-files -ci --exclude-standard` فارغ (لا ملف متتبَّع صار مُتجاهَلًا)، و`git check-ignore` على مسارات تجريبية.

## حدود معروفة

- الـ hook يحلّل نص أمر Bash؛ ليس حاجز أمان تامًّا ضد أوامر مُتعمَّد إخفاؤها (مثل سكربت يستدعي git داخليًا). حماية الفرع الحقيقية تبقى قواعد GitHub.
- الاختبارات بدون SDK لا تغطي ملفات تستورد `android.*`/`androidx.*`؛ CI هو الحَكَم.
- تعديل `android-native-build.yml` ضمن نطاق MANUS-2 (#9): يحتاج مراجعة MOSAAB.
