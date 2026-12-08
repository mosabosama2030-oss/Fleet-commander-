import { buildShiftGuidance, evaluateOffer, parseOfferText, summarizeShift } from "./engine.js";
import { askCaptain, benchmarkFreeModels, clearProviderKey, getSelectedModel, loadProviderKey, saveProviderKey, testFreeConnection } from "./ai.js";

const SHIFT_KEY = "fc.delta.shift.v1";
const SETTINGS_KEY = "fc.delta.settings.v1";
const $ = (id) => document.getElementById(id);
const native = () => globalThis.Capacitor?.Plugins?.FleetAssistant ?? null;

const defaultSettings = { kmPerLiter: "", fuelPriceEgp: "", commissionPercent: "", wearCostPerKmEgp: "0", targetHourlyNetEgp: "" };
let settings = loadJson(SETTINGS_KEY, defaultSettings);
let shift = loadJson(SHIFT_KEY, null);
let currentOffer = emptyOffer();
let currentEvaluation = null;
let currentOfferLogged = false;
let currentOfferSkipped = false;
let currentOfferSignature = "";
let lastCapture = "";
let pollHandle = null;
let chatBusy = false;
let recognition = null;
let conversationHistory = [];

function loadJson(key, fallback) {
  try { const value = localStorage.getItem(key); return value ? JSON.parse(value) : fallback; }
  catch { return fallback; }
}
function saveJson(key, value) {
  try { localStorage.setItem(key, JSON.stringify(value)); }
  catch { notify("تعذر الحفظ على الجهاز."); }
}
function emptyOffer() {
  return { fareEgp: null, pickupKm: 0, tripKm: null, pickupMinutes: 0, tripMinutes: null, source: "manual" };
}
function valueOf(id) {
  const raw = $(id)?.value;
  if (raw === "" || raw === undefined || raw === null) return null;
  const n = Number(raw);
  return Number.isFinite(n) ? n : null;
}
function formatMoney(value) {
  return Number.isFinite(Number(value)) ? Number(value).toLocaleString("ar-EG", { maximumFractionDigits: 1 }) + " ج" : "—";
}
function formatTime(minutes) {
  const n = Math.max(0, Math.floor(Number(minutes) || 0));
  return String(Math.floor(n / 60)).padStart(2, "0") + ":" + String(n % 60).padStart(2, "0");
}
function notify(message) {
  const el = $("connection-label");
  if (el) el.textContent = message;
}
function getSettingsFromForm() {
  return {
    kmPerLiter: valueOf("setting-km-liter"),
    fuelPriceEgp: valueOf("setting-fuel-price"),
    commissionPercent: valueOf("setting-commission"),
    wearCostPerKmEgp: valueOf("setting-wear") ?? 0,
    targetHourlyNetEgp: valueOf("setting-target"),
    voiceEnabled: $("voice-auto")?.checked !== false
  };
}
function fillSettings() {
  $("setting-km-liter").value = settings.kmPerLiter ?? "";
  $("setting-fuel-price").value = settings.fuelPriceEgp ?? "";
  $("setting-commission").value = settings.commissionPercent ?? "";
  $("setting-wear").value = settings.wearCostPerKmEgp ?? "0";
  $("setting-target").value = settings.targetHourlyNetEgp ?? "";
  $("voice-auto").checked = settings.voiceEnabled !== false;
}
function getOfferFromForm() {
  return {
    fareEgp: valueOf("fare"),
    pickupKm: valueOf("pickup-km") ?? 0,
    tripKm: valueOf("trip-km"),
    pickupMinutes: valueOf("pickup-min") ?? 0,
    tripMinutes: valueOf("trip-min"),
    source: currentOffer.source || "manual",
    confidence: currentOffer.confidence
  };
}
function fillOffer(offer) {
  $("fare").value = offer.fareEgp ?? "";
  $("pickup-km").value = offer.pickupKm ?? 0;
  $("trip-km").value = offer.tripKm ?? "";
  $("pickup-min").value = offer.pickupMinutes ?? 0;
  $("trip-min").value = offer.tripMinutes ?? "";
}
function offerContext(offer) {
  return {
    fareEgp: offer.fareEgp, pickupKm: offer.pickupKm, tripKm: offer.tripKm,
    pickupMinutes: offer.pickupMinutes, tripMinutes: offer.tripMinutes
  };
}
function setDecisionState(decision, word, summary, icon) {
  const state = $("decision-state");
  state.className = "decision-state state-" + decision;
  $("decision-word").textContent = word;
  $("decision-summary").textContent = summary;
  $("decision-icon").textContent = icon;
}
function invalidateCurrentEvaluation() {
  const signature = offerSignature(getOfferFromForm());
  if (signature !== currentOfferSignature) {
    currentOfferLogged = false;
    currentOfferSkipped = false;
    currentOfferSignature = signature;
  }
  currentEvaluation = null;
  renderGuidance();
  $("log-accepted").disabled = true;
  $("log-skipped").disabled = true;
  $("deep-analysis").disabled = true;
  $("decision-confidence").textContent = "البيانات اتغيرت";
  $("confirm-offer").disabled = !(
    currentOffer.source === "accessibility_text" &&
    valueOf("fare") !== null && valueOf("trip-km") !== null && valueOf("trip-min") !== null
  );
  setDecisionState("wait", "أعد الحساب", "فيه رقم اتغير. احسب العرض تاني قبل ما تسجل الرحلة.", "…");
  $("result-net").textContent = "—";
  $("result-hourly").textContent = "—";
  $("result-fuel").textContent = "—";
  $("result-distance").textContent = "—";
  $("result-resilience").textContent = "—";
  $("result-stress").textContent = "اختبار افتراضي: وقود +10% ووقت +15%";
  $("decision-reasons").replaceChildren(makeReason("التوصية السابقة اتلغت لأن البيانات اتعدلت."));
}
function offerSignature(offer) {
  return [
    offer?.fareEgp, offer?.pickupKm, offer?.tripKm,
    offer?.pickupMinutes, offer?.tripMinutes
  ].map((value) => value === null || value === undefined ? "" : String(value)).join("|");
}
function renderEvaluation(result) {
  currentEvaluation = result;
  renderGuidance();
  $("log-accepted").disabled = !result.ready || result.confidence !== "high" || result.decision !== "accept" || !shift || Boolean(shift.closedAt) || currentOfferLogged || currentOfferSkipped;
  $("deep-analysis").disabled = !result.ready;
  $("log-skipped").disabled = !result.ready || result.confidence !== "high" || !shift || Boolean(shift.closedAt) || currentOfferLogged || currentOfferSkipped;
  $("decision-confidence").textContent = result.ready ? (result.confidence === "high" ? "بيانات مؤكدة" : "راجع وأكد الأرقام") : "بيانات ناقصة";
  $("confirm-offer").disabled = !(result.ready && result.confidence !== "high");
  if (!result.ready) {
    setDecisionState("wait", "استنى", "مش هقدر أديك حكم مالي قبل ما نكمل: " + result.missing.join("، "), "…");
    $("result-net").textContent = "—";
    $("result-hourly").textContent = "—";
    $("result-fuel").textContent = "—";
    $("result-distance").textContent = "—";
    $("result-resilience").textContent = "—";
    $("result-stress").textContent = "أكمل البيانات أولاً";
    $("decision-reasons").replaceChildren(...result.reasons.map(makeReason));
    return;
  }
  const map = {
    accept: ["اقبل", "العرض مناسب لهدفك حسب بيانات التشغيل اللي دخلتها.", "✓"],
    wait: ["استنى", "العرض قريب من الحد، بس لسه أقل من هدفك.", "…"],
    skip: ["سيب", "العرض مش محقق عائدك المستهدف أو صافيُه ضعيف.", "×"]
  };
  const state = map[result.decision];
  setDecisionState(result.decision, state[0], state[1], state[2]);
  $("result-net").textContent = formatMoney(result.netEgp);
  $("result-hourly").textContent = formatMoney(result.hourlyNetEgp);
  $("result-fuel").textContent = formatMoney(result.fuelCostEgp);
  $("result-distance").textContent = Number(result.totalKm).toFixed(1) + " كم";
  $("result-resilience").textContent = result.resilience + " · " + Math.round(result.stressCoveragePercent) + "%";
  $("result-stress").textContent = "صافي الساعة في السيناريو الضاغط: " + formatMoney(result.stressHourlyNetEgp);
  $("decision-reasons").replaceChildren(...result.reasons.map(makeReason));
}
function makeReason(text) {
  const li = document.createElement("li");
  li.textContent = text;
  return li;
}
function evaluateCurrentOffer(speak = true) {
  currentOffer = getOfferFromForm();
  const signature = offerSignature(currentOffer);
  if (signature !== currentOfferSignature) {
    currentOfferLogged = false;
    currentOfferSkipped = false;
    currentOfferSignature = signature;
  }
  settings = getSettingsFromForm();
  const result = evaluateOffer(currentOffer, settings);
  renderEvaluation(result);
  if (speak) speakText(result.ready
    ? "رأيي في العرض: " + (result.decision === "accept" ? "اقبل" : result.decision === "skip" ? "سيب" : "استنى")
      + ". صافي الرحلة حوالي " + Math.round(result.netEgp) + " جنيه، ومعدل الصافي " + Math.round(result.hourlyNetEgp) + " جنيه في الساعة."
    : "استنى يا كابتن. ناقصني " + result.missing.slice(0, 3).join("، "));
  return result;
}
function persistShift() {
  saveJson(SHIFT_KEY, shift);
  renderShift();
}
function renderShift() {
  const open = Boolean(shift && !shift.closedAt);
  $("start-shift").disabled = open;
  $("end-shift").disabled = !open;
  $("shift-state").textContent = open ? "شيفت مفتوح" : shift?.closedAt ? "الشيفت اتقفل" : "مش بدأ";
  const summary = shift ? summarizeShift(shift) : { trips: 0, skippedOffers: 0, grossEgp: 0, estimatedNetEgp: 0, elapsedMinutes: 0 };
  $("metric-gross").innerHTML = formatMoney(summary.grossEgp).replace(" ج", ' <small>جنيه</small>');
  $("metric-net").innerHTML = (shift ? formatMoney(summary.estimatedNetEgp).replace(" ج", ' <small>جنيه</small>') : '— <small>جنيه</small>');
  $("metric-trips").textContent = String(summary.trips);
  const duration = shift?.startedAt ? (shift.closedAt
    ? Math.max(0, (new Date(shift.closedAt) - new Date(shift.startedAt)) / 60000)
    : summary.elapsedMinutes) : 0;
  const shiftHourly = duration > 0 ? summary.estimatedNetEgp / (duration / 60) : null;
  $("metric-hourly").textContent = shiftHourly === null || !Number.isFinite(shiftHourly) ? "—" : formatMoney(shiftHourly).replace(" ج", "");
  const targetHourly = Number(settings.targetHourlyNetEgp);
  const progress = Number.isFinite(shiftHourly) && targetHourly > 0 ? Math.max(0, Math.min(100, shiftHourly / targetHourly * 100)) : 0;
  $("goal-fill").style.width = progress.toFixed(1) + "%";
  $("goal-caption").textContent = Number.isFinite(shiftHourly)
    ? "المعدل المسجل " + Math.round(shiftHourly) + " جنيه/ساعة" + (targetHourly > 0 ? " · " + Math.round(progress) + "% من الهدف" : "")
    : "سجّل رحلات عشان نحسب معدل صافي الساعة";
  $("metric-time").textContent = formatTime(duration);
  if (!shift) {
    $("shift-summary").innerHTML = "<p>ابدأ الشيفت، وسجّل الرحلات اللي قبلتها من توصيات أوربت. هتقدر تسألني عن الدخل والصافي والوقت وعدد الرحلات.</p>";
    $("recent-trips").innerHTML = "<strong>آخر الرحلات</strong><p>لسه مفيش رحلات مسجلة.</p>";
    renderGuidance();
    return;
  }
  $("shift-summary").innerHTML =
    '<div class="shift-numbers"><div><span>الإجمالي المسجل</span><strong>' + formatMoney(summary.grossEgp) +
    '</strong></div><div><span>الصافي التقديري بعد المصروفات المسجلة</span><strong>' + formatMoney(summary.estimatedNetEgp) +
    '</strong></div><div><span>المسافة المسجلة</span><strong>' + summary.distanceKm.toFixed(1) +
    ' كم</strong></div><div><span>المصروفات الإضافية</span><strong>' + formatMoney(summary.expensesEgp) + '</strong></div></div>';
  const rows = (shift.trips || []).slice(-4).reverse().map((trip, index) =>
    '<div class="trip-row"><span>رحلة ' + ((shift.trips.length - index)) + ' · ' + Number(trip.totalKm).toFixed(1) + ' كم</span><span>' + formatMoney(trip.netEgp) + '</span></div>'
  ).join("");
  $("recent-trips").innerHTML = "<strong>آخر الرحلات</strong>" + (rows || "<p>لسه مفيش رحلات مسجلة.</p>");
  $("shift-state-summary").textContent = open ? "الشيفت شغال" : "ملخص محفوظ";
  renderGuidance();
}
function renderGuidance() {
  const guidance = buildShiftGuidance(shift, settings, currentEvaluation, Date.now());
  $("guidance-title").textContent = guidance.title;
  $("guidance-copy").textContent = guidance.message;
  $("guidance-items").replaceChildren(...guidance.items.map((text) => {
    const item = document.createElement("li");
    item.textContent = text;
    return item;
  }));
}
function renderModelStatus(label) {
  $("model-status").textContent = label;
}
function appendBubble(text, who) {
  const item = document.createElement("div");
  item.className = "bubble bubble-" + who;
  item.textContent = text;
  $("conversation").append(item);
  $("conversation").scrollTop = $("conversation").scrollHeight;
}
async function speakText(text) {
  const safeText = String(text || "").slice(0, 1000);
  if (!safeText) return;
  const plugin = native();
  if (plugin?.speakText) {
    try {
      await plugin.speakText({ text: safeText, language: "ar-EG" });
      return;
    } catch { /* Browser speech is the fallback. */ }
  }
  if (!("speechSynthesis" in window)) {
    $("voice-status").textContent = "الصوت غير متاح على الجهاز ده.";
    return;
  }
  window.speechSynthesis.cancel();
  const utterance = new SpeechSynthesisUtterance(safeText);
  utterance.lang = "ar-EG";
  utterance.rate = 1.02;
  const voices = window.speechSynthesis.getVoices();
  const arabic = voices.find((voice) => voice.lang?.toLowerCase() === "ar-eg")
    || voices.find((voice) => voice.lang?.toLowerCase().startsWith("ar"));
  if (arabic) utterance.voice = arabic;
  window.speechSynthesis.speak(utterance);
}
function shiftContext() {
  const summary = shift ? summarizeShift(shift) : null;
  return summary ? {
    recordedTrips: summary.trips, skippedOffers: summary.skippedOffers, grossEgp: summary.grossEgp,
    estimatedNetEgp: summary.estimatedNetEgp, distanceKm: summary.distanceKm,
    expensesEgp: summary.expensesEgp, elapsedMinutes: summary.elapsedMinutes,
    netPerElapsedHourEgp: summary.elapsedMinutes > 0 ? summary.estimatedNetEgp / (summary.elapsedMinutes / 60) : null
  } : null;
}
function shiftNarration() {
  const s = shiftContext();
  if (!s) return "لسه ما بدأتش شيفت. لما تبدأ وتسجل الرحلات هقدر أقرألك ملخصها.";
  const hourly = Number.isFinite(s.netPerElapsedHourEgp) ? Math.round(s.netPerElapsedHourEgp) : null;
  return "الشيفت فيه " + s.recordedTrips + " رحلة مسجلة، وسبت " + s.skippedOffers + " عروض. إجمالي الأجرة " + Math.round(s.grossEgp)
    + " جنيه. الصافي التقديري بعد المصروفات المسجلة " + Math.round(s.estimatedNetEgp)
    + " جنيه. مدة الشيفت " + formatTime(s.elapsedMinutes) + ". معدل الصافي " + (hourly === null ? "لسه مش متاح" : hourly + " جنيه في الساعة")
    + ". والمسافة المسجلة " + s.distanceKm.toFixed(1) + " كيلو. الأرقام دي للرحلات اللي سجلتها هنا بس.";
}

