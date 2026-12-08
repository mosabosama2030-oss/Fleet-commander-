package com.mosaabai.fleetcommander;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.speech.tts.TextToSpeech;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FleetScreenReaderService extends AccessibilityService {
    private static final String PREFS = "fleet_commander_capture";
    private static volatile String latestText = "";
    private TextToSpeech textToSpeech;
    private volatile boolean ttsReady = false;
    private String lastOfferFingerprint = "";
    private long lastSpokenAt = 0L;
    private long lastAiReviewAt = 0L;
    private String lastAiFingerprint = "";
    private final ExecutorService aiExecutor = Executors.newSingleThreadExecutor();

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        textToSpeech = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS || textToSpeech == null) return;
            int language = textToSpeech.setLanguage(new Locale("ar", "EG"));
            if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                language = textToSpeech.setLanguage(new Locale("ar"));
            }
            ttsReady = language != TextToSpeech.LANG_MISSING_DATA
                && language != TextToSpeech.LANG_NOT_SUPPORTED;
            if (ttsReady && latestText.length() >= 8 && prefs().getBoolean("capture_enabled", false)) {
                analyzeAndSpeak(latestText, prefs());
            }
        });
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String packageName = event.getPackageName().toString();
        if (packageName.isEmpty()) return;

        if (!getPackageName().equals(packageName)
            && !packageName.startsWith("com.android.")
            && !packageName.startsWith("com.google.android.inputmethod")) {
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                prefs().edit().putString("last_seen_package", packageName).apply();
            }
        }

        SharedPreferences preferences = prefs();
        String selected = preferences.getString("selected_package", "");
        boolean captureEnabled = preferences.getBoolean("capture_enabled", false);
        if (!captureEnabled || selected.isEmpty() || !selected.equals(packageName)) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;

        AccessibilityNodeInfo root;
        try {
            root = getRootInActiveWindow();
        } catch (Exception error) {
            return;
        }
        if (root == null) return;

        StringBuilder output = new StringBuilder();
        Set<String> seen = new HashSet<>();
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        int visited = 0;
        while (!queue.isEmpty() && visited < 90 && output.length() < 4800) {
            AccessibilityNodeInfo node = queue.removeFirst();
            visited++;
            try {
                if (node.isVisibleToUser() && !node.isPassword() && !node.isEditable()) {
                    appendUnique(output, seen, node.getText());
                    appendUnique(output, seen, node.getContentDescription());
                }
                for (int i = 0; i < node.getChildCount() && visited + queue.size() < 90; i++) {
                    AccessibilityNodeInfo child = node.getChild(i);
                    if (child != null) queue.addLast(child);
                }
            } catch (Exception ignored) {
                // A view can disappear while an accessibility event is being processed.
            }
        }

        String snapshot = output.toString().trim();
        if (snapshot.length() >= 8 && !snapshot.equals(latestText)) {
            latestText = snapshot.substring(0, Math.min(snapshot.length(), 4800));
            analyzeAndSpeak(snapshot, preferences);
        }
    }

    private void appendUnique(StringBuilder output, Set<String> seen, CharSequence raw) {
        if (raw == null) return;
        String text = raw.toString().trim().replaceAll("\\s+", " ");
        if (text.isEmpty() || text.length() < 2 || !seen.add(text)) return;
        if (output.length() > 0) output.append(" · ");
        output.append(text);
    }

    private String normalizeDigits(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '٠' && c <= '٩') result.append((char) ('0' + (c - '٠')));
            else if (c >= '۰' && c <= '۹') result.append((char) ('0' + (c - '۰')));
            else if (c == '٫') result.append('.');
            else if (c == '٬') result.append(',');
            else result.append(c);
        }
        return result.toString();
    }

    private List<Double> findNumbers(Pattern pattern, String text) {
        List<Double> values = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            String raw = matcher.group(1);
            try {
                values.add(Double.parseDouble(raw.replace(",", "")));
            } catch (NumberFormatException ignored) {
                // Ignore a number that cannot be parsed safely.
            }
        }
        return values;
    }

    private Double findFare(String text) {
        Pattern pattern = Pattern.compile(
            "(?:جنيه(?:اً)?|ج\\.م|EGP|LE)\\s*([0-9]+(?:[.,][0-9]+)?)|([0-9]+(?:[.,][0-9]+)?)\\s*(?:جنيه|ج\\.م|EGP|LE)",
            Pattern.CASE_INSENSITIVE
        );
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) return null;
        String raw = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
        try {
            return Double.parseDouble(raw.replace(",", ""));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Double setting(SharedPreferences preferences, String key) {
        String raw = preferences.getString(key, null);
        if (raw == null || raw.isEmpty()) return null;
        try {
            double number = Double.parseDouble(raw);
            return Double.isFinite(number) ? number : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private void analyzeAndSpeak(String rawSnapshot, SharedPreferences preferences) {
        if (!preferences.getBoolean("voice_enabled", true)) return;
        String text = normalizeDigits(rawSnapshot);
        Double fare = findFare(text);
        List<Double> distances = findNumbers(
            Pattern.compile("([0-9]+(?:[.,][0-9]+)?)\\s*(?:كم|كلم|كيلومتر(?:ات)?|km)", Pattern.CASE_INSENSITIVE), text
        );
        List<Double> durations = findNumbers(
            Pattern.compile("([0-9]+(?:[.,][0-9]+)?)\\s*(?:دقيقة|دقائق|دقايق|min|mins|minutes)", Pattern.CASE_INSENSITIVE), text
        );
        if (fare == null || distances.size() != 2 || durations.size() != 2) return;

        Double kmPerLiter = setting(preferences, "km_per_liter");
        Double fuelPrice = setting(preferences, "fuel_price_egp");
        Double commission = setting(preferences, "commission_percent");
        Double wearPerKm = setting(preferences, "wear_cost_km_egp");
        Double targetHourly = setting(preferences, "target_hourly_net_egp");
        if (kmPerLiter == null || kmPerLiter <= 0 || fuelPrice == null || fuelPrice <= 0
            || commission == null || commission < 0 || commission > 100
            || targetHourly == null || targetHourly <= 0) return;

        double pickupKm = distances.size() >= 2 ? distances.get(0) : 0;
        double tripKm = distances.size() >= 2 ? distances.get(1) : distances.get(0);
        double pickupMinutes = durations.size() >= 2 ? durations.get(0) : 0;
        double tripMinutes = durations.size() >= 2 ? durations.get(1) : durations.get(0);
        double wear = wearPerKm == null ? 0 : wearPerKm;
        double totalKm = pickupKm + tripKm;
        double totalMinutes = pickupMinutes + tripMinutes;
        if (fare <= 0 || totalKm <= 0 || totalMinutes <= 0 || wear < 0) return;

        double fuelCost = (totalKm / kmPerLiter) * fuelPrice;
        double commissionCost = fare * commission / 100.0;
        double wearCost = totalKm * wear;
        double net = fare - commissionCost - fuelCost - wearCost;
        double hourly = (net / totalMinutes) * 60.0;
        String decision = net > 0 && hourly >= targetHourly ? "accept"
            : (net > 0 && hourly >= targetHourly * 0.8 ? "wait" : "skip");

        if (!ttsReady || textToSpeech == null) return;
        String fingerprint = String.format(Locale.US, "%.2f|%.2f|%.2f|%.2f|%.2f",
            fare, pickupKm, tripKm, pickupMinutes, tripMinutes);
        long now = System.currentTimeMillis();
        if (fingerprint.equals(lastOfferFingerprint) && now - lastSpokenAt < 45000L) return;
        lastOfferFingerprint = fingerprint;
        lastSpokenAt = now;

        String message;
        if ("accept".equals(decision)) {
            message = "العرض ده مناسب لهدفك يا كابتن. صافي تقريبي "
                + Math.round(net) + " جنيه، ومعدل الصافي " + Math.round(hourly)
                + " جنيه في الساعة. راجع الزحمة والرجوع الفاضي قبل ما تقرر.";
        } else if ("wait".equals(decision)) {
            message = "استنى شوية يا كابتن. صافي الرحلة حوالي " + Math.round(net)
                + " جنيه، ومعدلها " + Math.round(hourly)
                + " في الساعة، أقل من هدفك. شوف لو فيه عرض أحسن.";
        } else {
            message = "سيب العرض ده يا كابتن. صافي الرحلة حوالي " + Math.round(net)
                + " جنيه، ومعدل الصافي " + Math.round(hourly)
                + " في الساعة. مش محقق هدفك.";
        }
        textToSpeech.speak(message, TextToSpeech.QUEUE_FLUSH, null, "fc-offer-" + now);
        requestBackgroundAiReview(
            fingerprint, fare, pickupKm, tripKm, pickupMinutes, tripMinutes,
            fuelCost, commissionCost, wearCost, net, hourly, targetHourly, decision
        );
    }

    private String readOpenRouterKey() {
        try {
            String encoded = getSharedPreferences("fleet_commander_vault", MODE_PRIVATE)
                .getString("secret_openrouter", "");
            if (encoded == null || encoded.isEmpty()) return null;

            byte[] packed = Base64.decode(encoded, Base64.NO_WRAP);
            ByteBuffer buffer = ByteBuffer.wrap(packed);
            byte[] iv = new byte[12];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);

            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            Key key = keyStore.getKey("fleet_commander_api_vault_v1", null);
            if (!(key instanceof SecretKey)) return null;

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, (SecretKey) key, new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean reserveDailyAiReview() {
        SharedPreferences preferences = prefs();
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String savedDay = preferences.getString("ai_review_day", "");
        int count = preferences.getInt("ai_review_count", 0);
        if (!today.equals(savedDay)) {
            preferences.edit()
                .putString("ai_review_day", today)
                .putInt("ai_review_count", 0)
                .apply();
            count = 0;
        }
        if (count >= 12) return false;
        preferences.edit().putInt("ai_review_count", count + 1).apply();
        return true;
    }

    private void requestBackgroundAiReview(
        String fingerprint, double fare, double pickupKm, double tripKm,
        double pickupMinutes, double tripMinutes, double fuelCost,
        double commissionCost, double wearCost, double net, double hourly,
        double targetHourly, String decision
    ) {
        long now = System.currentTimeMillis();
        if (fingerprint.equals(lastAiFingerprint) && now - lastAiReviewAt < 90000L) return;
        String apiKey = readOpenRouterKey();
        if (apiKey == null || apiKey.isEmpty()) return;
        if (!reserveDailyAiReview()) return;
        lastAiFingerprint = fingerprint;
        lastAiReviewAt = now;

        try {
            aiExecutor.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    JSONObject facts = new JSONObject();
                    facts.put("fare_egp", fare);
                    facts.put("pickup_km", pickupKm);
                    facts.put("trip_km", tripKm);
                    facts.put("pickup_minutes", pickupMinutes);
                    facts.put("trip_minutes", tripMinutes);
                    facts.put("fuel_cost_egp", fuelCost);
                    facts.put("commission_cost_egp", commissionCost);
                    facts.put("wear_cost_egp", wearCost);
                    facts.put("deterministic_net_egp", net);
                    facts.put("deterministic_net_per_hour_egp", hourly);
                    facts.put("target_net_per_hour_egp", targetHourly);
                    facts.put("deterministic_decision", decision);

                    JSONObject system = new JSONObject();
                    system.put("role", "system");
                    system.put("content",
                        "أنت دلتا، مساعد تشغيل سائق في القاهرة. اكتب جملة واحدة قصيرة بالعامية المصرية. " +
                        "راجع المخاطر التشغيلية التي لا تظهر في الحساب مثل الزحام والرسوم والرجوع بدون راكب. " +
                        "لا تغيّر الأرقام أو القرار الحتمي، ولا تصدر قرار قبول أو رفض جديد. " +
                        "لا تخترع معلومة عن الطريق أو الوجهة. لو لا يوجد استنتاج إضافي مفيد، قل: راجع الزحمة والرجوع الفاضي."
                    );
                    JSONObject user = new JSONObject();
                    user.put("role", "user");
                    user.put("content", "مراجعة سياق عرض بالأرقام فقط: " + facts.toString());

                    JSONArray messages = new JSONArray();
                    messages.put(system);
                    messages.put(user);

                    JSONObject request = new JSONObject();
                    request.put("model", "openrouter/free");
                    request.put("messages", messages);
                    request.put("max_tokens", 96);

                    connection = (HttpURLConnection) new URL("https://openrouter.ai/api/v1/chat/completions").openConnection();
                    connection.setRequestMethod("POST");
                    connection.setConnectTimeout(7000);
                    connection.setReadTimeout(9000);
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Authorization", "Bearer " + apiKey);
                    connection.setRequestProperty("Content-Type", "application/json");
                    connection.setRequestProperty("X-Title", "Fleet Commander DELTA");

                    byte[] body = request.toString().getBytes(StandardCharsets.UTF_8);
                    connection.setFixedLengthStreamingMode(body.length);
                    try (OutputStream stream = connection.getOutputStream()) {
                        stream.write(body);
                    }
                    if (connection.getResponseCode() < 200 || connection.getResponseCode() >= 300) return;

                    String responseText;
                    try (InputStream input = connection.getInputStream();
                         ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                        byte[] chunk = new byte[2048];
                        int count;
                        while ((count = input.read(chunk)) != -1 && output.size() < 12000) {
                            output.write(chunk, 0, count);
                        }
                        responseText = output.toString(StandardCharsets.UTF_8.name());
                    }

                    JSONObject response = new JSONObject(responseText);
                    JSONArray choices = response.optJSONArray("choices");
                    if (choices == null || choices.length() == 0) return;
                    JSONObject message = choices.getJSONObject(0).optJSONObject("message");
                    if (message == null) return;
                    String advice = message.optString("content", "").trim()
                        .replaceAll("[\\r\\n]+", " ");
                    if (advice.isEmpty()) return;
                    advice = advice.substring(0, Math.min(advice.length(), 220));

                    SharedPreferences current = prefs();
                    if (!current.getBoolean("capture_enabled", false)
                        || !current.getBoolean("voice_enabled", true)
                        || !ttsReady || textToSpeech == null) return;
                    textToSpeech.speak("مراجعة دلتا الذكية: " + advice,
                        TextToSpeech.QUEUE_ADD, null, "fc-ai-review-" + System.currentTimeMillis());
                } catch (Exception ignored) {
                    // Local deterministic decision remains available when network or a free model is unavailable.
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        } catch (Exception ignored) {
            // The shift reader must never fail because an optional model call could not be queued.
        }
    }

    public static synchronized String consumeLatest() {
        String value = latestText;
        latestText = "";
        return value;
    }

    public static synchronized void clearLatest() {
        latestText = "";
    }

    @Override
    public void onInterrupt() {
        clearLatest();
    }

    @Override
    public void onDestroy() {
        clearLatest();
        aiExecutor.shutdownNow();
        ttsReady = false;
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
        super.onDestroy();
    }
}
