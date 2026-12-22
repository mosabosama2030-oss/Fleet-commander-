package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.ai.ExternalProviderAccessPolicy
import com.mosaabai.fleetcommander.ai.LlmProvider
import com.mosaabai.fleetcommander.ai.ModelKind
import com.mosaabai.fleetcommander.ai.ModelRecommendation
import com.mosaabai.fleetcommander.ai.ProviderApiClient
import com.mosaabai.fleetcommander.ai.ProviderApiException
import com.mosaabai.fleetcommander.ai.ProviderKeyDiscoveryPolicy
import com.mosaabai.fleetcommander.ai.ProviderCatalog
import com.mosaabai.fleetcommander.ai.ProviderModel
import com.mosaabai.fleetcommander.data.ProviderCredentialsVault
import com.mosaabai.fleetcommander.data.ProviderVaultSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ActiveLlmConfiguration(
    val provider: LlmProvider,
    val modelId: String,
    val modelName: String,
    val apiKey: String,
)

@Composable
fun ProviderSettingsPanel(
    onActiveConfigurationChanged: (ActiveLlmConfiguration?) -> Unit,
    onConfigurationReady: () -> Unit = {},
    credentialsResetToken: Int = 0,
) {
    val context = LocalContext.current
    val vault = remember(context) { ProviderCredentialsVault(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var provider by remember { mutableStateOf(LlmProvider.GROQ) }
    var apiKeyInput by remember { mutableStateOf("") }
    var catalog by remember { mutableStateOf<ProviderCatalog?>(null) }
    var savedKey by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (ExternalProviderAccessPolicy.isApproved) "أدخل المفتاح واحفظه؛ سيكتشف التطبيق كتالوج النماذج تلقائيًا دون إرسال رسالة توليد." else "يمكنك حفظ المفتاح محليًا فقط. اكتشاف النماذج يتطلب اعتماد الاتصال الخارجي أولًا.") }
    var activeModelId by remember { mutableStateOf<String?>(null) }
    var activeProvider by remember { mutableStateOf<LlmProvider?>(null) }

    LaunchedEffect(vault, credentialsResetToken) {
        apiKeyInput = ""
        catalog = null
        savedKey = false
        activeModelId = null
        activeProvider = null
        try {
            val snapshot = withContext(Dispatchers.IO) { vault.load() }
            provider = snapshot.activeProvider ?: if (!snapshot.groqApiKey.isNullOrBlank()) {
                LlmProvider.GROQ
            } else if (!snapshot.geminiApiKey.isNullOrBlank()) {
                LlmProvider.GEMINI
            } else {
                LlmProvider.GROQ
            }
            savedKey = !snapshot.keyFor(provider).isNullOrBlank()
            activeModelId = snapshot.activeModelId
            activeProvider = snapshot.activeProvider
            onActiveConfigurationChanged(snapshot.toActiveConfiguration())
            onConfigurationReady()
            status = when {
                !ExternalProviderAccessPolicy.isApproved && snapshot.activeModelId != null ->
                    "يوجد نموذج محفوظ، لكن تشغيل مزودي LLM الخارجيين متوقف حاليًا؛ سيستخدم القائد المساعد المحلي."
                !ExternalProviderAccessPolicy.isApproved ->
                    "يمكن حفظ مفتاح Groq وGemini مشفرًا محليًا. لا يجري اختبار المفتاح أو جلب الكتالوج قبل اعتماد الاتصال الخارجي."
                snapshot.activeModelId != null ->
                    "النموذج المحفوظ: ${snapshot.activeModelName ?: snapshot.activeModelId}. أعد الاختبار لتحديث الكتالوج."
                else ->
                    "يمكن حفظ مفتاح Groq وGemini كلٌ على حدة. المفاتيح لا تدخل في النسخ الاحتياطية."
            }
        } catch (_: Exception) {
            savedKey = false
            activeModelId = null
            activeProvider = null
            onActiveConfigurationChanged(null)
            onConfigurationReady()
            status = "تعذر فتح خزنة المفاتيح المشفرة. لم نعد ضبطها تلقائيًا."
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("إعداد الذكاء الاصطناعي — Groq / Gemini")
        }
        if (expanded) {
            Dialog(onDismissRequest = { expanded = false }) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 700.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(13.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("إعداد مزود الذكاء", color = Color(0xFFEAF4F7), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        TextButton(onClick = { expanded = false }) { Text("إغلاق") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = !busy,
                            onClick = {
                                provider = LlmProvider.GROQ
                                apiKeyInput = ""
                                catalog = null
                                scope.launch { savedKey = withContext(Dispatchers.IO) { !vault.load().groqApiKey.isNullOrBlank() } }
                                status = if (ExternalProviderAccessPolicy.isApproved) "أدخل مفتاح Groq؛ سيبدأ اكتشاف النماذج بعد الحفظ." else "يمكنك حفظ مفتاح Groq محليًا فقط؛ الاتصال الخارجي متوقف."
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Groq") }
                        Button(
                            enabled = !busy,
                            onClick = {
                                provider = LlmProvider.GEMINI
                                apiKeyInput = ""
                                catalog = null
                                scope.launch { savedKey = withContext(Dispatchers.IO) { !vault.load().geminiApiKey.isNullOrBlank() } }
                                status = if (ExternalProviderAccessPolicy.isApproved) "أدخل مفتاح Gemini؛ سيبدأ اكتشاف النماذج بعد الحفظ." else "يمكنك حفظ مفتاح Gemini محليًا فقط؛ الاتصال الخارجي متوقف."
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Gemini") }
                    }
                    Text(
                        text = if (savedKey) "يوجد مفتاح محفوظ لهذا المزود داخل خزنة Android Keystore." else "لا يوجد مفتاح محفوظ لهذا المزود حتى الآن.",
                        color = if (savedKey) Color(0xFF8FE6C0) else Color(0xFF9CB0BC),
                        fontSize = 10.sp,
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it.take(512) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(if (provider == LlmProvider.GROQ) "Groq API Key" else "Gemini API Key") },
                        placeholder = { Text("الصق المفتاح هنا — لن نعرضه بعد الحفظ") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = !busy,
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                busy = true
                                var keyPersisted = false
                                try {
                                    val typedKey = apiKeyInput.trim()
                                    val existingKey = withContext(Dispatchers.IO) {
                                        vault.load().keyFor(provider)
                                    }.orEmpty()
                                    val key = typedKey.ifBlank { existingKey }
                                    val decision = ProviderKeyDiscoveryPolicy.decide(
                                        apiKey = key,
                                        externalAccessApproved = ExternalProviderAccessPolicy.isApproved,
                                    )

                                    when (decision) {
                                        ProviderKeyDiscoveryPolicy.Decision.INVALID_KEY -> {
                                            status = "أدخل مفتاح المزود قبل الحفظ أو الاكتشاف."
                                        }

                                        ProviderKeyDiscoveryPolicy.Decision.SAVE_LOCALLY_ONLY -> {
                                            if (typedKey.isNotEmpty()) {
                                                withContext(Dispatchers.IO) {
                                                    vault.saveApiKey(provider, typedKey)
                                                }
                                            }
                                            val updatedVault = withContext(Dispatchers.IO) { vault.load() }
                                            keyPersisted = !updatedVault.keyFor(provider).isNullOrBlank()
                                            savedKey = keyPersisted
                                            apiKeyInput = ""
                                            catalog = null
                                            activeModelId = updatedVault.activeModelId
                                            activeProvider = updatedVault.activeProvider
                                            onActiveConfigurationChanged(updatedVault.toActiveConfiguration())
                                            status = if (typedKey.isNotEmpty()) {
                                                "تم حفظ المفتاح مشفرًا على هذا الهاتف فقط. لم يُرسل إلى المزود؛ سيبدأ اكتشاف النماذج تلقائيًا بعد اعتماد الاتصال الخارجي."
                                            } else {
                                                "المفتاح محفوظ محليًا. لم يُرسل إلى المزود لأن بوابة الاتصال الخارجي ما زالت مغلقة."
                                            }
                                        }

                                        ProviderKeyDiscoveryPolicy.Decision.SAVE_THEN_DISCOVER -> {
                                            // Persist first: a catalog error must never discard a newly entered key.
                                            if (typedKey.isNotEmpty()) {
                                                withContext(Dispatchers.IO) {
                                                    vault.saveApiKey(provider, typedKey)
                                                }
                                            }
                                            val updatedVault = withContext(Dispatchers.IO) { vault.load() }
                                            keyPersisted = !updatedVault.keyFor(provider).isNullOrBlank()
                                            savedKey = keyPersisted
                                            apiKeyInput = ""
                                            catalog = null
                                            activeModelId = updatedVault.activeModelId
                                            activeProvider = updatedVault.activeProvider
                                            onActiveConfigurationChanged(updatedVault.toActiveConfiguration())

                                            status = "تم حفظ المفتاح. يجري الآن جلب كتالوج النماذج من ${provider.displayName}…"
                                            val found = withContext(Dispatchers.IO) {
                                                ProviderApiClient.listModels(provider, key)
                                            }
                                            catalog = found
                                            val chatCount = ModelRecommendation.rank(found.models).size
                                            status = when {
                                                found.models.isEmpty() ->
                                                    "اكتمل الاتصال، لكن المزود لم يُرجع نماذج متاحة لهذا المفتاح."
                                                else ->
                                                    "اكتمل الاكتشاف: ${found.totalListed} نموذجًا، منها ${chatCount} مرشحًا للمحادثة. يلزم اختبار النموذج المختار قبل اعتماده."
                                            }
                                        }
                                    }
                                } catch (error: ProviderApiException) {
                                    status = if (keyPersisted) {
                                        "المفتاح محفوظ محليًا، لكن تعذر اكتشاف النماذج: ${error.message ?: "خطأ من المزود"}"
                                    } else {
                                        error.message ?: "فشل اكتشاف النماذج."
                                    }
                                } catch (error: Exception) {
                                    status = if (keyPersisted) {
                                        "المفتاح محفوظ محليًا، لكن تعذر اكتشاف النماذج: ${error.message ?: "خطأ غير متوقع"}"
                                    } else {
                                        error.message ?: "تعذر حفظ المفتاح أو اكتشاف النماذج."
                                    }
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy && (apiKeyInput.isNotBlank() || savedKey),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            when {
                                busy -> "جارٍ الحفظ/اكتشاف النماذج…"
                                !ExternalProviderAccessPolicy.isApproved -> "احفظ المفتاح محليًا فقط"
                                apiKeyInput.isNotBlank() -> "احفظ المفتاح واكتشف النماذج تلقائيًا"
                                else -> "حدّث كتالوج النماذج للمفتاح المحفوظ"
                            },
                            fontSize = 10.sp,
                        )
                    }
                    Text(
                        if (ExternalProviderAccessPolicy.isApproved) {
                            "بعد الحفظ يجلب التطبيق بيانات الكتالوج تلقائيًا دون إرسال رسالة إلى النموذج. ظهور النموذج في الكتالوج يجعله مرشحًا فقط؛ لا يُعتمد إلا بعد اختبار مصغّر تختاره أنت وقد يستهلك من الحصة."
                        } else {
                            "المفتاح يُحفظ مشفرًا داخل Android Keystore فقط. لا يتم إرساله ولا يجري اكتشاف النماذج أو اختبارها أو إرسال محادثة حتى توثيق المعالجة داخل مصر وضمان التكلفة الصفرية وموافقة Human Director."
                        },
                        color = Color(0xFFFFD38A),
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                    catalog?.let { result ->
                        val chatModels = ModelRecommendation.rank(result.models)
                        val recommended = chatModels.firstOrNull()
                        Text(
                            "نماذج الكتالوج: ${result.totalListed} — مرشحو المحادثة (بحاجة لاختبار): ${chatModels.size} — خارج الدردشة: ${result.excludedFromChat}",
                            color = Color(0xFFEAF4F7),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                        recommended?.let {
                            RecommendationCard(
                                model = it,
                                isActive = activeProvider == provider && activeModelId == it.id,
                                busy = busy,
                                onTestAndSelect = { testAndSelect(it, provider, vault, scope, { busy = it }, { status = it }, { activeModelId = it }, { activeProvider = it }, onActiveConfigurationChanged) },
                            )
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            result.models.forEach { model ->
                                ModelRow(
                                    model = model,
                                    recommended = model.id == recommended?.id,
                                    active = activeProvider == provider && activeModelId == model.id,
                                    busy = busy,
                                    onTestAndSelect = {
                                        testAndSelect(model, provider, vault, scope, { busy = it }, { status = it }, { activeModelId = it }, { activeProvider = it }, onActiveConfigurationChanged)
                                    },
                                )
                            }
                        }
                    }
                    Text(
                        status,
                        color = if (status.startsWith("نجح") || status.startsWith("المفتاح صحيح")) Color(0xFF8FE6C0) else Color(0xFFB7C8D1),
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { vault.removeApiKey(provider) }
                                        val updatedVault = withContext(Dispatchers.IO) { vault.load() }
                                        savedKey = false
                                        catalog = null
                                        apiKeyInput = ""
                                        activeModelId = updatedVault.activeModelId
                                        activeProvider = updatedVault.activeProvider
                                        onActiveConfigurationChanged(updatedVault.toActiveConfiguration())
                                        status = "تم حذف مفتاح ${provider.displayName} من هذا الهاتف."
                                    } catch (_: Exception) {
                                        status = "تعذر حذف المفتاح من الخزنة."
                                    }
                                }
                            },
                            enabled = savedKey && !busy,
                        ) {
                            Text("حذف مفتاح هذا المزود", color = Color(0xFFFF9A9A), fontSize = 10.sp)
                        }
                    }
                    Text(
                        if (ExternalProviderAccessPolicy.isApproved) {
                            "تنبيه خصوصية وتكلفة: اتصال المزود الخارجي معتمد وفق سياسة التشغيل الحالية. راجع سياسة المزود والتكلفة ونطاق البيانات قبل كل استخدام."
                        } else {
                            "الحالة الحالية: لا تُرسل المحادثات أو المفاتيح إلى Groq/Gemini. بعد اعتماد الاتصال، سيجري اكتشاف الكتالوج تلقائيًا عند حفظ المفتاح؛ ولا يُرسل أي طلب توليد إلا عند اختبار نموذج تختاره."
                        },
                        color = Color(0xFF9CB0BC),
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                    Text(
                        "تنبيه أمني: التشفير يحمي المفتاح وهو مخزّن، لكنه يُستخدم داخل تطبيق الهاتف ويمكن استخراجه من جهاز مخترق. Google لا توصي بتعريض مفاتيح Gemini داخل تطبيقات الهاتف للإنتاج؛ الأكثر أمانًا خادم وسيط خاص. استخدم هذه الوصلة المباشرة على جهاز شخصي موثوق ولا توزّع APK بمفاتيح مستخدمين.",
                        color = Color(0xFFFFD38A),
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendationCard(
    model: ProviderModel,
    isActive: Boolean,
    busy: Boolean,
    onTestAndSelect: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF183847)),
    ) {
        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("الأنسب مبدئيًا لـ Fleet Commander", color = Color(0xFF8FE6C0), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(model.displayName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(model.id, color = Color(0xFFB7C8D1), fontSize = 9.sp)
            ModelMetadata(model)
            ModelRecommendationReasons(model)
            Button(onClick = onTestAndSelect, enabled = !isActive && !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (isActive) "هذا النموذج نشط" else "اختبر النموذج واعتمده")
            }
        }
    }
}

@Composable
private fun ModelRow(
    model: ProviderModel,
    recommended: Boolean,
    active: Boolean,
    busy: Boolean,
    onTestAndSelect: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1B27)),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(model.displayName, color = Color(0xFFEAF4F7), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (recommended) Text("ترشيح", color = Color(0xFF8FE6C0), fontSize = 9.sp)
                if (active) Text("نشط", color = Color(0xFF8FE6C0), fontSize = 9.sp)
            }
            Text(model.id, color = Color(0xFF9CB0BC), fontSize = 9.sp)
            ModelMetadata(model)
            model.description?.takeIf { it.isNotBlank() }?.let {
                Text(it.take(180), color = Color(0xFFB7C8D1), fontSize = 9.sp, lineHeight = 13.sp)
            }
            Button(
                onClick = onTestAndSelect,
                enabled = !active && !busy && model.active && model.catalogChatCompatible,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        active -> "مفعّل"
                        !model.active -> "غير نشط لدى المزود"
                        !model.catalogChatCompatible -> "وظيفة متخصصة — ليست نموذج محادثة"
                        else -> "اختبار هذا النموذج واعتماده"
                    },
                    fontSize = 10.sp,
                )
            }
        }
    }
}

