import type { ManualOfferAdvisorResult } from './manual-offer-advisor.ts';
import type { OfferDecisionReason } from './offer-decision.ts';

export type AdvisorShiftState = 'not_started' | 'active' | 'paused' | 'ended';
export type AdvisorDriverState = 'driving' | 'parked' | 'unknown';
export type AdvisorSelfReportedFatigue = 'okay' | 'tired' | 'very_tired';

export interface AdvisorGuidanceInput {
  readonly driverState: AdvisorDriverState;
  readonly shiftState: AdvisorShiftState;
  readonly offer?: ManualOfferAdvisorResult | null;
  /** Optional self-report only. The advisor does not infer fatigue from elapsed time. */
  readonly selfReportedFatigue?: AdvisorSelfReportedFatigue | null;
}

export type AdvisorGuidanceCategory = 'safety' | 'shift' | 'offer' | 'market' | 'wellbeing';
export type AdvisorPriority = 'critical' | 'high' | 'normal' | 'info';
export type AdvisorEvidence = 'VERIFIED' | 'PROPOSED' | 'UNKNOWN';

export interface AdvisorGuidanceCard {
  readonly code: string;
  readonly category: AdvisorGuidanceCategory;
  readonly priority: AdvisorPriority;
  readonly title: string;
  readonly message: string;
  readonly nextStep: string | null;
  readonly evidence: AdvisorEvidence;
  readonly requiresParked: boolean;
}

export interface AdvisorGuidanceResult {
  readonly mode: 'normal' | 'safety_only';
  readonly canInteract: boolean;
  readonly cards: readonly AdvisorGuidanceCard[];
}

const REASON_AR: Readonly<Record<OfferDecisionReason, string>> = {
  POLICY_NOT_APPROVED: 'لا توجد سياسة تشغيلية معتمدة؛ النتيجة WAIT لحماية السائق.',
  POLICY_INVALID: 'إعدادات السياسة غير صالحة أو غير مكتملة؛ لا يصح إصدار توصية.',
  OFFER_INVALID: 'بعض بيانات العرض غير صالحة أو خارج الحدود المتوقعة.',
  CALCULATION_OVERFLOW: 'تعذّر إكمال الحساب بأمان بسبب تجاوز حدود الدقة الرقمية.',
  OFFER_STALE: 'بيانات العرض أقدم من الحد المسموح أو وقت التقييم غير صالح.',
  LOW_CONFIDENCE: 'درجة الثقة في حقل واحد على الأقل أقل من الحد المحدد.',
  CURRENCY_MISMATCH: 'عملة العرض لا تطابق عملة السياسة.',
  PLATFORM_FEE_UNKNOWN: 'عمولة المنصة غير معروفة في السياسة الممررة.',
  PICKUP_TIME_LIMIT: 'زمن الوصول إلى الراكب تجاوز الحد المحدد في السياسة.',
  TOTAL_TIME_LIMIT: 'إجمالي زمن الوصول والرحلة تجاوز الحد المحدد في السياسة.',
  BELOW_SKIP_FLOOR: 'المؤشر المحسوب أقل من حد السياسة الممررة؛ هذه نتيجة قواعد وليست أمرًا تشغيليًا.',
  BETWEEN_DECISION_FLOORS: 'المؤشر يقع بين حدّي القرار؛ لذلك النتيجة WAIT.',
  AT_OR_ABOVE_ACCEPT_FLOOR: 'المؤشر بلغ حد السياسة الممررة؛ لا تعتبر النتيجة تصريحًا آليًا بقبول الرحلة.',
};

const FIELD_AR: Readonly<Record<string, string>> = {
  id: 'معرّف العرض',
  platform: 'المنصة',
  fareBasis: 'أساس الأجرة',
  fareEgp: 'الأجرة بالجنيه',
  pickupDistanceKm: 'مسافة الوصول',
  tripDistanceKm: 'مسافة الرحلة',
  pickupEtaMinutes: 'زمن الوصول',
  tripEtaMinutes: 'زمن الرحلة',
  capturedAt: 'وقت التقاط العرض',
  confidence: 'درجات الثقة',
  'confidence.fare': 'الثقة في الأجرة',
  'confidence.pickupDistance': 'الثقة في مسافة الوصول',
  'confidence.tripDistance': 'الثقة في مسافة الرحلة',
  'confidence.pickupEta': 'الثقة في زمن الوصول',
  'confidence.tripEta': 'الثقة في زمن الرحلة',
};

