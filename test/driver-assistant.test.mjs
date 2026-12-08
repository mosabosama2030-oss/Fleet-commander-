import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { buildShiftGuidance, evaluateOffer, normalizeDigits, parseOfferText, summarizeShift } from "../web/engine.js";

test("normalizes Arabic and Persian numerals", () => {
  assert.equal(normalizeDigits("١٢٣٫٥"), "123.5");
  assert.equal(normalizeDigits("۱۲۳"), "123");
});

test("extracts fare, two distances, and two durations from offer text", () => {
  const parsed = parseOfferText("الأجرة ١٦٠ جنيه - الوصول ٣ كم ٧ دقائق - الرحلة ٢٣ كم ٣٧ دقيقة");
  assert.equal(parsed.fareEgp, 160);
  assert.equal(parsed.pickupKm, 3);
  assert.equal(parsed.tripKm, 23);
  assert.equal(parsed.pickupMinutes, 7);
  assert.equal(parsed.tripMinutes, 37);
});

test("does not recommend a trip when core operating costs are missing", () => {
  const result = evaluateOffer({ fareEgp: 160, tripKm: 23, tripMinutes: 37 }, {});
  assert.equal(result.ready, false);
  assert.equal(result.decision, "wait");
  assert.ok(result.missing.includes("سعر لتر البنزين"));
  assert.ok(result.missing.some((item) => item.includes("عمولة المنصة")));
});

test("requires explicit commission entry but accepts an intentional zero", () => {
  const offer = { fareEgp: 100, pickupKm: 0, tripKm: 10, pickupMinutes: 0, tripMinutes: 30 };
  const settings = { kmPerLiter: 10, fuelPriceEgp: 20, targetHourlyNetEgp: 100, wearCostPerKmEgp: 0 };
  assert.equal(evaluateOffer(offer, settings).ready, false);
  const result = evaluateOffer(offer, { ...settings, commissionPercent: 0 });
  assert.equal(result.ready, true);
  assert.equal(result.commissionCostEgp, 0);
});

test("calculates net earnings and hourly net deterministically", () => {
  const result = evaluateOffer(
    { fareEgp: 200, pickupKm: 2, tripKm: 18, pickupMinutes: 5, tripMinutes: 35 },
    { kmPerLiter: 10, fuelPriceEgp: 17, commissionPercent: 20, wearCostPerKmEgp: 1, targetHourlyNetEgp: 150 }
  );
  assert.equal(result.ready, true);
  assert.equal(result.fuelCostEgp, 34);
  assert.equal(result.commissionCostEgp, 40);
  assert.equal(result.wearCostEgp, 20);
  assert.equal(result.netEgp, 106);
  assert.equal(result.hourlyNetEgp, 159);
  assert.equal(result.decision, "accept");
});

test("rejects invalid percentage and keeps negative-profit offers out", () => {
  const bad = evaluateOffer({ fareEgp: 100, tripKm: 20, tripMinutes: 30 }, {
    kmPerLiter: 10, fuelPriceEgp: 20, commissionPercent: 120, targetHourlyNetEgp: 100
  });
  assert.equal(bad.ready, false);
  const loss = evaluateOffer({ fareEgp: 20, tripKm: 20, tripMinutes: 30 }, {
    kmPerLiter: 10, fuelPriceEgp: 20, commissionPercent: 0, targetHourlyNetEgp: 100
  });
  assert.equal(loss.decision, "skip");
  assert.ok(loss.netEgp < 0);
});

test("summarizes the current shift from recorded trips only", () => {
  const result = summarizeShift({
    trips: [{ fareEgp: 100, netEgp: 60, totalKm: 10, totalMinutes: 30 }],
    skippedOffers: [{ fareEgp: 80 }],
    expensesEgp: 10
  });
  assert.equal(result.trips, 1);
  assert.equal(result.skippedOffers, 1);
  assert.equal(result.grossEgp, 100);
  assert.equal(result.estimatedNetEgp, 50);
  assert.equal(result.distanceKm, 10);
});