@Composable
private fun ModelMetadata(model: ProviderModel) {
    val capabilities = buildList {
        add(
            when {
                !model.active -> "غير نشط لدى المزود"
                model.provider == LlmProvider.GROQ && model.catalogChatCompatible ->
                    "مرشح دردشة — يحتاج اختبار API"
                else -> model.kind.arabicLabel
            },
        )
        model.contextWindow?.let { add("السياق ${"%,d".format(it)}") }
        model.maxOutputTokens?.let { add("المخرجات ${"%,d".format(it)}") }
        if (model.thinkingSupported == true) add("Thinking")
        if (model.supportedMethods.isNotEmpty()) add(model.supportedMethods.joinToString())
        if (model.provider == LlmProvider.GROQ) add("قدرات إضافية غير معلنة في استجابة الكتالوج")
    }
    Text(capabilities.joinToString("  •  "), color = Color(0xFF42E6D0), fontSize = 9.sp, lineHeight = 14.sp)
}

@Composable
private fun ModelRecommendationReasons(model: ProviderModel) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ModelRecommendation.reasons(model).forEach { reason ->
            Text("• $reason", color = Color(0xFFCFDDE2), fontSize = 9.sp, lineHeight = 13.sp)
        }
        Text(
            "جودة العربية ودعم الصور والأدوات لم تُقَس بعد من بيانات الكتالوج؛ اختبار النموذج هنا يثبت استجابة المحادثة فقط.",
            color = Color(0xFFFFD38A),
            fontSize = 9.sp,
            lineHeight = 13.sp,
        )
    }
}

