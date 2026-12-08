package com.mosaabai.fleetcommander;

import android.util.Base64;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.app.Activity;
import android.speech.RecognizerIntent;
import androidx.activity.result.ActivityResult;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.TextUtils;


import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.ActivityCallback;

import java.nio.ByteBuffer;
import java.security.Key;
import java.security.KeyStore;
import java.util.Locale;
import java.util.ArrayList;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

@CapacitorPlugin(name = "FleetAssistant")
public class FleetAssistantPlugin extends Plugin {
    private static final String PREFS = "fleet_commander_capture";
    private static final String VAULT_PREFS = "fleet_commander_vault";
    private static final String KEY_ALIAS = "fleet_commander_api_vault_v1";
    private static final String SECRET_PREFIX = "secret_";
    private TextToSpeech textToSpeech;
    private boolean ttsReady = false;

    private SharedPreferences capturePrefs() {
        return getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private boolean isAccessibilityEnabled() {
        String enabledServices = Settings.Secure.getString(
            getContext().getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        );
        if (TextUtils.isEmpty(enabledServices)) return false;
        ComponentName target = new ComponentName(getContext(), FleetScreenReaderService.class);
        TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
        splitter.setString(enabledServices);
        while (splitter.hasNext()) {
            ComponentName parsed = ComponentName.unflattenFromString(splitter.next());
            if (target.equals(parsed)) return true;
        }
        return false;
    }

    @PluginMethod
    public void openAccessibilitySettings(PluginCall call) {
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            call.resolve();
        } catch (Exception error) {
            call.reject("تعذر فتح إعدادات إمكانية الوصول.");
        }
    }

    @PluginMethod
    public void getScreenStatus(PluginCall call) {
        SharedPreferences prefs = capturePrefs();
        JSObject result = new JSObject();
        result.put("enabled", isAccessibilityEnabled());
        result.put("lastSeenPackage", prefs.getString("last_seen_package", ""));
        result.put("selectedPackage", prefs.getString("selected_package", ""));
        result.put("captureEnabled", prefs.getBoolean("capture_enabled", false));
        call.resolve(result);
    }

    @PluginMethod
    public void setSelectedPackage(PluginCall call) {
        String requested = call.getString("packageName", "");
        String lastSeen = capturePrefs().getString("last_seen_package", "");
        if (TextUtils.isEmpty(requested) || requested.equals(getContext().getPackageName()) || !requested.equals(lastSeen)) {
            call.reject("اختيار التطبيق غير صالح. افتح تطبيق المشاوير ثم ارجع وحاول تاني.");
            return;
        }
        capturePrefs().edit()
            .putString("selected_package", requested)
            .putBoolean("capture_enabled", false)
            .apply();
        call.resolve();
    }

    @PluginMethod
    public void setCaptureEnabled(PluginCall call) {
        boolean enabled = call.getBoolean("enabled", false);
        SharedPreferences prefs = capturePrefs();
        if (enabled && !isAccessibilityEnabled()) {
            call.reject("فعّل إذن Fleet Commander من إعدادات إمكانية الوصول أولاً.");
            return;
        }
        if (enabled && TextUtils.isEmpty(prefs.getString("selected_package", ""))) {
            call.reject("اعتمد تطبيق المشاوير قبل بدء القراءة.");
            return;
        }
        prefs.edit().putBoolean("capture_enabled", enabled).apply();
        if (!enabled) FleetScreenReaderService.clearLatest();
        call.resolve();
    }

    @PluginMethod
    public void saveOperatingSettings(PluginCall call) {
        SharedPreferences.Editor editor = capturePrefs().edit();
        putSetting(editor, "km_per_liter", call.getDouble("kmPerLiter"));
        putSetting(editor, "fuel_price_egp", call.getDouble("fuelPriceEgp"));
        putSetting(editor, "commission_percent", call.getDouble("commissionPercent"));
        putSetting(editor, "wear_cost_km_egp", call.getDouble("wearCostPerKmEgp"));
        putSetting(editor, "target_hourly_net_egp", call.getDouble("targetHourlyNetEgp"));
        editor.putBoolean("voice_enabled", call.getBoolean("voiceEnabled", true));
        editor.apply();
        call.resolve();
    }

    private void putSetting(SharedPreferences.Editor editor, String key, Double value) {
        if (value != null && Double.isFinite(value)) {
            editor.putString(key, Double.toString(value));
        } else {
            editor.remove(key);
        }
    }

    @PluginMethod
    public void consumeLatestScreenText(PluginCall call) {
        JSObject result = new JSObject();
        result.put("text", FleetScreenReaderService.consumeLatest());
        call.resolve(result);
    }

