const API = "https://openrouter.ai/api/v1";
const KEY_NAME = "openrouter";
const memorySecrets = new Map();
const SELECTED_MODEL_KEY = "fc.assistant.model.v1";

function nativePlugin() {
  return globalThis.Capacitor?.Plugins?.FleetAssistant ?? null;
}

export async function saveProviderKey(key) {
  const value = String(key ?? "").trim();
  if (!value) throw new Error("اكتب مفتاح OpenRouter أولاً.");
  const native = nativePlugin();
  if (native?.saveSecret) {
    await native.saveSecret({ key: KEY_NAME, value });
    memorySecrets.delete(KEY_NAME);
    return { secure: true };
  }
  memorySecrets.set(KEY_NAME, value);
  return { secure: false };
}

export async function loadProviderKey() {
  const native = nativePlugin();
  if (native?.readSecret) {
    try {
      const result = await native.readSecret({ key: KEY_NAME });
      if (result?.value) return result.value;
    } catch {
      // Fail closed to session-only memory; never fall back to localStorage.
    }
  }
  return memorySecrets.get(KEY_NAME) ?? "";
}

export async function clearProviderKey() {
  memorySecrets.delete(KEY_NAME);
  const native = nativePlugin();
  if (native?.deleteSecret) await native.deleteSecret({ key: KEY_NAME });
}

function isZeroPrice(value) {
  if (value === 0 || value === "0") return true;
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed === 0;
}

function isFreeTextModel(model) {
  const price = model?.pricing ?? {};
  const modalities = model?.architecture?.output_modalities ?? ["text"];
  const supported = model?.supported_parameters ?? [];
  return String(model?.id ?? "").endsWith(":free")
    && isZeroPrice(price.prompt) && isZeroPrice(price.completion)
    && modalities.includes("text") && supported.includes("max_tokens");
}

function sanitizePrompt(value) {
  return String(value ?? "")
    .replace(/[A-Z0-9._%+-]+@[A-Z0-9.-]+[.][A-Z]{2,}/gi, "[بريد محذوف]")
    .replace(/([+]?20|0)?1[0125][0-9]{8}/g, "[هاتف محذوف]")
    .slice(0, 1200);
}
async function requestJson(url, init = {}, timeoutMs = 20000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, { ...init, signal: controller.signal });
    const body = await response.json().catch(() => ({}));
    if (!response.ok) {
      const message = body?.error?.message || body?.message || ("HTTP " + response.status);
      throw new Error(message);
    }
    return body;
  } catch (error) {
    if (error?.name === "AbortError") throw new Error("انتهت مهلة الاتصال بالنموذج.");
    throw error;
  } finally {
    clearTimeout(timer);
  }
}

async function authHeaders() {
  const key = await loadProviderKey();
  if (!key) throw new Error("مفتاح OpenRouter غير محفوظ. ضيفه من الإعدادات.");
  return { Authorization: "Bearer " + key, "Content-Type": "application/json", "X-Title": "Fleet Commander" };
}

export async function discoverFreeModels() {
  const headers = await authHeaders();
  const body = await requestJson(API + "/models?sort=intelligence-high-to-low&max_price=0&output_modalities=text", { headers });
  const data = Array.isArray(body.data) ? body.data : [];
  return data.filter(isFreeTextModel).slice(0, 30).map((model) => ({
    id: model.id,
    name: model.name || model.id,
    contextLength: model.context_length ?? null,
    promptPrice: model.pricing?.prompt ?? "unknown",
    completionPrice: model.pricing?.completion ?? "unknown"
  }));
}

async function complete(model, messages, maxTokens = 180) {
  const headers = await authHeaders();
  const started = performance.now();
  const body = await requestJson(API + "/chat/completions", {
    method: "POST",
    headers,
    body: JSON.stringify({
      model,
      messages,
      max_tokens: maxTokens,
    })
  }, 35000);
  const text = body?.choices?.[0]?.message?.content;
  if (typeof text !== "string" || !text.trim()) throw new Error("النموذج رجّع إجابة فاضية.");
  return { text: text.trim(), model: body.model || model, latencyMs: Math.round(performance.now() - started) };
}

function extractJson(text) {
  const match = text.match(/\{[\s\S]*\}/);
  if (!match) return null;
  try { return JSON.parse(match[0]); } catch { return null; }
}