private fun testAndSelect(
    model: ProviderModel,
    provider: LlmProvider,
    vault: ProviderCredentialsVault,
    scope: kotlinx.coroutines.CoroutineScope,
    onBusy: (Boolean) -> Unit,
    onStatus: (String) -> Unit,
    onActiveModelIdChanged: (String?) -> Unit,
    onActiveProviderChanged: (LlmProvider?) -> Unit,
    onActiveConfigurationChanged: (ActiveLlmConfiguration?) -> Unit,
) {
    scope.launch {
        onBusy(true)
        try {
            require(model.active && model.catalogChatCompatible) { "هذا النموذج لا يعلن توافق المحادثة؛ لم نرسل إليه طلبًا." }
            val apiKey = withContext(Dispatchers.IO) { vault.load().keyFor(provider) }
                ?: throw IllegalStateException("لا يوجد مفتاح محفوظ. اختبر المفتاح أولًا.")
            val response = withContext(Dispatchers.IO) {
                ProviderApiClient.testModel(provider, apiKey, model.id)
            }
            if (response.isBlank()) throw IllegalStateException("لم يرجع النموذج استجابة.")
            withContext(Dispatchers.IO) {
                vault.selectModel(provider, model.id, model.displayName)
            }
            onActiveModelIdChanged(model.id)
            onActiveProviderChanged(provider)
            onActiveConfigurationChanged(
                ActiveLlmConfiguration(provider, model.id, model.displayName, apiKey),
            )
            onStatus("نجح اختبار ${model.displayName} واعتماده كنموذج Fleet Commander النشط.")
        } catch (error: ProviderApiException) {
            onStatus(error.message ?: "فشل اختبار النموذج.")
        } catch (error: Exception) {
            onStatus(error.message ?: "تعذر اختبار النموذج.")
        } finally {
            onBusy(false)
        }
    }
}

internal fun ProviderVaultSnapshot.toActiveConfiguration(): ActiveLlmConfiguration? {
    val provider = activeProvider ?: return null
    val modelId = activeModelId ?: return null
    val modelName = activeModelName ?: modelId
    val apiKey = keyFor(provider) ?: return null
    return ActiveLlmConfiguration(provider, modelId, modelName, apiKey)
}
