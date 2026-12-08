const DIGITS = Object.freeze({
  "٠":"0","١":"1","٢":"2","٣":"3","٤":"4","٥":"5","٦":"6","٧":"7","٨":"8","٩":"9",
  "۰":"0","۱":"1","۲":"2","۳":"3","۴":"4","۵":"5","۶":"6","۷":"7","۸":"8","۹":"9"
});

export function normalizeDigits(value) {
  return String(value ?? "").replace(/[٠-٩۰-۹]/g, (digit) => DIGITS[digit]).replace(/٬/g, ",").replace(/٫/g, ".");
}

function numberList(pattern, text) {
  return [...text.matchAll(pattern)].map((match) => Number(match[1].replace(/,/g, ""))).filter(Number.isFinite);
}

export function parseOfferText(rawText) {
  const text = normalizeDigits(rawText).replace(/\s+/g, " ").trim();
  const fareMatch = text.match(/(?:جنيه(?:اً)?|ج\.م|EGP|LE)\s*([0-9]+(?:[.,][0-9]+)?)|([0-9]+(?:[.,][0-9]+)?)\s*(?:جنيه|ج\.م|EGP|LE)/i);
  const fareRaw = fareMatch ? (fareMatch[1] || fareMatch[2]) : null;
  const fare = fareRaw === null ? null : Number(fareRaw.replace(/,/g, ""));
  const distances = numberList(/([0-9]+(?:[.,][0-9]+)?)\s*(?:كم|كلم|كيلومتر(?:ات)?|km)/gi, text);
  const durations = numberList(/([0-9]+(?:[.,][0-9]+)?)\s*(?:دقيقة|دقائق|دقايق|min|mins|minutes)/gi, text);
  const pickupKm = distances.length >= 2 ? distances[0] : 0;
  const tripKm = distances.length >= 2 ? distances[1] : (distances[0] ?? null);
  const pickupMinutes = durations.length >= 2 ? durations[0] : 0;
  const tripMinutes = durations.length >= 2 ? durations[1] : (durations[0] ?? null);
  const detected = [fare, tripKm, tripMinutes].filter((v) => v !== null).length;
  const completeRouteFields = distances.length >= 2 && durations.length >= 2;
  return { fareEgp: Number.isFinite(fare) ? fare : null, pickupKm, tripKm, pickupMinutes, tripMinutes,
    source: "accessibility_text", rawTextLength: text.length,
    confidence: detected === 3 && completeRouteFields ? 1 : 0.5 };
}

function finitePositive(value) {
  const number = Number(value);
  return Number.isFinite(number) && number > 0;
}

