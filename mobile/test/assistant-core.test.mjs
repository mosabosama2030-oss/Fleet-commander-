import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import {
  hasInstalledEgyptianArabic,
  safeAssistantReply,
  speechErrorMessage,
  voiceStateAfterRecognitionEnd,
  voiceStateAfterRecognitionError,
} from "../src/assistant-core.mjs";

const root = new URL("../", import.meta.url);
const readProjectFile = (path) => readFile(new URL(path, root), "utf8");

test("empty input produces a neutral prompt", () => {
  assert.match(safeAssistantReply("   "), /اكتب سؤالك/u);
});

test("operational data questions do not invent values", () => {
  const reply = safeAssistantReply("كم دخل اليوم؟");
  assert.match(reply, /لا أستطيع عرض أو تأكيد بيانات تشغيلية/u);
  assert.doesNotMatch(reply, /\d/u);
});

test("operational commands are explicitly not executed", () => {
  const reply = safeAssistantReply("ابدأ الشيفت");
  assert.match(reply, /لم يبدأ أو يتغير أي سجل/u);
});

test("assistant discloses that there is no real data or persistent history", () => {
  const reply = safeAssistantReply("هل بياناتي متصلة؟");
  assert.match(reply, /لا تتصل هذه النسخة بحساب أو بيانات أسطول حقيقية/u);
  assert.match(reply, /لا تحفظ سجل محادثة دائمًا/u);
});

test("unknown requests do not claim a live or AI connection", () => {
  const reply = safeAssistantReply("ما أفضل منطقة أذهب إليها؟");
  assert.match(reply, /ليست ذكاءً اصطناعيًا متصلًا/u);
  assert.match(reply, /لن أخمّن أرقامًا/u);
});

test("only an installed Egyptian Arabic locale is accepted", () => {
  assert.equal(hasInstalledEgyptianArabic(["en-US", "ar-EG"]), true);
  assert.equal(hasInstalledEgyptianArabic(["ar-SA"]), false);
  assert.equal(hasInstalledEgyptianArabic(["ar_EG"]), true);
  assert.equal(hasInstalledEgyptianArabic([]), false);
});

test("speech errors map to safe Arabic copy rather than native details", () => {
  assert.match(speechErrorMessage("not-allowed"), /إذن/u);
  assert.match(speechErrorMessage("language-not-supported"), /التعرف العربي المحلي/u);
  assert.match(speechErrorMessage("some-native-stack-trace"), /تعذر التعرف/u);
  assert.doesNotMatch(speechErrorMessage("some-native-stack-trace"), /native-stack/u);
});

test("voice state returns to idle after recognition ends without overwriting speech playback", () => {
  assert.equal(voiceStateAfterRecognitionEnd("listening"), "idle");
  assert.equal(voiceStateAfterRecognitionEnd("processing"), "idle");
  assert.equal(voiceStateAfterRecognitionEnd("speaking"), "speaking");
  assert.equal(voiceStateAfterRecognitionEnd("unsupported"), "unsupported");
});

test("microphone denial is distinguished from other recognition failures", () => {
  assert.equal(voiceStateAfterRecognitionError("not-allowed"), "permission-denied");
  assert.equal(voiceStateAfterRecognitionError("network"), "error");
});

test("Expo app is Android-only with microphone permission scoped to speech recognition", async () => {
  const config = JSON.parse(await readProjectFile("app.json"));
  assert.deepEqual(config.expo.platforms, ["android"]);
  assert.deepEqual(config.expo.android.permissions, ["android.permission.RECORD_AUDIO"]);
  assert.equal(config.expo.ios, undefined);
});

test("app adds no network or durable-storage client and recognition is non-persistent/on-device", async () => {
  const [app, packageJson] = await Promise.all([
    readProjectFile("App.tsx"),
    readProjectFile("package.json"),
  ]);
  const manifest = JSON.parse(packageJson);
  assert.doesNotMatch(app, /\bfetch\s*\(|\baxios\b|AsyncStorage|localStorage/u);
  assert.doesNotMatch(Object.keys(manifest.dependencies).join(" "), /firebase|supabase|openai|axios|async-storage|llm/u);
  assert.match(app, /requiresOnDeviceRecognition:\s*true/u);
  assert.match(app, /recordingOptions:\s*\{\s*persist:\s*false\s*\}/u);
});
