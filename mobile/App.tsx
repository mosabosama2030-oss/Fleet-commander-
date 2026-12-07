import React, { useCallback, useEffect, useRef, useState } from "react";
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  Platform,
  Pressable,
  ScrollView,
  StatusBar,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import * as Speech from "expo-speech";
import {
  hasInstalledEgyptianArabic,
  safeAssistantReply,
  speechErrorMessage,
  voiceStateAfterRecognitionEnd,
  voiceStateAfterRecognitionError,
} from "./src/assistant-core.mjs";

type VoiceState = "idle" | "checking" | "listening" | "processing" | "speaking" | "unsupported" | "permission-denied" | "error";
type Message = { id: number; role: "captain" | "assistant"; text: string };
type RecognitionModule = typeof import("expo-speech-recognition").ExpoSpeechRecognitionModule;
type Subscription = { remove: () => void };

const COLORS = {
  background: "#09131A",
  surface: "#101F28",
  surfaceRaised: "#172933",
  line: "#273B45",
  gold: "#E0B86C",
  goldSoft: "#3A3021",
  text: "#F3F4F2",
  muted: "#A7B6BC",
  green: "#83C4A5",
  danger: "#F0A39B",
};

const QUICK_PROMPTS = [
  "كيف أستخدم المساعد؟",
  "هل بياناتي متصلة؟",
  "كيف أبدأ الشيفت؟",
  "اعرض دخل اليوم",
];

function loadRecognitionModule(): RecognitionModule | null {
  try {
    return require("expo-speech-recognition").ExpoSpeechRecognitionModule as RecognitionModule;
  } catch {
    return null;
  }
}