const ISSUE_AR: Readonly<Record<string, string>> = {
  MISSING_FIELD: 'حقل مطلوب ناقص',
  UNSUPPORTED_FIELD: 'حقل غير مسموح',
  INVALID_TYPE: 'نوع القيمة غير صحيح',
  INVALID_FORMAT: 'تنسيق القيمة غير صحيح',
  PRECISION_LOSS: 'القيمة تحتوي على دقة لا يمكن تمثيلها دون تقريب',
  OUT_OF_RANGE: 'القيمة خارج النطاق المسموح',
  UNSUPPORTED_VALUE: 'قيمة غير مدعومة',
  INVALID_TIMESTAMP: 'التاريخ أو الوقت غير صالح',
  INVALID_CONFIDENCE: 'درجة الثقة غير صالحة',
};

function card(
  value: AdvisorGuidanceCard,
): AdvisorGuidanceCard {
  return value;
}

function shiftCard(shiftState: AdvisorShiftState): AdvisorGuidanceCard {
  switch (shiftState) {
    case 'not_started':
      return card({
        code: 'shift.not_started',
        category: 'shift',
        priority: 'normal',
        title: 'مفيش وردية نشطة',
        message: 'حسب حالة التطبيق الممررة، لم تبدأ وردية حاليًا. ابدأ التسجيل يدويًا عندما تكون مستعدًا ومتوقفًا في مكان آمن.',
        nextStep: 'ابدأ الوردية من عنصر التحكم المخصص داخل التطبيق.',
        evidence: 'VERIFIED',
        requiresParked: true,
      });
    case 'active':
      return card({
        code: 'shift.active',
        category: 'shift',
        priority: 'info',
        title: 'الوردية مسجلة كنشطة',
        message: 'الوردية نشطة وفق الحالة الممررة. راجع سجل الوقت فقط؛ هذا السياق لا يحتوي على دخل أو وقود أو عمولات أو صافي ربح.',
        nextStep: 'حدّث سجل الرحلات والمصروفات يدويًا عند اعتماد وحدات التسجيل الخاصة بها.',
        evidence: 'VERIFIED',
        requiresParked: true,
      });
    case 'paused':
      return card({
        code: 'shift.paused',
        category: 'shift',
        priority: 'normal',
        title: 'الوردية في استراحة',
        message: 'التطبيق يسجل الوردية كمتوقفة مؤقتًا. لا تستأنف التسجيل إلا عندما تكون جاهزًا؛ لا يتم احتساب فترة الاستراحة كوقت عمل فعلي.',
        nextStep: 'استأنف الوردية يدويًا من عنصر التحكم بعد انتهاء الاستراحة.',
        evidence: 'VERIFIED',
        requiresParked: true,
      });
    case 'ended':
      return card({
        code: 'shift.ended',
        category: 'shift',
        priority: 'info',
        title: 'الوردية منتهية',
        message: 'الحالة الممررة تشير إلى انتهاء الوردية. لا تُضف وقتًا جديدًا إلى هذه الجلسة.',
        nextStep: 'ابدأ جلسة جديدة يدويًا عند بدء وردية أخرى.',
        evidence: 'VERIFIED',
        requiresParked: true,
      });
  }
}

function offerCard(offer: ManualOfferAdvisorResult): AdvisorGuidanceCard {
  if (offer.status === 'rejected') {
    const details = offer.issues.map((issue) => {
      const field = FIELD_AR[issue.field] ?? issue.field;
      const problem = ISSUE_AR[issue.code] ?? 'قيمة تحتاج إلى مراجعة';
      return field + ': ' + problem;
    });
    return card({
      code: 'offer.input_rejected',
      category: 'offer',
      priority: 'high',
      title: 'انتظر — بيانات العرض مرفوضة',
      message: 'لم يتم تقييم العرض، والنتيجة تظل WAIT. راجع: ' + details.join('؛ ') + '. لم يتم حساب أي مؤشر.',
      nextStep: 'بعد التوقف بأمان، صحّح الحقول المذكورة فقط ثم أعد إدخال العرض.',
      evidence: 'VERIFIED',
      requiresParked: true,
    });
  }

  const result = offer.result;
  const explanations = result.reasons.map((reason) => REASON_AR[reason]);
  if (result.status === 'blocked') {
    return card({
      code: 'offer.blocked',
      category: 'offer',
      priority: 'high',
      title: 'انتظر — التقييم محجوب',
      message: explanations.join(' ') + ' لم يصدر المحرك ACCEPT أو SKIP.',
      nextStep: 'لا تعتمد على العرض قبل إزالة سبب الحجب واعتماد السياسة من صاحب الصلاحية.',
      evidence: 'UNKNOWN',
      requiresParked: true,
    });
  }

  const resultName = result.decision === 'accept'
    ? 'ACCEPT'
    : result.decision === 'skip'
      ? 'SKIP'
      : 'WAIT';
  const caveat = 'تنبيه: المؤشر يمثل المساهمة بعد التكلفة المتغيرة المعروفة فقط، والزمن يقتصر على الوصول والرحلة. لا يشمل الانتظار أو المشوار الفارغ أو إعادة التموضع، وليس صافي ربح أو دخلًا فعليًا بالساعة.';
  const authority = 'هذه نتيجة القواعد والسياسة الممررة إلى المحرك فقط؛ بيانات اعتماد السياسة هنا غير موثقة تشفيريًا، ونتيجة ACCEPT أو SKIP ليست أمرًا تشغيليًا ولا تنفذ أي إجراء على تطبيق النقل.';
  return card({
    code: 'offer.evaluated',
    category: 'offer',
    priority: 'normal',
    title: 'نتيجة المحرك: ' + resultName + ' — غير مفعّلة تشغيليًا',
    message: explanations.join(' ') + ' ' + caveat + ' ' + authority,
    nextStep: 'راجع مصدر البيانات والسياسة مع Human Director قبل أي استخدام تشغيلي.',
    evidence: 'UNKNOWN',
    requiresParked: true,
  });
}