async function sendChat(prompt) {
  const text = String(prompt || "").trim();
  if (!text || chatBusy) return;
  appendBubble(text, "user");
  $("chat-input").value = "";
  chatBusy = true;
  renderModelStatus("أوربت بتفكر...");
  try {
    const result = await askCaptain({
      prompt: text,
      history: conversationHistory.slice(-8),
      shiftSummary: shiftContext(),
      offer: currentOffer ? offerContext(currentOffer) : null,
      evaluation: currentEvaluation?.ready ? {
        decision: currentEvaluation.decision, netEgp: currentEvaluation.netEgp,
        hourlyNetEgp: currentEvaluation.hourlyNetEgp, fuelCostEgp: currentEvaluation.fuelCostEgp,
        totalKm: currentEvaluation.totalKm, totalMinutes: currentEvaluation.totalMinutes,
        stressHourlyNetEgp: currentEvaluation.stressHourlyNetEgp,
        targetCoveragePercent: currentEvaluation.targetCoveragePercent,
        stressCoveragePercent: currentEvaluation.stressCoveragePercent,
        resilience: currentEvaluation.resilience
      } : null
    });
    appendBubble(result.text, "assistant");
    conversationHistory.push({ role: "user", content: text }, { role: "assistant", content: result.text });
    conversationHistory = conversationHistory.slice(-12);
    renderModelStatus("نموذج حي · " + result.model);
    speakText(result.text);
  } catch (error) {
    const fallback = localAnswer(text);
    appendBubble(fallback + "\n\nملحوظة: النموذج الحي غير متصل حالياً — " + error.message, "assistant");
    renderModelStatus("النموذج غير متصل");
    speakText(fallback);
  } finally {
    chatBusy = false;
  }
}
function localAnswer(prompt) {
  const q = prompt.toLowerCase();
  if (q.includes("شيفت") || q.includes("دخل") || q.includes("صافي")) return shiftNarration();
  if (currentEvaluation?.ready) {
    return "بالأرقام الحالية، رأيي " + (currentEvaluation.decision === "accept" ? "اقبل" : currentEvaluation.decision === "skip" ? "سيب" : "استنى")
      + ". الصافي " + Math.round(currentEvaluation.netEgp) + " جنيه، ومعدل الصافي " + Math.round(currentEvaluation.hourlyNetEgp)
      + " جنيه في الساعة. ده حساب وقود وعمولة وصيانة حسب الإعدادات اللي دخلتها.";
  }
  return "أنا معاك يا كابتن. لسه محتاج بيانات العرض أو إعدادات العربية عشان أديك رأي مبني على أرقام، مش تخمين.";
}
async function startShift() {
  if (shift && !shift.closedAt) return;
  shift = { id: "shift-" + Date.now(), startedAt: new Date().toISOString(), closedAt: null, trips: [], skippedOffers: [], expenses: [], expensesEgp: 0 };
  persistShift();
  if (currentEvaluation?.ready) renderEvaluation(currentEvaluation);
  speakText("الشيفت بدأ. أنا متابع معاك. أول عرض ابعتهولي أو فعّل قراءة الشاشة.");
}
async function endShift() {
  if (!shift || shift.closedAt) return;
  shift.closedAt = new Date().toISOString();
  persistShift();
  if (currentEvaluation?.ready) renderEvaluation(currentEvaluation);
  speakText(shiftNarration() + " الشيفت اتقفل.");
}
function logAccepted() {
  if (!currentEvaluation?.ready || currentEvaluation.decision !== "accept" || !shift || shift.closedAt) return;
  if (currentOfferLogged) return;
  const trip = {
    at: new Date().toISOString(), fareEgp: currentEvaluation.fareEgp,
    totalKm: currentEvaluation.totalKm, totalMinutes: currentEvaluation.totalMinutes,
    netEgp: currentEvaluation.netEgp, decision: currentEvaluation.decision
  };
  shift.trips.push(trip);
  currentOfferLogged = true;
  persistShift();
  renderEvaluation(currentEvaluation);
  appendBubble("سجلت الرحلة. صافيها التقديري " + Math.round(trip.netEgp) + " جنيه.", "assistant");
  speakText("تمام، سجلت الرحلة. صافيها التقديري " + Math.round(trip.netEgp) + " جنيه.");
}
function logSkipped() {
  if (!currentEvaluation?.ready || currentEvaluation.confidence !== "high" || !shift || shift.closedAt || currentOfferLogged || currentOfferSkipped) return;
  if (!Array.isArray(shift.skippedOffers)) shift.skippedOffers = [];
  shift.skippedOffers.push({
    at: new Date().toISOString(), fareEgp: currentEvaluation.fareEgp,
    totalKm: currentEvaluation.totalKm, totalMinutes: currentEvaluation.totalMinutes,
    netEgp: currentEvaluation.netEgp, hourlyNetEgp: currentEvaluation.hourlyNetEgp
  });
  currentOfferSkipped = true;
  persistShift();
  renderEvaluation(currentEvaluation);
  appendBubble("اتسجل إنك سبت العرض. مش هضيفه للدخل، لكنه اتحفظ ضمن العروض المتروكة للمراجعة.", "assistant");
  speakText("تمام، سبت العرض. سجلته ضمن العروض المتروكة.");
}

