# شاشة معايرة قارئ العروض

الهدف: الكابتن يشغّل عرض حقيقي، ويشوف كل قيمة التطبيق قارئها من الكارت جنب الحكم، ويصحّح أي حقل غلط. كل تصحيح بيتخزن **عينة مرجعية** تتحاكم عليها تغييرات القارئ بعد كده.

## اللي بتعرضه الشاشة

لكل عرض متقرأ، الحقول دي بالقيمة اللي اتقرأت بالظبط:

| الحقل | المصدر في `RideOfferEvent` |
| --- | --- |
| السعر | `fareAmount` |
| مسافة الاستلام / دقايق الاستلام | `pickupDistanceKm` / `pickupEtaMinutes` |
| مسافة الرحلة / دقايق الرحلة | `tripDistanceKm` / `tripDurationMinutes` |
| العمولة | `commissionPercentOnScreen` |
| النظام (أوبر / ديدي / واصلني / فلكس) | `system` |
| المزايدات | `bidOptionsEgp` |

فوق الحقول: الحكم على القراءة الأصلية، وتحته الحكم بعد التصحيح (نفس محرك `LiveOfferVerdictEngine` اللي الـoverlay بيستخدمه، ونفس تنسيق `OfferVerdictFormatter`). الحقل اللي اتقرأ ومش موجود على الشاشة يظهر «—» ومش بيتخمّن.

## قواعد التصحيح

- التصحيح **نسخة** من العرض المتقرأ فيها الحقل متغيّر. القارئ (`RideOfferParser`) ومحرك الحكم (`LiveOfferVerdictEngine`) ما اتلمسوش.
- المدخلات العربية مقبولة: أرقام عربية-هندية (٥٫٥)، فاصلة عشرية عربية، ووحدة مكتوبة مع الرقم (كم / دقيقة / ج.م / %) بتتشال قبل القراءة.
- المدى المسموح: السعر > 0، المسافة 0–1000 كم، الدقايق 0–1440، العمولة 0–60%، لحد 6 مزايدات. أي قيمة برّه المدى بتترفض برسالة عربية، والعرض ما بيتغيّرش.
- اسم النظام لازم يكون واحد من الأسماء المعروفة (أوبر، ديدي، واصلني، فلكس) وإلا بيترفض بدل التخمين.
- تصحيح مسافة الرحلة بيحدّث `distanceKm` و`distanceMeaning` للرحلة **لو** المسافة الحالية مش مسافة استلام؛ مسافة الاستلام ما بتتغيّرش من تصحيح الرحلة.

## العينة المرجعية

`OfferCalibrationSample` بتحفظ: الحقول زي ما اتقرأت، التصحيحات اللي الكابتن كتبها، القيم بعد التصحيح، والحكم قبل وبعد. `referenceLine()` بتطلع سطر ثابت للـcorpus:

```
offer-calibration-v1|<sampleId>|<offerId>|<system>|<fare>|<pickupKm>|<pickupMin>|<tripKm>|<tripMin>|<commission>|<bids>|<FIELD=typed,...>
```

ما فيش أي نص من الإشعار أو الشاشة في العينة، ولا في الملف.

## التخزين

`OfferCalibrationStore` بيحفظ العينات مشفّرة (AES/GCM بمفتاح AndroidKeyStore) في `filesDir`، بنفس أسلوب `RideOfferInboxStore`. سقف 200 عينة، والملف اللي نسخته غير مدعومة بيتشال بدل ما يتقرأ غلط.

## الحقن في الشاشة

الشاشة ملف جديد ومستقلة. سطر واحد في `FleetCommanderApp.kt` جوه `CommanderDestination.OFFERS` بعد `ScreenReadingAccessPanel()`:

```kotlin
OfferCalibrationScreen()
```

من غير `verdictContext` الشاشة بتعرض القراءة والتصحيحات والعينات، وبس. لما يتبعت `LiveVerdictContext` (نفس اللي `OfferVerdictService` بيبنيه بـ`OfferVerdictInputsFactory` + `LiveVerdictContextBuilder`) بيظهر الحكم قبل وبعد.

## التحقق

- منطق الشاشة كله (القراءة، التصحيح، العينة، الكوديك، حالة الشاشة) Kotlin خالص من غير أي نوع Android، و16 اختبار في `OfferCalibrationTest` بيغطوه على JVM عادي، مع اختبارات المشروع الحالية.
- `OfferCalibrationStore` و`OfferCalibrationScreen` بيلمسوا `android.*` و`androidx.compose.*`، فالتحقق بتاعهم في CI (`:app:testDebugUnitTest` + `:app:assembleDebug`) زي باقي شاشات المشروع.
