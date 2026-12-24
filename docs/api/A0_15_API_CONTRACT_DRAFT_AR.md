# A0-15 — مسودة عقد API مشترك (Android + Web)

## دليل تصنيف الأدلة
- **VERIFIED:** حقيقة مباشرة مثبتة بمصدر/Commit/CI محدد.
- **INFERRED:** استنتاج من الأدلة، وليس حقيقة تنفيذية مستقلة.
- **PROPOSED:** توصية أو قرار مقترح لا يصبح معتمدًا دون Human Director.
- **UNKNOWN / NOT RUN:** غير مثبت أو لم يُنفذ؛ لا يُعامل كنجاح.


**الحالة:** PROPOSED / NON-BINDING / NOT READY FOR IMPLEMENTATION  
**Base SHA:** `7eb9597a081b033dbb002d5cc4ab9f786187a177`  
**المسؤول عن اعتماد القرارات:** Human Director.

> هذه وثيقة هيكل أولي لتقليل تباعد الواجهات، وليست OpenAPI معتمدة ولا إذنًا ببناء Backend. جميع الحقول والحالات التي تتأثر بقرارات A0 تحمل علامة TBD. لا تنفذ أي حساب مالي أو تعتمد نموذج بيانات نهائيًا بناءً عليها.

## 1. الحدود

- Version prefix مرشح: `/v1`.
- Android وWeb عميلان مستقلان يتعاملان مع عقد واحد عند اعتماد Backend.
- الخادم هو مصدر الحقيقة للملكية والصلاحيات؛ لا يقبل `owner_user_id` من العميل لتحديد ملكية السجل.
- لا يُرسل raw GPS أو شاشة التطبيق أو نص إشعار خام إلى الخادم في هذا المسار.
- لا يوجد endpoint لتنفيذ قبول/رفض رحلة أو الضغط على تطبيق Uber/DiDi.
- لا يُرسل أي طلب إلى مزود LLM خارجي ما لم تُفتح بوابة الموافقة الخارجية المستقلة.

## 2. شكل الاستجابة المقترح

نجاح مرشح:
```json
{
  "data": {},
  "meta": {
    "request_id": "server-generated-id",
    "contract_version": "v1"
  }
}
```

خطأ مرشح:
```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Human-readable message",
    "retryable": false,
    "details": []
  },
  "meta": {
    "request_id": "server-generated-id",
    "contract_version": "v1"
  }
}
```

هذه envelopes لا تحدد بعد أسماء الحقول التجارية أو السياسة القانونية للاحتفاظ.

## 3. مصادقة وتفويض — TBD (A0-13 / A0-17)

- المرشح: Bearer access token عبر HTTPS، مع آلية refresh/revoke يحددها ADR مستقل.
- ممنوع تخزين كلمات المرور أو مفاتيح المزود داخل API logs.
- كل طلب يربط المستخدم من جلسة موثقة، لا من ID يقدمه العميل.
- استجابات الملكية: 401 عند غياب/انتهاء الجلسة، و403 عند محاولة الوصول إلى مورد لا يملكه المستخدم.
- **TBD:** وسيلة التسجيل والدخول، MFA، مدة الجلسة، الاستعادة، refresh rotation، logout/revoke، administrator/support access.

لا تنفذ مصادقة حقيقية قبل إغلاق A0-13.

## 4. موارد ونقاط نهاية مرشحة

| العملية | المسار المرشح | الغرض | اعتماديات / TBD |
|---|---|---|---|
| GET | `/me` | ملف الكابتن الحالي | حقول الملف والمصادقة A0-13 |
| GET / POST | `/vehicles` | عرض/إضافة مركبات الكابتن | تعدد المركبات وربط الشيفت A0-04 |
| PATCH | `/vehicles/{vehicle_id}` | تحديث بيانات مركبة | حقول وسجل التعديل A0-14 |
| GET | `/shifts?from=&to=&cursor=&limit=` | قائمة الشيفتات | اليوم التشغيلي والمنطقة الزمنية A0-07 |
| POST | `/shifts` | بدء شيفت | الحقول الإلزامية وحالة التداخل A0-03/04/11 |
| GET | `/shifts/{shift_id}` | تفاصيل الشيفت | نموذج البيانات A0-14 |
| POST | `/shifts/{shift_id}/close` | طلب إغلاق الشيفت | الحالات والتصحيح A0-11 |
| GET | `/shifts/{shift_id}/entries` | استرجاع قيود الشيفت | تعريف أنواع القيود A0-05/08/14 |
| POST | `/shifts/{shift_id}/trip-entries` | تسجيل دخل/رحلة | المصدر والأجر والعمولة A0-05/06/09 |
| POST | `/shifts/{shift_id}/expense-entries` | تسجيل مصروف | التصنيفات والخصومات A0-08/09 |
| POST | `/shifts/{shift_id}/settlements` | تسجيل تسوية/استلام | ما يعد إثباتًا وحالات التسوية A0-10 |
| GET | `/shifts/{shift_id}/summary` | ملخص مالي بعد الاعتماد | لا ينفذ قبل A0-05..09 |
| GET | `/shifts/{shift_id}/audit-events` | تاريخ التغييرات | سياسة الاحتفاظ والصلاحيات A0-11/17 |