async function getScreenStatus() {
  const plugin = native();
  if (!plugin?.getScreenStatus) {
    $("reader-status").textContent = "Android فقط";
    $("reader-help").textContent = "قراءة الشاشة متاحة في نسخة Android بعد إضافة الإذن؛ استخدم اللصق اليدوي مؤقتاً.";
    $("approve-app").disabled = true;
    $("toggle-reader").disabled = true;
    return null;
  }
  try {
    const status = await plugin.getScreenStatus();
    $("reader-status").textContent = status.enabled ? (status.captureEnabled ? "القراءة شغالة" : "الإذن مفعّل") : "الإذن غير مفعّل";
    $("approve-app").disabled = !status.enabled || !status.lastSeenPackage || status.lastSeenPackage === "com.mosaabai.fleetcommander";
    $("toggle-reader").disabled = !status.enabled || !status.selectedPackage;
    $("toggle-reader").textContent = status.captureEnabled ? "أوقف القراءة" : "ابدأ القراءة";
    if (status.selectedPackage) $("reader-help").textContent = "التطبيق المعتمد: " + status.selectedPackage + ". القراءة محصورة فيه فقط.";
    else if (status.lastSeenPackage) $("reader-help").textContent = "آخر تطبيق ظهر: " + status.lastSeenPackage + ". اضغط اعتماد التطبيق الظاهر لو ده تطبيق المشاوير.";
    else $("reader-help").textContent = "فعّل إذن القراءة من إعدادات Android، افتح تطبيق المشاوير، ثم ارجع واعتمد التطبيق الظاهر.";
    return status;
  } catch (error) {
    $("reader-status").textContent = "تعذر فحص الإذن";
    return null;
  }
}
async function syncNativeOperatingSettings() {
  const plugin = native();
  if (!plugin?.saveOperatingSettings) return;
  try {
    const numberOrNull = (value) => value === null || value === undefined || value === ""
      ? null
      : (Number.isFinite(Number(value)) ? Number(value) : null);
    await plugin.saveOperatingSettings({
      kmPerLiter: numberOrNull(settings.kmPerLiter),
      fuelPriceEgp: numberOrNull(settings.fuelPriceEgp),
      commissionPercent: numberOrNull(settings.commissionPercent),
      wearCostPerKmEgp: numberOrNull(settings.wearCostPerKmEgp),
      targetHourlyNetEgp: numberOrNull(settings.targetHourlyNetEgp),
      voiceEnabled: settings.voiceEnabled !== false
    });
  } catch {
    $("reader-help").textContent = "تعذر مزامنة إعدادات الحساب الصوتي. أعد حفظ الإعدادات.";
  }
}
async function openAccessibility() {
  const plugin = native();
  if (!plugin?.openAccessibilitySettings) {
    notify("افتح التطبيق على Android لتفعيل قراءة الشاشة.");
    return;
  }
  await plugin.openAccessibilitySettings();
  notify("فعّل خدمة Fleet Commander من إعدادات إمكانية الوصول، ثم ارجع للتطبيق.");
}
async function approveScreenApp() {
  const plugin = native();
  if (!plugin?.setSelectedPackage) return;
  const status = await getScreenStatus();
  if (!status?.lastSeenPackage || status.lastSeenPackage === "com.mosaabai.fleetcommander") {
    notify("افتح تطبيق المشاوير أولاً ثم ارجع هنا.");
    return;
  }
  await plugin.setSelectedPackage({ packageName: status.lastSeenPackage });
  await getScreenStatus();
  notify("تم اعتماد التطبيق المحدد للقراءة.");
}
async function toggleScreenReader() {
  const plugin = native();
  if (!plugin?.setCaptureEnabled) return;
  const status = await getScreenStatus();
  const enabled = !status?.captureEnabled;
  if (enabled) {
    settings = getSettingsFromForm();
    await syncNativeOperatingSettings();
  }
  try {
    await plugin.setCaptureEnabled({ enabled });
  } catch (error) {
    notify(error?.message || "تعذر تغيير حالة قراءة الشاشة.");
    return;
  }
  await getScreenStatus();
  if (enabled && !pollHandle) pollHandle = window.setInterval(pollScreenText, 1600);
  if (!enabled && pollHandle) {
    window.clearInterval(pollHandle);
    pollHandle = null;
  }
  notify(enabled ? "بدأت قراءة التطبيق المحدد." : "تم إيقاف قراءة الشاشة.");
}
async function pollScreenText() {
  const plugin = native();
  if (!plugin?.consumeLatestScreenText) return;
  try {
    const payload = await plugin.consumeLatestScreenText();
    const text = String(payload?.text || "").trim();
    if (!text || text === lastCapture || text.length < 8) return;
    lastCapture = text;
    $("screen-text").value = text.slice(0, 2500);
    const parsed = parseOfferText(text);
    if (parsed.fareEgp === null && parsed.tripKm === null && parsed.tripMinutes === null) return;
    currentOffer = parsed;
    fillOffer(parsed);
    $("capture-time").textContent = "آخر قراءة محلية: " + new Date().toLocaleTimeString("ar-EG") + " · راجع الحقول قبل القرار.";
    evaluateCurrentOffer(false);
  } catch {
    // A stale accessibility event must not interrupt the shift.
  }
}

