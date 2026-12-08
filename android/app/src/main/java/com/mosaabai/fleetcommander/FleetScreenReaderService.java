package com.mosaabai.fleetcommander;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.speech.tts.TextToSpeech;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FleetScreenReaderService extends AccessibilityService {
    private static final String PREFS = "fleet_commander_capture";
    private static volatile String latestText = "";
    private TextToSpeech textToSpeech;
    private volatile boolean ttsReady = false;
    private String lastOfferFingerprint = "";
    private long lastSpokenAt = 0L;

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
            Pattern.compile("([0-9]+(?:[.,][0-9]+)?)\\s*(?:دقيقة|دقايق|min|mins|minutes)", Pattern.CASE_INSENSITIVE), text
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
        ttsReady = false;
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
        super.onDestroy();
    }
}