export function evaluateOffer(offer, settings) {
  const required = [
    ["سعر الرحلة", offer.fareEgp],
    ["مسافة الرحلة", offer.tripKm],
    ["مدة الرحلة", offer.tripMinutes],
    ["استهلاك العربية كم/لتر", settings.kmPerLiter],
    ["سعر لتر البنزين", settings.fuelPriceEgp],
    ["هدف صافي الربح بالساعة", settings.targetHourlyNetEgp]
  ];
  const missing = required.filter((entry) => !finitePositive(entry[1])).map((entry) => entry[0]);
  const commissionWasEntered = settings.commissionPercent !== null && settings.commissionPercent !== undefined && settings.commissionPercent !== "";
  const commission = Number(settings.commissionPercent);
  const wearPerKm = Number(settings.wearCostPerKmEgp ?? 0);
  if (!commissionWasEntered) missing.push("عمولة المنصة — اكتب النسبة أو 0 صراحةً");
  const pickupKm = Math.max(0, Number(offer.pickupKm ?? 0));
  const pickupMinutes = Math.max(0, Number(offer.pickupMinutes ?? 0));
  const tripKm = Number(offer.tripKm);
  const tripMinutes = Number(offer.tripMinutes);
  if (commissionWasEntered && (!Number.isFinite(commission) || commission < 0 || commission > 100)) missing.push("عمولة المنصة بين 0 و100%");
  if (!Number.isFinite(wearPerKm) || wearPerKm < 0) missing.push("تكلفة استهلاك العربية لكل كم");
  if (missing.length) return { decision: "wait", ready: false, missing, reasons: ["لازم نكمل البيانات قبل توصية ربح موثوقة."], confidence: "low" };

  const totalKm = pickupKm + tripKm;
  const totalMinutes = pickupMinutes + tripMinutes;
  if (totalKm <= 0 || totalMinutes <= 0) return { decision: "wait", ready: false, missing: ["مسافة أو زمن صحيح"], reasons: ["المسافة والزمن لازم يكونوا أكبر من صفر."], confidence: "low" };

  const fare = Number(offer.fareEgp);
  const fuelCost = (totalKm / Number(settings.kmPerLiter)) * Number(settings.fuelPriceEgp);
  const commissionCost = fare * (commission / 100);
  const wearCost = totalKm * wearPerKm;
  const netEgp = fare - commissionCost - fuelCost - wearCost;
  const hourlyNetEgp = (netEgp / totalMinutes) * 60;
  const target = Number(settings.targetHourlyNetEgp);
  let decision = "skip";
  if (netEgp > 0 && hourlyNetEgp >= target) decision = "accept";
  else if (netEgp > 0 && hourlyNetEgp >= target * 0.8) decision = "wait";

  const stressFuelCost = fuelCost * 1.10;
  const stressMinutes = totalMinutes * 1.15;
  const stressNetEgp = fare - commissionCost - stressFuelCost - wearCost;
  const stressHourlyNetEgp = (stressNetEgp / stressMinutes) * 60;
  const targetCoveragePercent = (hourlyNetEgp / target) * 100;
  const stressCoveragePercent = (stressHourlyNetEgp / target) * 100;
  const resilience = stressCoveragePercent >= 100 ? "قوي" : stressCoveragePercent >= 80 ? "متوسط" : "حساس للظروف";
  const reasons = [
    "الوقت المحسوب يشمل الوصول للراكب والرحلة نفسها.",
    "وقود تقديري " + fuelCost.toFixed(1) + " جنيه وعمولة " + commissionCost.toFixed(1) + " جنيه.",
    "صافي تقديري " + netEgp.toFixed(1) + " جنيه خلال " + totalMinutes.toFixed(0) + " دقيقة.",
    "اختبار تحمّل افتراضي: الوقود +10% والوقت +15% يجعل صافي الساعة " + stressHourlyNetEgp.toFixed(1) + " جنيه (" + resilience + ")."
  ];
  if (decision === "accept") reasons.unshift("العرض يحقق هدف صافي الربح بالساعة المحدد.");
  if (decision === "wait") reasons.unshift("العرض قريب من الهدف لكنه أقل منه؛ راجع احتمالات الزحمة والرجوع فاضي.");
  if (decision === "skip") reasons.unshift("العرض أقل من الحد الاقتصادي أو صافيُه غير موجب.");

  return { decision, ready: true, fareEgp: fare, totalKm, totalMinutes,
    fuelCostEgp: fuelCost, commissionCostEgp: commissionCost, wearCostEgp: wearCost,
    netEgp, hourlyNetEgp, targetHourlyNetEgp: target, stressNetEgp, stressHourlyNetEgp,
    targetCoveragePercent, stressCoveragePercent, resilience, reasons,
    confidence: offer.confidence !== undefined && offer.confidence < 1 ? "medium" : "high" };
}

export function summarizeShift(shift, now = Date.now()) {
  const trips = Array.isArray(shift?.trips) ? shift.trips : [];
  const grossEgp = trips.reduce((sum, trip) => sum + Number(trip.fareEgp || 0), 0);
  const estimatedNetEgp = trips.reduce((sum, trip) => sum + Number(trip.netEgp || 0), 0);
  const distanceKm = trips.reduce((sum, trip) => sum + Number(trip.totalKm || 0), 0);
  const minutes = trips.reduce((sum, trip) => sum + Number(trip.totalMinutes || 0), 0);
  const expensesEgp = Number(shift?.expensesEgp || 0);
  const startedAt = shift?.startedAt ? new Date(shift.startedAt) : null;
  const endedAt = shift?.closedAt ? new Date(shift.closedAt) : null;
  const stopAt = endedAt && Number.isFinite(endedAt.getTime()) ? endedAt : new Date(now);
  const elapsedMinutes = startedAt && Number.isFinite(startedAt.getTime()) && Number.isFinite(stopAt.getTime())
    ? Math.max(0, (stopAt.getTime() - startedAt.getTime()) / 60000) : 0;
  return { trips: trips.length, skippedOffers: Array.isArray(shift?.skippedOffers) ? shift.skippedOffers.length : 0,
    grossEgp, estimatedNetEgp: estimatedNetEgp - expensesEgp,
    distanceKm, tripMinutes: minutes, expensesEgp, elapsedMinutes };
}