$("start-shift").addEventListener("click", startShift);
$("end-shift").addEventListener("click", endShift);
$("evaluate-offer").addEventListener("click", () => evaluateCurrentOffer(true));
$("confirm-offer").addEventListener("click", () => {
  currentOffer = { ...getOfferFromForm(), source: "manual_confirmed", confidence: 1 };
  $("capture-time").textContent = "تم تأكيد بيانات العرض يدويًا. القرار مبني على الأرقام الظاهرة.";
  $("confirm-offer").disabled = true;
  evaluateCurrentOffer(false);
});
$("deep-analysis").addEventListener("click", async () => {
  if (!currentEvaluation?.ready) return;
  $("deep-analysis").disabled = true;
  $("deep-analysis").textContent = "أوربت بتراجع العرض...";
  try {
    const result = await askCaptain({
      prompt: "اعمل مراجعة ثانية مستقلة للعرض: قيّم نسبة وقت الوصول إلى الرحلة، صافي الساعة مقارنة بالهدف، ومخاطر الرجوع بدون راكب أو الزحمة أو رسوم الطريق. لا تخترع معلومات عن الوجهة أو المرور؛ اذكر بوضوح ما لا نعرفه. لا تغيّر الحسابات الحتمية ولا تحول التوصية إلى أمر تنفيذ. اختم برأي مختصر وأهم سؤال ناقص.",
      shiftSummary: shiftContext(),
      offer: offerContext(currentOffer),
      evaluation: {
        decision: currentEvaluation.decision, netEgp: currentEvaluation.netEgp,
        hourlyNetEgp: currentEvaluation.hourlyNetEgp, fuelCostEgp: currentEvaluation.fuelCostEgp,
        totalKm: currentEvaluation.totalKm, totalMinutes: currentEvaluation.totalMinutes,
        targetHourlyNetEgp: currentEvaluation.targetHourlyNetEgp
      }
    });
    appendBubble("مراجعة أوربت العميقة: " + result.text, "assistant");
    speakText(result.text);
    renderModelStatus("نموذج حي · " + result.model);
  } catch (error) {
    appendBubble("التحليل العميق غير متاح: " + error.message, "assistant");
    speakText("النموذج مش متاح دلوقتي. اعتمد على الحسابات الظاهرة أو جرّب بعدين.");
  } finally {
    $("deep-analysis").disabled = !currentEvaluation?.ready;
    $("deep-analysis").textContent = "تحليل عميق بالنموذج الحي";
  }
});
$("log-accepted").addEventListener("click", logAccepted);
$("log-skipped").addEventListener("click", logSkipped);
$("clear-offer").addEventListener("click", () => {
  currentOffer = emptyOffer(); currentEvaluation = null;
  currentOfferLogged = false; currentOfferSkipped = false; currentOfferSignature = "";
  fillOffer(currentOffer);
  $("confirm-offer").disabled = true;
  $("screen-text").value = ""; $("capture-time").textContent = "تم مسح العرض الحالي.";
  renderEvaluation({ ready:false, decision:"wait", missing:["عرض الرحلة"], reasons:["في انتظار العرض التالي."] });
});
$("parse-screen-text").addEventListener("click", () => {
  const parsed = parseOfferText($("screen-text").value);
  currentOffer = parsed; fillOffer(parsed);
  $("capture-time").textContent = "تم تحليل النص محلياً. راجع الحقول المستخرجة.";
  evaluateCurrentOffer(true);
});
["fare", "pickup-km", "trip-km", "pickup-min", "trip-min"].forEach((id) => {
  $(id).addEventListener("input", invalidateCurrentEvaluation);
});
$("screen-text").addEventListener("input", () => {
  currentOffer.source = "manual";
  invalidateCurrentEvaluation();
});
["setting-km-liter", "setting-fuel-price", "setting-commission", "setting-wear", "setting-target"].forEach((id) => {
  $(id).addEventListener("input", invalidateCurrentEvaluation);
});
$("voice-auto").addEventListener("change", () => {
  settings = getSettingsFromForm();
  saveJson(SETTINGS_KEY, settings);
  syncNativeOperatingSettings();
});
$("save-settings").addEventListener("click", () => {
  settings = getSettingsFromForm();
  saveJson(SETTINGS_KEY, settings);
  syncNativeOperatingSettings();
  notify("إعدادات الربحية اتحفظت على الجهاز.");
  if (valueOf("fare") !== null) evaluateCurrentOffer(false);
});
$("open-accessibility").addEventListener("click", openAccessibility);
$("approve-app").addEventListener("click", approveScreenApp);
$("toggle-reader").addEventListener("click", toggleScreenReader);
$("read-shift").addEventListener("click", async () => {
  const summary = shiftNarration();
  if (!shift) return speakText(summary);
  try {
    const result = await askCaptain({
      prompt: "اقرألي حالة الشيفت الحالي في جملتين، واديني توجيه عملي للساعة الجاية. وضح إن الأرقام للرحلات المسجلة هنا فقط، وميّز المسجل عن أي توقع.",
      history: conversationHistory.slice(-8),
      shiftSummary: shiftContext()
    });
    appendBubble(result.text, "assistant"); speakText(result.text); renderModelStatus("نموذج حي · " + result.model);
  } catch { speakText(summary); }
});
$("add-expense").addEventListener("click", () => {
  if (!shift || shift.closedAt) {
    speakText("ابدأ الشيفت الأول قبل ما تسجل مصروف.");
    notify("لازم تبدأ شيفت مفتوح قبل تسجيل المصروف.");
    return;
  }
  $("expense-dialog").showModal();
});
$("expense-form").addEventListener("submit", (event) => {
  event.preventDefault();
  const amount = valueOf("expense-value");
  if (!Number.isFinite(amount) || amount <= 0) return;
  if (!shift) shift = { id: "shift-" + Date.now(), startedAt: new Date().toISOString(), closedAt:null, trips:[], expenses:[], expensesEgp:0 };
  const note = $("expense-note").value.trim();
  shift.expenses.push({ at:new Date().toISOString(), amountEgp:amount, note });
  shift.expensesEgp = Number(shift.expensesEgp || 0) + amount;
  $("expense-dialog").close();
  $("expense-form").reset();
  persistShift();
  speakText("سجلت مصروف " + Math.round(amount) + " جنيه.");
});
$("chat-form").addEventListener("submit", (event) => {
  event.preventDefault();
  sendChat($("chat-input").value);
});
async function startVoiceInput() {
  const plugin = native();
  if (plugin?.startVoiceRecognition) {
    $("voice-input").disabled = true;
    $("voice-status").textContent = "افتح نظام الاستماع واتكلم بالمصري...";
    try {
      const result = await plugin.startVoiceRecognition();
      const transcript = String(result?.text || "").trim();
      if (!transcript) throw new Error("ماسمعتش كلام واضح.");
      $("chat-input").value = transcript;
      $("voice-status").textContent = "سمعتك: " + transcript.slice(0, 90);
      await sendChat(transcript);
      return;
    } catch (error) {
      if (/إلغاء|cancel|ماسمعتش/i.test(String(error?.message || ""))) {
        $("voice-status").textContent = "الاستماع اتقفل. جرّب تاني وإنت واقف بأمان.";
        return;
      }
    } finally {
      $("voice-input").disabled = false;
    }
  }
  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SpeechRecognition) {
    $("voice-status").textContent = "التعرّف الصوتي مش متاح على الجهاز. استخدم الكتابة أو جرّب نسخة Android.";
    return;
  }
  if (recognition) recognition.stop();
  recognition = new SpeechRecognition();
  recognition.lang = "ar-EG";
  recognition.interimResults = false;
  recognition.maxAlternatives = 1;
  recognition.onresult = (event) => {
    const transcript = String(event.results?.[0]?.[0]?.transcript || "").trim();
    if (!transcript) return;
    $("chat-input").value = transcript;
    $("voice-status").textContent = "سمعتك: " + transcript.slice(0, 90);
    sendChat(transcript);
  };
  recognition.onerror = () => { $("voice-status").textContent = "مفيش صوت واضح؛ جرّب تاني وإنت واقف بأمان."; };
  recognition.onend = () => { $("voice-input").disabled = false; };
  $("voice-input").disabled = true;
  $("voice-status").textContent = "أوربت بتسمعك… اتكلم وإنت واقف في مكان آمن.";
  try { recognition.start(); }
  catch { $("voice-input").disabled = false; $("voice-status").textContent = "التعرّف الصوتي مش قادر يبدأ دلوقتي."; }
}
$("voice-input").addEventListener("click", startVoiceInput);
document.querySelectorAll("[data-ask]").forEach((button) => button.addEventListener("click", () => sendChat(button.dataset.ask || "")));