export default function App() {
  const [draft, setDraft] = useState("");
  const [isProcessing, setIsProcessing] = useState(false);
  const [voiceState, setVoiceState] = useState<VoiceState>("idle");
  const [voiceMessage, setVoiceMessage] = useState(
    "الصوت لا يبدأ إلا بطلبك. لن يحاول التطبيق التعرف إلا على الجهاز إذا كانت العربية المحلية متاحة.",
  );
  const [speakingId, setSpeakingId] = useState<number | null>(null);
  const [messages, setMessages] = useState<Message[]>([
    {
      id: 1,
      role: "assistant",
      text: "أهلًا يا كابتن. يمكنك الكتابة أو إملاء سؤال لمراجعته قبل الإرسال. هذه نسخة أولية: لا تتصل ببيانات الشيفتات أو الرحلات ولا تحفظ سجلًا دائمًا، ولن تنفذ أي إجراء.",
    },
  ]);
  const recognitionRef = useRef<RecognitionModule | null>(null);
  const subscriptionsRef = useRef<Subscription[]>([]);
  const sendLockRef = useRef(false);
  const messageIdRef = useRef(2);

  useEffect(() => {
    const recognition = loadRecognitionModule();
    recognitionRef.current = recognition;
    if (!recognition) {
      setVoiceState("unsupported");
      setVoiceMessage("التعرف الصوتي يحتاج نسخة تطوير Android مخصصة. يمكنك استخدام الكتابة الآن.");
      return () => undefined;
    }

    subscriptionsRef.current = [
      recognition.addListener("start", () => {
        setVoiceState("listening");
        setVoiceMessage("أستمع الآن. تحدث بجملة قصيرة؛ سيتم وضع النص في خانة الكتابة لمراجعته.");
      }),
      recognition.addListener("result", (event) => {
        const transcript = event.results[0]?.transcript?.trim();
        if (transcript) {
          setDraft(transcript);
          if (event.isFinal) {
            setVoiceState("idle");
            setVoiceMessage("تم تحويل الكلام إلى نص على الجهاز. راجع النص ثم اضغط «إرسال» بنفسك.");
          } else {
            setVoiceMessage("جارٍ التعرف على الكلام محليًا…");
          }
        }
      }),
      recognition.addListener("end", () => {
        setVoiceState((current) => voiceStateAfterRecognitionEnd(current));
      }),
      recognition.addListener("error", (event) => {
        const message = speechErrorMessage(event.error);
        setVoiceState(voiceStateAfterRecognitionError(event.error));
        setVoiceMessage(message);
      }),
    ];

    return () => {
      subscriptionsRef.current.forEach((subscription) => subscription.remove());
      subscriptionsRef.current = [];
      try {
        recognition.stop();
      } catch {
        // Native teardown can race with Android lifecycle changes; no transcript is logged.
      }
      void Speech.stop();
    };
  }, []);

  const appendMessage = useCallback((role: Message["role"], text: string) => {
    const id = messageIdRef.current++;
    setMessages((current) => [...current, { id, role, text }]);
    return id;
  }, []);

  const sendText = useCallback(
    (value: string) => {
      const text = value.trim();
      if (!text || sendLockRef.current || isProcessing || voiceState === "listening") return;

      sendLockRef.current = true;
      setIsProcessing(true);
      appendMessage("captain", text);
      setVoiceState("processing");
      setVoiceMessage("يعالج التطبيق النص محليًا لإعداد رد توضيحي فقط؛ لا يتم الاتصال بخادم.");

      try {
        const reply = safeAssistantReply(text);
        appendMessage("assistant", reply);
        setDraft("");
        setVoiceState("idle");
        setVoiceMessage("الرد إرشادي ومحلي. لا توجد بيانات تشغيلية متصلة.");
      } catch {
        setVoiceState("error");
        setVoiceMessage("تعذر تجهيز الرد. بقي نصك في هذه الجلسة؛ حاول مرة أخرى.");
      } finally {
        setIsProcessing(false);
        sendLockRef.current = false;
      }
    },
    [appendMessage, isProcessing, voiceState],
  );

  const startOrStopListening = useCallback(async () => {
    const recognition = recognitionRef.current;
    if (voiceState === "listening") {
      try {
        recognition?.stop();
        setVoiceState("processing");
        setVoiceMessage("جارٍ إنهاء الاستماع. راجع النص قبل إرساله.");
      } catch {
        setVoiceState("error");
        setVoiceMessage("تعذر إيقاف الاستماع. يمكنك متابعة الكتابة.");
      }
      return;
    }

    if (voiceState === "checking" || voiceState === "processing" || isProcessing) return;
    if (!recognition) {
      setVoiceState("unsupported");
      setVoiceMessage("التعرف الصوتي غير متاح في هذه النسخة. استخدم الكتابة.");
      return;
    }

    setVoiceState("checking");
    setVoiceMessage("يفحص التطبيق دعم التعرف العربي المحلي قبل طلب الإذن…");
    try {
      if (!recognition.isRecognitionAvailable() || !recognition.supportsOnDeviceRecognition()) {
        setVoiceState("unsupported");
        setVoiceMessage("التعرف المحلي غير متاح على هذا الجهاز. لم نستخدم خدمة صوتية بديلة؛ اكتب سؤالك.");
        return;
      }

      const service = recognition.getDefaultRecognitionService().packageName;
      if (!service) {
        setVoiceState("unsupported");
        setVoiceMessage("لا توجد خدمة تعرف محلية على الجهاز. يمكنك المتابعة بالكتابة.");
        return;
      }

      const locales = await recognition.getSupportedLocales({
        androidRecognitionServicePackage: service,
      });
      if (!hasInstalledEgyptianArabic(locales.installedLocales)) {
        setVoiceState("unsupported");
        setVoiceMessage("حزمة العربية المصرية المحلية غير مثبتة أو غير متاحة. لم نرسل الصوت لخدمة أخرى؛ استخدم الكتابة.");
        return;
      }

      const permission = await recognition.requestPermissionsAsync();
      if (!permission.granted) {
        setVoiceState("permission-denied");
        setVoiceMessage("لم تمنح إذن الميكروفون. لا مشكلة؛ يمكنك إدخال سؤالك بالكتابة.");
        return;
      }

      setVoiceState("listening");
      setVoiceMessage("أستمع لجملة واحدة باللغة العربية المصرية. راجع النص قبل الإرسال.");
      recognition.start({
        lang: "ar-EG",
        interimResults: true,
        continuous: false,
        maxAlternatives: 1,
        requiresOnDeviceRecognition: true,
        recordingOptions: { persist: false },
      });
    } catch {
      setVoiceState("error");
      setVoiceMessage("لم يبدأ التعرف المحلي أو تعذر إكماله. لم يُحفظ تسجيل؛ يمكنك استخدام الكتابة.");
    }
  }, [isProcessing, voiceState]);

  const speakMessage = useCallback((message: Message) => {
    recognitionRef.current?.stop();
    void Speech.stop();
    setSpeakingId(message.id);
    setVoiceState("speaking");
    setVoiceMessage("يُقرأ الرد عبر محرك تحويل النص إلى كلام المتاح على الجهاز.");
    try {
      Speech.speak(message.text, {
        language: "ar-EG",
        rate: 0.92,
        onDone: () => {
          setSpeakingId(null);
          setVoiceState("idle");
        },
        onStopped: () => {
          setSpeakingId(null);
          setVoiceState("idle");
        },
        onError: () => {
          setSpeakingId(null);
          setVoiceState("error");
          setVoiceMessage("تعذر تشغيل الصوت العربي. تحقق من محرك النطق أو اقرأ الرد على الشاشة.");
        },
      });
    } catch {
      setSpeakingId(null);
      setVoiceState("error");
      setVoiceMessage("تعذر تشغيل النطق على هذا الجهاز. اقرأ الرد على الشاشة.");
    }
  }, []);

  const stopSpeaking = useCallback(() => {
    void Speech.stop();
    setSpeakingId(null);
    setVoiceState("idle");
    setVoiceMessage("تم إيقاف النطق.");
  }, []);

  const listening = voiceState === "listening";
  const busy = isProcessing || voiceState === "checking" || voiceState === "processing";

  return (
    <SafeAreaView style={styles.safeArea} edges={["top", "bottom", "left", "right"]}>
      <StatusBar barStyle="light-content" />
      <KeyboardAvoidingView
        style={styles.screen}
        behavior={Platform.OS === "ios" ? "padding" : undefined}
        keyboardVerticalOffset={8}
      >
        <View style={styles.header}>
          <View style={styles.brandRow}>
            <View style={styles.brandMark} accessible accessibilityLabel="Fleet Commander">
              <Text style={styles.brandMarkText}>FC</Text>
            </View>
            <View style={styles.brandCopy}>
              <Text style={styles.appName}>Fleet Commander</Text>
              <Text style={styles.appSubtitle}>مساعد الكابتن الشخصي</Text>
            </View>
          </View>
          <View style={styles.sessionPill}>
            <View style={styles.sessionDot} />
            <Text style={styles.sessionPillText}>جلسة مؤقتة</Text>
          </View>
        </View>

        <ScrollView
          style={styles.scroll}
          contentContainerStyle={styles.scrollContent}
          keyboardShouldPersistTaps="handled"
        >
          <View style={styles.heroCard}>
            <View style={styles.heroTopRow}>
              <View style={styles.statusBadge}>
                <Text style={styles.statusBadgeText}>نسخة أولية آمنة</Text>
              </View>
              <Text style={styles.heroEyebrow}>FLEET INTELLIGENCE</Text>
            </View>
            <Text style={styles.heroTitle}>مساء الخير، يا كابتن</Text>
            <Text style={styles.heroDescription}>
              اسأل كتابةً أو أملِ سؤالك. الردود محلية وإرشادية فقط؛ لا يوجد اتصال ببيانات التشغيل أو نموذج ذكاء اصطناعي.
            </Text>
            <View style={styles.connectionRow}>
              <View style={styles.connectionDot} />
              <Text style={styles.connectionText}>بيانات الأسطول غير متصلة · لا تُحفظ المحادثة</Text>
            </View>
          </View>

          <View style={styles.voiceCard}>
            <View style={styles.voiceTextColumn}>
              <Text style={styles.voiceTitle}>المساعد الصوتي</Text>
              <Text style={styles.voiceSubtitle}>اضغط للتحدث · راجع النص قبل الإرسال</Text>
              <Text style={styles.voiceStatus} accessibilityLiveRegion="polite">
                {voiceMessage}
              </Text>
            </View>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={listening ? "إيقاف الاستماع" : "بدء الإملاء الصوتي"}
              accessibilityHint="التعرف متاح فقط إذا كان الجهاز يدعم العربية المحلية"
              accessibilityState={{ disabled: busy && !listening, busy: voiceState === "checking" }}
              disabled={busy && !listening}
              onPress={() => void startOrStopListening()}
              style={({ pressed }) => [
                styles.micButton,
                listening && styles.micButtonActive,
                pressed && styles.pressed,
                busy && !listening && styles.disabled,
              ]}
            >
              {voiceState === "checking" ? (
                <ActivityIndicator color={COLORS.background} />
              ) : (
                <Text style={styles.micGlyph}>{listening ? "■" : "●"}</Text>
              )}
            </Pressable>
          </View>

          {voiceState === "unsupported" || voiceState === "permission-denied" || voiceState === "error" ? (
            <View style={styles.inlineNotice} accessibilityLiveRegion="polite">
              <Text style={styles.inlineNoticeText}>{voiceMessage}</Text>
            </View>
          ) : null}

          <View style={styles.sectionHeading}>
            <Text style={styles.sectionTitle}>جرّب سؤالًا</Text>
            <Text style={styles.sectionHint}>أمثلة لا تحتاج بيانات حقيقية</Text>
          </View>
          <View style={styles.promptGrid}>
            {QUICK_PROMPTS.map((prompt) => (
              <Pressable
                key={prompt}
                accessibilityRole="button"
                accessibilityLabel={prompt}
                disabled={busy || listening}
                onPress={() => sendText(prompt)}
                style={({ pressed }) => [styles.promptChip, pressed && styles.pressed, (busy || listening) && styles.disabled]}
              >
                <Text style={styles.promptText}>{prompt}</Text>
              </Pressable>
            ))}
          </View>

          <View style={styles.chatHeading}>
            <Text style={styles.sectionTitle}>المحادثة</Text>
            <Text style={styles.localTag}>محلية لهذه الجلسة</Text>
          </View>
          <View style={styles.messageList}>
            {messages.map((message) => {
              const isCaptain = message.role === "captain";
              return (
                <View
                  key={message.id}
                  style={[styles.messageWrap, isCaptain ? styles.captainMessageWrap : styles.assistantMessageWrap]}
                >
                  <View style={[styles.messageBubble, isCaptain ? styles.captainBubble : styles.assistantBubble]}>
                    <Text style={[styles.messageLabel, isCaptain && styles.captainLabel]}>
                      {isCaptain ? "أنت" : "Fleet Commander · إرشاد"}
                    </Text>
                    <Text style={styles.messageText}>{message.text}</Text>
                    {!isCaptain ? (
                      <Pressable
                        accessibilityRole="button"
                        accessibilityLabel={speakingId === message.id ? "إيقاف قراءة الرد" : "استمع إلى الرد"}
                        onPress={() => (speakingId === message.id ? stopSpeaking() : speakMessage(message))}
                        style={styles.readAloudButton}
                      >
                        <Text style={styles.readAloudText}>{speakingId === message.id ? "إيقاف الصوت  ■" : "استمع إلى الرد  ▷"}</Text>
                      </Pressable>
                    ) : null}
                  </View>
                </View>
              );
            })}
          </View>
          <View style={styles.footerNotice}>
            <Text style={styles.footerNoticeText}>
              لا تُدخل بيانات حساسة. لا تُرسل الرسائل إلى خادم. قراءة الرد تمرر نصًا ثابتًا لمحرك Android، وقد يستخدم المحرك اتصالًا خارجيًا؛ اختر صوتًا محليًا أو اترك القراءة.
            </Text>
          </View>
        </ScrollView>

        <View style={styles.composer}>
          <TextInput
            value={draft}
            onChangeText={setDraft}
            placeholder="اكتب سؤالك هنا…"
            placeholderTextColor="#80919A"
            multiline
            maxLength={600}
            editable={!busy && !listening}
            accessibilityLabel="نص السؤال"
            style={styles.input}
            textAlign="right"
            textAlignVertical="center"
            returnKeyType="default"
          />
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="إرسال السؤال"
            accessibilityState={{ disabled: !draft.trim() || busy || listening }}
            disabled={!draft.trim() || busy || listening}
            onPress={() => sendText(draft)}
            style={({ pressed }) => [
              styles.sendButton,
              (!draft.trim() || busy || listening) && styles.disabledSendButton,
              pressed && styles.pressed,
            ]}
          >
            {busy ? <ActivityIndicator color={COLORS.background} size="small" /> : <Text style={styles.sendGlyph}>↑</Text>}
          </Pressable>
        </View>
        <Text style={styles.composerCaption}>الكتابة لا ترسل أي طلب خارجي</Text>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safeArea: { flex: 1, backgroundColor: COLORS.background },
  screen: { flex: 1, backgroundColor: COLORS.background },
  header: {
    minHeight: 66,
    paddingHorizontal: 20,
    paddingVertical: 10,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: COLORS.line,
  },
  brandRow: { flexDirection: "row", alignItems: "center", gap: 10 },
  brandMark: {
    width: 42,
    height: 42,
    borderRadius: 14,
    alignItems: "center",
    justifyContent: "center",
    backgroundColor: COLORS.goldSoft,
    borderWidth: 1,
    borderColor: "#705A36",
  },
  brandMarkText: { color: COLORS.gold, fontSize: 14, fontWeight: "900", letterSpacing: 1 },
  brandCopy: { alignItems: "flex-start" },
  appName: { color: COLORS.text, fontSize: 15, fontWeight: "800", letterSpacing: 0.2 },
  appSubtitle: { color: COLORS.muted, fontSize: 12, marginTop: 3, writingDirection: "rtl" },
  sessionPill: {
    flexDirection: "row",
    alignItems: "center",
    gap: 7,
    paddingHorizontal: 10,
    paddingVertical: 7,
    borderRadius: 20,
    borderWidth: 1,
    borderColor: COLORS.line,
    backgroundColor: COLORS.surface,
  },
  sessionDot: { width: 7, height: 7, borderRadius: 4, backgroundColor: COLORS.gold },
  sessionPillText: { color: COLORS.muted, fontSize: 11, writingDirection: "rtl" },
  scroll: { flex: 1 },
  scrollContent: { padding: 18, paddingBottom: 24, gap: 16 },
  heroCard: {
    borderRadius: 24,
    padding: 20,
    gap: 12,
    backgroundColor: COLORS.surface,
    borderWidth: 1,
    borderColor: COLORS.line,
  },
  heroTopRow: { flexDirection: "row", alignItems: "center", justifyContent: "space-between" },
  statusBadge: { paddingHorizontal: 9, paddingVertical: 5, borderRadius: 12, backgroundColor: COLORS.goldSoft },
  statusBadgeText: { color: COLORS.gold, fontSize: 10, fontWeight: "700", writingDirection: "rtl" },
  heroEyebrow: { color: "#82939A", fontSize: 9, fontWeight: "700", letterSpacing: 1.5 },
  heroTitle: { color: COLORS.text, fontSize: 25, fontWeight: "900", textAlign: "right", writingDirection: "rtl" },
  heroDescription: { color: COLORS.muted, fontSize: 13, lineHeight: 21, textAlign: "right", writingDirection: "rtl" },
  connectionRow: { flexDirection: "row", alignItems: "center", gap: 8, marginTop: 2 },
  connectionDot: { width: 7, height: 7, borderRadius: 4, backgroundColor: COLORS.danger },
  connectionText: { color: "#D7B5AE", fontSize: 11, writingDirection: "rtl" },
  voiceCard: {
    flexDirection: "row",
    alignItems: "center",
    gap: 14,
    padding: 16,
    borderRadius: 20,
    backgroundColor: COLORS.surfaceRaised,
    borderWidth: 1,
    borderColor: COLORS.line,
  },
  voiceTextColumn: { flex: 1, gap: 4, alignItems: "flex-start" },
  voiceTitle: { color: COLORS.text, fontSize: 16, fontWeight: "800", textAlign: "right", writingDirection: "rtl" },
  voiceSubtitle: { color: COLORS.gold, fontSize: 11, textAlign: "right", writingDirection: "rtl" },
  voiceStatus: { color: COLORS.muted, fontSize: 11, lineHeight: 16, textAlign: "right", writingDirection: "rtl", marginTop: 3 },
  micButton: {
    width: 56,
    height: 56,
    borderRadius: 20,
    backgroundColor: COLORS.gold,
    alignItems: "center",
    justifyContent: "center",
    shadowColor: COLORS.gold,
    shadowOpacity: 0.17,
    shadowRadius: 12,
    elevation: 2,
  },
  micButtonActive: { backgroundColor: COLORS.danger },
  micGlyph: { color: COLORS.background, fontSize: 24, fontWeight: "900" },
  inlineNotice: { paddingHorizontal: 13, paddingVertical: 11, borderRadius: 14, backgroundColor: "#2B2020", borderWidth: 1, borderColor: "#583735" },
  inlineNoticeText: { color: "#F1C3BD", fontSize: 12, lineHeight: 18, textAlign: "right", writingDirection: "rtl" },
  sectionHeading: { flexDirection: "row", justifyContent: "space-between", alignItems: "baseline", marginTop: 2 },
  sectionTitle: { color: COLORS.text, fontSize: 15, fontWeight: "800", textAlign: "right", writingDirection: "rtl" },
  sectionHint: { color: COLORS.muted, fontSize: 10, textAlign: "right", writingDirection: "rtl" },
  promptGrid: { flexDirection: "row", flexWrap: "wrap", gap: 8 },
  promptChip: { minHeight: 42, justifyContent: "center", paddingHorizontal: 13, paddingVertical: 9, borderRadius: 14, backgroundColor: COLORS.surface, borderWidth: 1, borderColor: COLORS.line },
  promptText: { color: "#D6E0E2", fontSize: 12, textAlign: "right", writingDirection: "rtl" },
  chatHeading: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", marginTop: 2 },
  localTag: { color: COLORS.green, fontSize: 10, writingDirection: "rtl" },
  messageList: { gap: 10 },
  messageWrap: { width: "100%" },
  captainMessageWrap: { alignItems: "flex-end" },
  assistantMessageWrap: { alignItems: "flex-start" },
  messageBubble: { maxWidth: "88%", borderRadius: 18, paddingHorizontal: 14, paddingVertical: 12, gap: 7 },
  captainBubble: { backgroundColor: COLORS.goldSoft, borderBottomRightRadius: 5, borderWidth: 1, borderColor: "#655235" },
  assistantBubble: { backgroundColor: COLORS.surface, borderBottomLeftRadius: 5, borderWidth: 1, borderColor: COLORS.line },
  messageLabel: { color: COLORS.gold, fontSize: 10, fontWeight: "700", textAlign: "right", writingDirection: "rtl" },
  captainLabel: { color: "#F2D69D" },
  messageText: { color: COLORS.text, fontSize: 13, lineHeight: 21, textAlign: "right", writingDirection: "rtl" },
  readAloudButton: { minHeight: 34, alignSelf: "flex-start", justifyContent: "center", paddingHorizontal: 5, marginTop: 2 },
  readAloudText: { color: COLORS.gold, fontSize: 11, fontWeight: "700", writingDirection: "rtl" },
  footerNotice: { padding: 12, borderRadius: 14, backgroundColor: "#111C21" },
  footerNoticeText: { color: "#98A8AE", fontSize: 10, lineHeight: 16, textAlign: "right", writingDirection: "rtl" },
  composer: { flexDirection: "row", alignItems: "flex-end", gap: 10, paddingHorizontal: 16, paddingTop: 10 },
  input: { flex: 1, minHeight: 50, maxHeight: 112, paddingHorizontal: 15, paddingVertical: 12, borderRadius: 17, borderWidth: 1, borderColor: COLORS.line, backgroundColor: COLORS.surface, color: COLORS.text, fontSize: 14, writingDirection: "rtl" },
  sendButton: { width: 50, height: 50, borderRadius: 17, alignItems: "center", justifyContent: "center", backgroundColor: COLORS.gold },
  sendGlyph: { color: COLORS.background, fontSize: 27, fontWeight: "900", lineHeight: 30 },
  disabledSendButton: { backgroundColor: "#59636A" },
  composerCaption: { color: "#829198", fontSize: 10, textAlign: "right", writingDirection: "rtl", paddingHorizontal: 22, paddingTop: 6, paddingBottom: 8 },
  pressed: { opacity: 0.76, transform: [{ scale: 0.98 }] },
  disabled: { opacity: 0.55 },
});