    private boolean isAllowedSecretKey(String key) {
        return "openrouter".equals(key);
    }

    private SecretKey getOrCreateVaultKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        Key existing = keyStore.getKey(KEY_ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;

        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(
            KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build());
        return generator.generateKey();
    }

    @PluginMethod
    public void saveSecret(PluginCall call) {
        String key = call.getString("key", "");
        String value = call.getString("value", "");
        if (!isAllowedSecretKey(key) || TextUtils.isEmpty(value)) {
            call.reject("مفتاح التخزين أو القيمة غير صالحين.");
            return;
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateVaultKey());
            byte[] encrypted = cipher.doFinal(value.getBytes("UTF-8"));
            ByteBuffer buffer = ByteBuffer.allocate(cipher.getIV().length + encrypted.length);
            buffer.put(cipher.getIV());
            buffer.put(encrypted);
            String encoded = Base64.encodeToString(buffer.array(), Base64.NO_WRAP);
            getContext().getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
                .edit().putString(SECRET_PREFIX + key, encoded).apply();
            call.resolve();
        } catch (Exception error) {
            call.reject("تعذر حفظ المفتاح في المخزن المشفر.");
        }
    }

    @PluginMethod
    public void readSecret(PluginCall call) {
        String key = call.getString("key", "");
        if (!isAllowedSecretKey(key)) {
            call.reject("مفتاح التخزين غير صالح.");
            return;
        }
        try {
            String encoded = getContext().getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
                .getString(SECRET_PREFIX + key, "");
            JSObject result = new JSObject();
            if (TextUtils.isEmpty(encoded)) {
                result.put("value", "");
                call.resolve(result);
                return;
            }
            byte[] packed = Base64.decode(encoded, Base64.NO_WRAP);
            ByteBuffer buffer = ByteBuffer.wrap(packed);
            byte[] iv = new byte[12];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateVaultKey(), new GCMParameterSpec(128, iv));
            String value = new String(cipher.doFinal(encrypted), "UTF-8");
            result.put("value", value);
            call.resolve(result);
        } catch (Exception error) {
            call.reject("تعذر فك تشفير المفتاح المحفوظ.");
        }
    }

    @PluginMethod
    public void deleteSecret(PluginCall call) {
        String key = call.getString("key", "");
        if (!isAllowedSecretKey(key)) {
            call.reject("مفتاح التخزين غير صالح.");
            return;
        }
        getContext().getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
            .edit().remove(SECRET_PREFIX + key).apply();
        call.resolve();
    }

    @PluginMethod
    public void startVoiceRecognition(PluginCall call) {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم بالمصري");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        try {
            startActivityForResult(call, intent, "voiceRecognitionResult");
        } catch (Exception error) {
            call.reject("خدمة التعرف على الكلام مش متاحة على الجهاز.");
        }
    }

    @ActivityCallback
    private void voiceRecognitionResult(PluginCall call, ActivityResult activityResult) {
        if (call == null) return;
        if (activityResult == null || activityResult.getResultCode() != Activity.RESULT_OK) {
            call.reject("تم إلغاء الاستماع أو مفيش كلام واضح.");
            return;
        }
        Intent data = activityResult.getData();
        ArrayList<String> matches = data == null ? null :
            data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (matches == null || matches.isEmpty() || matches.get(0) == null || matches.get(0).trim().isEmpty()) {
            call.reject("ماسمعتش الكلام بوضوح.");
            return;
        }
        JSObject payload = new JSObject();
        payload.put("text", matches.get(0).trim());
        payload.put("language", "ar-EG");
        call.resolve(payload);
    }

    @PluginMethod
    public void speakText(PluginCall call) {
        String text = call.getString("text", "");
        if (TextUtils.isEmpty(text)) {
            call.reject("مفيش كلام يتقري.");
            return;
        }
        if (textToSpeech != null && ttsReady) {
            speakNow(call, text);
            return;
        }
        textToSpeech = new TextToSpeech(getContext(), status -> {
            if (status != TextToSpeech.SUCCESS) {
                call.reject("محرك النطق مش متاح على الجهاز.");
                return;
            }
            int language = textToSpeech.setLanguage(new Locale("ar", "EG"));
            if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                language = textToSpeech.setLanguage(new Locale("ar"));
            }
            if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                call.reject("مفيش صوت عربي مثبت على الجهاز.");
                return;
            }
            ttsReady = true;
            speakNow(call, text);
        });
    }

    private void speakNow(PluginCall call, String text) {
        int status = textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "fc-delta-" + System.currentTimeMillis());
        if (status == TextToSpeech.ERROR) {
            call.reject("محرك الصوت رفض تشغيل الكلام.");
        } else {
            call.resolve();
        }
    }
}