test("AI adapter never persists API keys in browser localStorage or receives raw screen text", () => {
  const source = readFileSync(new URL("../web/ai.js", import.meta.url), "utf8");
  assert.match(source, /saveSecret/);
  assert.match(source, /memorySecrets\.set/);
  assert.doesNotMatch(source, /localStorage\.setItem\(["'](?:openrouter|api[_-]?key|secret|token)/i);
  assert.match(source, /deterministicEvaluation/);
  assert.doesNotMatch(source, /rawScreenText|screenText|accessibilitySnapshot/);
});

test("native plugin is registered and its accessibility service is declared", () => {
  const activity = readFileSync(new URL("../android/app/src/main/java/com/mosaabai/fleetcommander/MainActivity.java", import.meta.url), "utf8");
  const manifest = readFileSync(new URL("../android/app/src/main/AndroidManifest.xml", import.meta.url), "utf8");
  const settings = readFileSync(new URL("../android/app/src/main/res/xml/fleet_screen_reader_service.xml", import.meta.url), "utf8");
  const plugin = readFileSync(new URL("../android/app/src/main/java/com/mosaabai/fleetcommander/FleetAssistantPlugin.java", import.meta.url), "utf8");
  assert.match(activity, /registerPlugin\(FleetAssistantPlugin\.class\)/);
  assert.match(manifest, /BIND_ACCESSIBILITY_SERVICE/);
  assert.match(settings, /canRetrieveWindowContent="true"/);
  assert.match(plugin, /saveOperatingSettings/);
  assert.match(plugin, /AndroidKeyStore/);
  assert.match(manifest, /allowBackup="false"/);
});

test("background AI review sends numeric trip facts only through the free router", () => {
  const source = readFileSync(new URL("../android/app/src/main/java/com/mosaabai/fleetcommander/FleetScreenReaderService.java", import.meta.url), "utf8");
  assert.match(source, /request\.put\("model", "openrouter\/free"\)/);
  assert.match(source, /facts\.put\("deterministic_net_egp", net\)/);
  assert.match(source, /facts\.put\("deterministic_decision", decision\)/);
  assert.doesNotMatch(source, /facts\.put\("(?:screen|raw|snapshot|package|location)/i);
  assert.match(source, /readOpenRouterKey\(\)/);
  assert.match(source, /count >= 12/);
  assert.match(source, /request\.put\("model", "openrouter\/free"\)/);
});

test("screen reader is opt-in, app-scoped and cannot click external UI", () => {
  const source = readFileSync(new URL("../android/app/src/main/java/com/mosaabai/fleetcommander/FleetScreenReaderService.java", import.meta.url), "utf8");
  assert.match(source, /preferences\.getBoolean\("capture_enabled", false\)/);
  assert.match(source, /selected\.equals\(packageName\)/);
  assert.match(source, /!node\.isPassword\(\) && !node\.isEditable\(\)/);
  assert.match(source, /analyzeAndSpeak\(snapshot, preferences\)/);
  assert.match(source, /TextToSpeech\.QUEUE_FLUSH/);
  assert.doesNotMatch(source, /performAction|ACTION_CLICK|screencap/i);
});


test("closed shift duration stops at its recorded closing time", () => {
  const result = summarizeShift({
    startedAt: "2026-12-08T10:00:00.000Z",
    closedAt: "2026-12-08T11:15:00.000Z",
    trips: [],
    expensesEgp: 0
  }, Date.parse("2026-12-08T15:00:00.000Z"));
  assert.equal(result.elapsedMinutes, 75);
});

test("proactive offer guidance preserves deterministic decision and known omissions", () => {
  const result = buildShiftGuidance(
    { startedAt: "2026-12-08T10:00:00.000Z", trips: [], skippedOffers: [], expensesEgp: 0 },
    { kmPerLiter: 10, fuelPriceEgp: 20, commissionPercent: 20, targetHourlyNetEgp: 150 },
    { ready: true, confidence: "high", decision: "skip", netEgp: 88, hourlyNetEgp: 88 },
    Date.parse("2026-12-08T11:00:00.000Z")
  );
  assert.match(result.title, /مش مناسب/);
  assert.ok(result.items.some((item) => item.includes("سيب العرض")));
  assert.ok(result.items.some((item) => item.includes("الرجوع بدون راكب")));
});

test("proactive shift guidance does not infer live demand from a small personal sample", () => {
  const result = buildShiftGuidance(
    { startedAt: "2026-12-08T10:00:00.000Z", trips: [{ fareEgp: 100, netEgp: 60, totalKm: 10, totalMinutes: 30 }], skippedOffers: [], expensesEgp: 0 },
    { kmPerLiter: 10, fuelPriceEgp: 20, commissionPercent: 20, targetHourlyNetEgp: 150 },
    null,
    Date.parse("2026-12-08T10:45:00.000Z")
  );
  assert.ok(result.items.some((item) => item.includes("العينة صغيرة")));
  assert.ok(!result.items.some((item) => /الطلب عالي|المنطقة زحمة|فيه طلب دلوقتي/.test(item)));
});

test("Android plugin exposes Egyptian Arabic system speech recognition", () => {
  const native = readFileSync(new URL("../android/app/src/main/java/com/mosaabai/fleetcommander/FleetAssistantPlugin.java", import.meta.url), "utf8");
  assert.match(native, /startVoiceRecognition/);
  assert.match(native, /RecognizerIntent\.EXTRA_LANGUAGE/);
  assert.match(native, /"ar-EG"/);
  assert.match(native, /@ActivityCallback/);
  assert.match(native, /startActivityForResult\(call, intent, "voiceRecognitionResult"\)/);
});

test("offer evaluation includes a conservative fuel-and-time stress scenario without changing the base decision", () => {
  const result = evaluateOffer(
    { fareEgp: 200, pickupKm: 2, tripKm: 18, pickupMinutes: 5, tripMinutes: 35 },
    { kmPerLiter: 10, fuelPriceEgp: 17, commissionPercent: 20, wearCostPerKmEgp: 1, targetHourlyNetEgp: 150 }
  );
  assert.equal(result.decision, "accept");
  assert.ok(result.stressHourlyNetEgp < result.hourlyNetEgp);
  assert.ok(result.stressCoveragePercent < result.targetCoveragePercent);
  assert.ok(["قوي", "متوسط", "حساس للظروف"].includes(result.resilience));
});
test("ORBIT rebrand retains the existing shift storage keys for backward compatibility", () => {
  const source = readFileSync(new URL("../web/app.js", import.meta.url), "utf8");
  const html = readFileSync(new URL("../web/index.html", import.meta.url), "utf8");
  assert.match(source, /fc\.delta\.shift\.v1/);
  assert.match(source, /fc\.delta\.settings\.v1/);
  assert.match(html, /ORBIT/);
  assert.doesNotMatch(html, /DELTA|دلتا/);
});