هذه أسماء مرشحة فقط. قد تُحذف/تُدمج/تتغير بعد اعتماد use cases وERD؛ لا تعتبرها routes جاهزة.

## 5. شكل الموارد — حقول TBD

### Shift (مرشح)
- `id`: معرف خادم.
- `status`: enum غير معتمد؛ حالات الفتح/التعليق/الإغلاق/الإلغاء من A0-11.
- `started_at`, `ended_at`: UTC instant مرشح؛ اليوم التشغيلي والمنطقة الزمنية ما زالا من A0-07/11.
- `vehicle_id`: nullable/required TBD وفق A0-04.
- لا يُشتق صافي الدخل في العميل.

### Trip/Revenue Entry (مرشح)
- `source_type`, `provider`, `amount`, `currency`, `occurred_at`, `distance`, `distance_meaning`, `metadata`.
- كل الحقول تعتمد A0-05/06/09 وحقوق مصدر البيانات A0-24.
- لا تسجل العملة أو مسافة pickup/trip/return بالافتراض.

### Expense Entry (مرشح)
- `category`, `amount`, `currency`, `occurred_at`, `note`, `attachment_id`.
- التصنيفات، سياسة المرفقات والتعديل/الحذف من A0-08/11/12.

### Settlement (مرشح)
- `amount`, `currency`, `status`, `evidence_id`, `confirmed_at`.
- حالات pending/confirmed/rejected غير معتمدة حتى A0-10.

## 6. قواعد النقل والتكرار

- HTTPS فقط.
- `Idempotency-Key` مرشح مطلوب للعمليات POST التي تنشئ سجلات مالية/شيفت؛ المفتاح scoped بالمستخدم والطريقة والمسار.
- تكرار المفتاح مع payload مطابق يعيد النتيجة السابقة؛ payload مختلف يعيد conflict.
- `request_id` لكل استجابة لتتبع الأخطاء.
- Pagination cursor-based، وحد `limit` أقصى يحدد بعد SLO A0-18.
- حقول timestamps تحمل offset أو UTC واضحًا؛ لا تعتمد التقويم المالي من timestamp وحده.
- Client retries لا تنشئ سجلات مالية مكررة.
- لا توجد صلاحية حذف نهائي أو إعادة فتح قبل A0-11 وسياسة audit.

## 7. رموز الخطأ المرشحة

`UNAUTHENTICATED`, `FORBIDDEN`, `NOT_FOUND`, `VALIDATION_ERROR`, `CONFLICT`, `IDEMPOTENCY_CONFLICT`, `PRECONDITION_FAILED`, `RATE_LIMITED`, `INTERNAL_ERROR`, `SERVICE_UNAVAILABLE`.

لا تقرر status mapping النهائي قبل اختيار Backend وإتمام API error policy.

## 8. اختبارات العقد المطلوبة

- schema validation لكل request/response.
- tenant isolation: رفض قراءة/تعديل سجل مستخدم آخر.
- Idempotency تحت التزامن وبعد إعادة المحاولة.
- optimistic concurrency / version check قبل تعديل سجلات الشيفت.
- pagination stable ordering.
- contract compatibility بين Android وWeb.
- no sensitive values in logs.
- timezone/amount precision بعد اعتماد A0-07/09.

## 9. شروط تحويل المسودة إلى OpenAPI

1. إغلاق/اعتماد A0-03..14 بالقدر الذي يغير المورد أو الحالات أو الحقول.
2. اعتماد ERD A0-14 ومصفوفة الصلاحيات A0-17.
3. اعتماد Auth ADR وBackend/DB/Hosting decisions.
4. تثبيت وحدات المال والتقريب والعملة والمنطقة الزمنية.
5. إضافة أمثلة request/response صحيحة وschema validation.
6. موافقة Human Director على A0-15، ثم توليد OpenAPI 3.1 ومخططات contract tests.

**STATUS:** NON_BINDING_DRAFT / NO_BACKEND_SELECTED / NO_AUTH_SELECTED / FINANCIAL_FIELDS_TBD / A0_OPEN.