$("save-model-key").addEventListener("click", async () => {
  try {
    const result = await saveProviderKey($("openrouter-key").value);
    $("openrouter-key").value = "";
    $("model-detail").textContent = result.secure
      ? "المفتاح اتحفظ مشفراً في Android Keystore."
      : "المفتاح محفوظ في ذاكرة الجلسة الحالية فقط. افتح نسخة Android لحفظه في المخزن المشفر.";
    renderModelStatus("مفتاح محفوظ");
  } catch (error) { $("model-detail").textContent = error.message; }
});
$("test-model").addEventListener("click", async () => {
  try {
    $("model-detail").textContent = "بختبر الاتصال وأستعلم عن النماذج المجانية...";
    const result = await testFreeConnection();
    $("model-detail").textContent = "الاتصال ناجح · " + result.modelsFound + " نموذج مجاني متاح · استجابة " + result.latencyMs + "ms · النموذج: " + result.model;
    renderModelStatus("نموذج حي متصل");
  } catch (error) {
    $("model-detail").textContent = "فشل الاتصال: " + error.message;
    renderModelStatus("غير متصل");
  }
});
$("benchmark-models").addEventListener("click", async () => {
  try {
    $("benchmark-results").replaceChildren();
    $("model-detail").textContent = "اختبار أفضل ٣ نماذج صفرية السعر، بطلب حسابي قصير لكل نموذج...";
    const result = await benchmarkFreeModels((message) => { $("model-detail").textContent = message; });
    result.models.forEach((model) => {
      const row = document.createElement("div");
      row.className = "benchmark-row";
      const name = document.createElement("span");
      name.textContent = model.name;
      const status = document.createElement("strong");
      status.textContent = model.status === "ok" ? "دقة الاختبار " + model.score + "/6 · " + model.latencyMs + "ms" : "فشل الاتصال";
      row.append(name, status);
      $("benchmark-results").append(row);
    });
    $("model-detail").textContent = result.selected
      ? "اتحدد أفضل نموذج من الاختبار: " + result.selected + ". التقييم يقيس صحة المثال وسرعة الاستجابة، مش ضمان جودة كل إجابة."
      : "مفيش نموذج اجتاز الاختبار. جرّب تاني بعد التأكد من المفتاح والحصة.";
    renderModelStatus(result.selected ? "تم اختيار نموذج" : "غير متصل");
  } catch (error) {
    $("model-detail").textContent = "تعذر اختبار النماذج: " + error.message;
    renderModelStatus("غير متصل");
  }
});
$("delete-model-key").addEventListener("click", async () => {
  await clearProviderKey();
  $("openrouter-key").value = "";
  $("model-detail").textContent = "تم مسح مفتاح النموذج من المخزن المحلي.";
  renderModelStatus("الذكاء غير متصل");
});

fillSettings();
renderShift();
renderEvaluation({ ready:false, decision:"wait", missing:["عرض الرحلة","إعدادات العربية"], reasons:["في انتظار بيانات العرض وإعداد تكلفة التشغيل."] });
syncNativeOperatingSettings();
getScreenStatus().then((status) => {
  if (status?.captureEnabled && !pollHandle) pollHandle = window.setInterval(pollScreenText, 1600);
});
loadProviderKey().then((key) => {
  if (key) renderModelStatus("مفتاح نموذج محفوظ");
});
if (navigator.onLine) $("connection-dot").classList.add("is-online");
window.addEventListener("online", () => $("connection-dot").classList.add("is-online"));
window.addEventListener("offline", () => $("connection-dot").classList.remove("is-online"));
window.setInterval(() => {
  if (shift && !shift.closedAt) renderShift();
}, 30000);