export function buildShiftGuidance(shift, settings = {}, evaluation = null, now = Date.now()) {
  const summary = shift ? summarizeShift(shift, now) : null;
  const items = [];
  const missing = [];
  if (!(Number(settings.kmPerLiter) > 0)) missing.push("استهلاك العربية");
  if (!(Number(settings.fuelPriceEgp) > 0)) missing.push("سعر البنزين");
  if (settings.commissionPercent === null || settings.commissionPercent === undefined || settings.commissionPercent === "") missing.push("عمولة المنصة أو تأكيد إنها صفر");
  if (!(Number(settings.targetHourlyNetEgp) > 0)) missing.push("هدف صافي الساعة");

  if (evaluation?.ready) {
    const title = evaluation.decision === "accept" ? "العرض بيحقق هدفك الحسابي" :
      evaluation.decision === "skip" ? "العرض مش مناسب بهدفك الحالي" : "العرض قريب من الحد";
    const advice = evaluation.decision === "accept" ? "اقبل بعد مراجعة ظروف الطريق" :
      evaluation.decision === "skip" ? "سيب العرض" : "استنى أو راجع العرض";
    const offerItems = [
      advice + " — صافي تقديري " + Math.round(evaluation.netEgp) + " جنيه، ومعدل " + Math.round(evaluation.hourlyNetEgp) + " جنيه في الساعة.",
      "الحساب شمل الوصول والرحلة والوقود والعمولة واستهلاك العربية المُدخل.",
      "الزحام والرسوم والرجوع بدون راكب مش محسوبين إلا لو دخلت بياناتهم."
    ];
    if (evaluation.confidence !== "high") offerItems.unshift("راجع الأرقام المقروءة من الشاشة قبل الاعتماد على التوصية.");
    return { title, message: "ده تقييم حسابي للعرض الحالي، مش ضمان للربح ولا قراءة للطلب في السوق.", items: offerItems };
  }

  if (!shift) {
    return {
      title: "جاهز أبدأ معاك",
      message: "ابدأ الشيفت واضبط بيانات العربية. هتابع السجل اللي بتدخله من غير ما أخمّن بيانات السوق.",
      items: [
        missing.length ? "الإعدادات الناقصة: " + missing.join("، ") + "." : "إعدادات الربحية الأساسية مكتملة.",
        "فعّل قارئ الشاشة لتقييم العرض من التطبيق اللي تختاره على Android."
      ]
    };
  }

  if (missing.length) items.push("كمّل الإعدادات دي عشان حساب الربحية يبقى صالح: " + missing.join("، ") + ".");
  if (summary.elapsedMinutes >= 180 && !shift.closedAt) {
    items.push("عدّى ٣ ساعات على بداية الشيفت؛ قيّم تركيزك وخد راحة آمنة لو محتاج.");
  }
  const target = Number(settings.targetHourlyNetEgp);
  const hourly = summary.elapsedMinutes > 0 ? summary.estimatedNetEgp / (summary.elapsedMinutes / 60) : null;
  if (summary.trips >= 3 && Number.isFinite(hourly) && target > 0) {
    items.push(hourly >= target
      ? "معدل صافي الشيفت المسجل " + Math.round(hourly) + " جنيه/ساعة، أعلى من هدفك. حافظ على الانتقائية وراقب المسافة الفاضية."
      : "معدل صافي الشيفت المسجل " + Math.round(hourly) + " جنيه/ساعة، أقل من هدفك. راجع تكاليفك وأوقات الانتظار قبل تغيير طريقة شغلك.");
    items.push("المعدل مبني على " + summary.trips + " رحلات مسجلة وزمن الشيفت المنقضي؛ مش توقع للرحلات القادمة.");
  } else {
    items.push("لسه العينة صغيرة لتقييم نمط الشيفت بثقة. سجّل الرحلات والوقت والمصروفات الفعلية.");
  }
  if (summary.skippedOffers > 0) {
    items.push("عندك " + summary.skippedOffers + " عرض متروك مسجل؛ راجع إعدادات الحد الأدنى لو قرارات الرفض كتيرة.");
  }
  if (shift.closedAt) {
    return { title: "الشيفت اتقفل", message: "الملخص النهائي ثابت على وقت الإنهاء، والأرقام مبنية على السجلات الموجودة.", items };
  }
  return {
    title: "متابع معاك خطوة بخطوة",
    message: "المسجل لحد دلوقتي: " + summary.trips + " رحلات، وصافي تقديري " + Math.round(summary.estimatedNetEgp) + " جنيه.",
    items: items.slice(0, 4)
  };
}