export async function benchmarkFreeModels(onProgress = () => {}) {
  const models = await discoverFreeModels();
  if (!models.length) throw new Error("مفيش نماذج نصية مجانية متاحة دلوقتي.");
  const candidates = models.slice(0, 3);
  const expected = { decision: "skip", netEgp: 88, hourlyNetEgp: 88 };
  const results = [];
  for (const model of candidates) {
    onProgress("بختبر " + model.name);
    try {
      const result = await complete(model.id, [
        { role: "system", content: "You are a strict trip-economics calculator. Return exactly one JSON object with decision, netEgp, hourlyNetEgp. Do not add prose." },
        { role: "user", content: "Test case: fare 160 EGP; total distance 20 km; total duration 60 minutes; fuel efficiency 10 km/liter; fuel price 20 EGP/liter; platform commission 20%; wear cost 0; target net hourly 150 EGP. Expected math: fuel 40, commission 32, net 88, net/hour 88, decision skip. Return JSON only." }
      ], 96);
      const parsed = extractJson(result.text);
      let score = 0;
      if (parsed?.decision === expected.decision) score += 2;
      if (Math.abs(Number(parsed?.netEgp) - expected.netEgp) <= 1) score += 2;
      if (Math.abs(Number(parsed?.hourlyNetEgp) - expected.hourlyNetEgp) <= 1) score += 2;
      results.push({ ...model, latencyMs: result.latencyMs, score, status: "ok", actualModel: result.model });
    } catch (error) {
      results.push({ ...model, score: -1, status: "failed", error: error.message });
    }
  }
  const best = results.filter((r) => r.status === "ok" && r.score >= 4)
    .sort((a, b) => b.score - a.score || a.latencyMs - b.latencyMs)[0];
  if (best) localStorage.setItem(SELECTED_MODEL_KEY, best.id);
  return { models: results, selected: best?.id ?? null };
}

export function getSelectedModel() {
  try { return localStorage.getItem(SELECTED_MODEL_KEY) || "openrouter/free"; }
  catch { return "openrouter/free"; }
}

export async function askCaptain({ prompt, shiftSummary, offer, evaluation, history = [] }) {
  const model = getSelectedModel();
  const context = {
    shift: shiftSummary ?? null,
    currentOffer: offer ?? null,
    deterministicEvaluation: evaluation ?? null
  };
  const system = [
    "أنت أوربت، نظام المساعدة التشغيلية الذكي في Fleet Commander لسائقي القاهرة.",
    "اتكلم بالعامية المصرية الطبيعية، جمل قصيرة وواضحة ومناسبة للاستماع أثناء الوقوف الآمن.",
    "أنت مستشار تشغيل فقط. لا تدّعي أنك ترى بيانات غير موجودة في السياق.",
    "الحسابات المالية في deterministicEvaluation هي المصدر؛ لا تغيّرها ولا تخترع سعر بنزين أو عمولة أو مسافة. اشرح مؤشر تحمّل الظروف stressCoveragePercent كاختبار افتراضي فقط، وليس تنبؤاً بالطقس أو الزحام.",
    "حلّل سياق الشيفت التراكمي، وقارن معدل الأداء بالهدف فقط إذا كان عدد السجلات كافياً، واذكر حجم العينة.",
    "لو البيانات ناقصة قل ما الذي ينقص. اذكر سبب التوصية والمخاطر والبديل العملي.",
    "ممنوع ادعاء الزحام أو الطلب الحي أو أوقات الانتظار أو الحوافز دون مصدر موجود في السياق.",
    "لا تطلب من السائق كتابة أو قراءة طويلة أثناء القيادة. لا تصدر أمر قبول آلي لأي رحلة.",
    "لا تكشف سلسلة التفكير الداخلية؛ أعطِ خلاصة قرار وأسباب قصيرة قابلة للتحقق."
  ].join(" ");
  const priorMessages = Array.isArray(history) ? history.slice(-8)
    .filter((item) => item && (item.role === "user" || item.role === "assistant") && typeof item.content === "string")
    .map((item) => ({ role: item.role, content: sanitizePrompt(item.content).slice(0, 700) })) : [];
  const messages = [
    { role: "system", content: system },
    ...priorMessages,
    { role: "user", content: "سياق الوردية والعرض الحالي بصيغة JSON: " + JSON.stringify(context) + "\nطلب الكابتن: " + sanitizePrompt(prompt) }
  ];
  try {
    return await complete(model, messages, 320);
  } catch (primaryError) {
    if (model === "openrouter/free") throw primaryError;
    try {
      return await complete("openrouter/free", messages, 260);
    } catch {
      throw primaryError;
    }
  }
}

export async function testFreeConnection() {
  const models = await discoverFreeModels();
  const result = await complete("openrouter/free", [
    { role: "system", content: "Reply only with: اتصال ناجح" },
    { role: "user", content: "اختبار اتصال Fleet Commander. اكتب: اتصال ناجح" }
  ], 32);
  return { modelsFound: models.length, model: result.model, latencyMs: result.latencyMs, text: result.text };
}