function fatigueCard(level: AdvisorSelfReportedFatigue): AdvisorGuidanceCard | null {
  if (level === 'okay') return null;
  return card({
    code: 'wellbeing.self_reported_fatigue',
    category: 'wellbeing',
    priority: 'high',
    title: 'السلامة قبل مواصلة الوردية',
    message: level === 'very_tired'
      ? 'أنت أفدت بأنك مرهق جدًا. أوقف القيادة في مكان آمن وخذ استراحة قبل التفكير في مواصلة العمل. هذا توجيه سلامة عام وليس تشخيصًا.'
      : 'أنت أفدت بأنك تشعر بالتعب. قيّم قدرتك على القيادة، وخذ استراحة في مكان آمن قبل المواصلة عند الحاجة. هذا توجيه سلامة عام وليس تشخيصًا.',
    nextStep: 'لا تستخدم الهاتف أثناء الحركة، ولا تستأنف القيادة إلا عندما تكون مستعدًا وآمنًا.',
    evidence: 'PROPOSED',
    requiresParked: true,
  });
}

/**
 * Produces deterministic, local guidance from an explicit caller snapshot.
 * No clock, GPS, network, model, platform API, or financial policy is accessed.
 */
export function buildAdvisorGuidance(input: AdvisorGuidanceInput): AdvisorGuidanceResult {
  if (input.driverState !== 'parked') {
    const isDriving = input.driverState === 'driving';
    return {
      mode: 'safety_only',
      canInteract: false,
      cards: [
        card({
          code: isDriving ? 'safety.driving' : 'safety.state_unknown',
          category: 'safety',
          priority: isDriving ? 'critical' : 'high',
          title: isDriving ? 'القيادة أولًا' : 'تأكد من التوقف الآمن',
          message: isDriving
            ? 'حالة القيادة الممررة تشير إلى أنك تقود الآن. لا تلمس الهاتف ولا تدخل بيانات؛ أوقف التفاعل واركن في مكان آمن أولًا.'
            : 'حالة القيادة غير معروفة. حفاظًا على السلامة، لن أعرض خطوات تتطلب تفاعلًا حتى تؤكد أنك متوقف في مكان آمن.',
          nextStep: null,
          evidence: isDriving ? 'VERIFIED' : 'UNKNOWN',
          requiresParked: false,
        }),
      ],
    };
  }

  const cards: AdvisorGuidanceCard[] = [
    shiftCard(input.shiftState),
  ];

  if (input.selfReportedFatigue) {
    const wellbeing = fatigueCard(input.selfReportedFatigue);
    if (wellbeing) cards.push(wellbeing);
  }

  if (input.offer) {
    cards.push(offerCard(input.offer));
  } else {
    cards.push(card({
      code: 'offer.not_provided',
      category: 'offer',
      priority: 'info',
      title: 'لا يوجد عرض قيد التقييم',
      message: 'لم تصل تفاصيل عرض في هذا السياق. لا أستطيع ترشيح قبول أو تخطي رحلة دون بيانات صريحة وسياسة معتمدة.',
      nextStep: 'أدخل بيانات العرض يدويًا بعد التوقف الآمن، واترك الحقول غير المعروفة دون تخمين.',
      evidence: 'UNKNOWN',
      requiresParked: true,
    }));
  }

  cards.push(card({
    code: 'market.no_verified_feed',
    category: 'market',
    priority: 'info',
    title: 'بيانات السوق الحية غير متاحة',
    message: 'لا يوجد في هذا السياق مصدر موثق ومحدّث للطلب أو الأسعار أو المناطق الساخنة؛ لذلك لن أخمّن منطقة أو وقت ذروة.',
    nextStep: 'اعتمد على ملاحظاتك الميدانية الموثقة إلى أن يتوفر مصدر بيانات معتمد.',
    evidence: 'UNKNOWN',
    requiresParked: true,
  }));

  return {
    mode: 'normal',
    canInteract: true,
    cards,
  };
}
