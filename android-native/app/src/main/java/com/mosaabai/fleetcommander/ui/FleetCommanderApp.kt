package com.mosaabai.fleetcommander.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.ai.ExternalProviderAccessPolicy
import com.mosaabai.fleetcommander.ai.LlmChatTurn
import com.mosaabai.fleetcommander.ai.ProviderApiClient
import com.mosaabai.fleetcommander.ai.ProviderApiException
import com.mosaabai.fleetcommander.core.assistantOrbModeFor
import com.mosaabai.fleetcommander.core.FleetOperationalContext
import com.mosaabai.fleetcommander.core.AssistantDataSharing
import com.mosaabai.fleetcommander.core.AssistantNumberGuard
import com.mosaabai.fleetcommander.core.AssistantPolicy
import com.mosaabai.fleetcommander.core.AssistantRoute
import com.mosaabai.fleetcommander.core.ChatMessage
import com.mosaabai.fleetcommander.core.FleetAppState
import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.VoiceState
import com.mosaabai.fleetcommander.data.AssistantConsentStore
import com.mosaabai.fleetcommander.data.LocalConversationRepository
import com.mosaabai.fleetcommander.data.ProviderCredentialsVault
import com.mosaabai.fleetcommander.driving.DrivingTelemetryEventBus
import com.mosaabai.fleetcommander.driving.LocationForegroundService
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.voice.OnDeviceVoiceController
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import java.util.UUID

private enum class CommanderDestination(val label: String, val glyph: String) {
    COMMANDER("القائد", "◉"),
    OFFERS("الرحلات", "⇄"),
    DRIVING("القيادة", "⌖"),
    SHIFT("الشيفت", "◷"),
    INTELLIGENCE("الذكاء", "✧"),
}

private val Night = Color(0xFF07121B)
private val Panel = Color(0xFF10212D)
private val Teal = Color(0xFF42E6D0)
private val Violet = Color(0xFF8C7CFF)
private val Muted = Color(0xFF9CB0BC)


@Composable
fun FleetCommanderApp() {
    val context = LocalContext.current
    val repository = remember(context) { LocalConversationRepository(context.applicationContext) }
    val driverOperationsStore = remember(context) { DriverOperationsStore(context.applicationContext) }
    val assistantConsentStore = remember(context) { AssistantConsentStore(context.applicationContext) }
    var shareRideHistory by remember { mutableStateOf(assistantConsentStore.isRideHistorySharingEnabled()) }
    val scope = rememberCoroutineScope()
    var voiceState by remember { mutableStateOf(VoiceState.IDLE) }
    var draft by remember { mutableStateOf("") }
    var lastAssistantReply by remember { mutableStateOf("أنا القائد المحلي. البيانات التشغيلية والذكاء الحي غير متصلين في هذه النسخة.") }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    val shiftSessions = remember { mutableStateListOf<ShiftSession>() }
    var storageReady by remember { mutableStateOf(false) }
    var storageBusy by remember { mutableStateOf(false) }
    var storageStatus by remember { mutableStateOf("جارٍ فتح الذاكرة المحلية المشفرة…") }
    var activeLlmConfiguration by remember { mutableStateOf<ActiveLlmConfiguration?>(null) }
    var llmConfigurationReady by remember { mutableStateOf(true) }
    var providerSettingsResetToken by remember { mutableStateOf(0) }
    var settingsVisible by remember { mutableStateOf(false) }
    var voiceInputEnabled by remember { mutableStateOf(true) }
    var voiceOutputEnabled by remember { mutableStateOf(true) }
    var assistantResponding by remember { mutableStateOf(false) }
    var vehicleProfileRevision by remember { mutableStateOf(0) }
    var localDataResetToken by remember { mutableStateOf(0) }
    var selectedDestination by rememberSaveable { mutableStateOf(CommanderDestination.COMMANDER) }

    val voiceController = remember(context) {
        OnDeviceVoiceController(
            context = context,
            onStateChanged = { voiceState = it },
            onTranscript = { draft = it },
        )
    }
    DisposableEffect(voiceController) {
        onDispose { voiceController.release() }
    }
    val microphonePermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted && voiceInputEnabled) voiceController.startListening()
        else if (!granted) voiceState = VoiceState.PERMISSION_DENIED
    }

    LaunchedEffect(repository) {
        try {
            val stored = withContext(Dispatchers.IO) { repository.loadState() }
            val initial = if (stored.messages.isEmpty()) {
                listOf(
                    ChatMessage(
                        id = UUID.randomUUID().toString(),
                        text = "أنا معاك في تنظيم الشيفت. سجل الشيفت والرحلات وتكاليف السيارة يُحفظ محليًا، لكن عروض الرحلات الحقيقية والطلب الحي لا تزال محدودة بالإشعارات ولا توجد بيانات دخل تلقائية.",
                        fromCaptain = false,
                        createdAtEpochMillis = System.currentTimeMillis(),
                    ),
                )
            } else {
                stored.messages
            }
            if (stored.messages.isEmpty()) {
                withContext(Dispatchers.IO) {
                    repository.saveState(stored.copy(messages = initial))
                }
            }
            messages.clear()
            messages.addAll(initial)
            shiftSessions.clear()
            shiftSessions.addAll(stored.shiftSessions)
            lastAssistantReply = initial.lastOrNull { !it.fromCaptain }?.text
                ?: "لا يوجد رد سابق محفوظ."
            runCatching {
                withContext(Dispatchers.IO) {
                    ProviderCredentialsVault(context.applicationContext).load().toActiveConfiguration()
                }
            }.onSuccess { savedConfiguration ->
                activeLlmConfiguration = savedConfiguration
                llmConfigurationReady = true
            }.onFailure {
                activeLlmConfiguration = null
                llmConfigurationReady = true
            }
            storageReady = true
            storageStatus = "تم تحميل سجل المحادثة المحلي المشفر."
        } catch (_: Exception) {
            storageReady = false
            storageStatus = "تعذر فتح السجل المحلي أو التحقق من سلامته. لم نبدأ سجلًا جديدًا حتى لا نستبدل بياناتك."
        }
    }

    val sendMessage: () -> Unit = {
        val clean = draft.trim()
        if (clean.isNotEmpty() && storageReady && llmConfigurationReady && !storageBusy && !assistantResponding) {
            val previous = messages.toList()
            val configuredLlm = effectiveActiveLlmConfiguration(activeLlmConfiguration, ExternalProviderAccessPolicy.isApproved)
            val routing = AssistantDataSharing.decide(
                prompt = clean,
                liveModelConfigured = configuredLlm != null,
                rideHistorySharingEnabled = assistantConsentStore.isRideHistorySharingEnabled(),
            )
            // A question answered on the device never goes to the provider, whatever is configured.
            val selectedLlm = configuredLlm.takeIf { routing.route == AssistantRoute.LIVE_MODEL }
            val now = System.currentTimeMillis()
            val userMessage = ChatMessage(UUID.randomUUID().toString(), clean, true, now)
            val userOnly = previous + userMessage
            messages.clear()
            messages.addAll(userOnly)
            draft = ""
            storageBusy = true
            assistantResponding = true
            storageStatus = if (selectedLlm == null) {
                "جارٍ إعداد الرد المحلي وحفظه…"
            } else {
                "جارٍ إرسال الرسالة إلى ${selectedLlm.provider.displayName}…"
            }
            scope.launch {
                try {
                    // Persist the user's prompt before sending it outside the device.
                    withContext(Dispatchers.IO) {
                        repository.saveState(FleetAppState(userOnly, shiftSessions.toList()))
                    }
                } catch (_: Exception) {
                    messages.clear()
                    messages.addAll(previous)
                    draft = clean
                    storageReady = false
                    storageBusy = false
                    assistantResponding = false
                    storageStatus = "فشل حفظ رسالتك محليًا؛ لم نرسلها إلى أي مزود."
                    return@launch
                }

                var response = ""
                var providerResponseSucceeded = true
                try {
                    val activeShiftAtPrompt = shiftSessions.singleOrNull { it.endedAtEpochMillis == null }
                    response = withContext(Dispatchers.IO) {
                        if (selectedLlm == null) {
                            val localHistory = runCatching {
                                driverOperationsStore.load().rideHistory
                            }.getOrNull()
                            val localReply = AssistantPolicy.reply(clean, localHistory, System.currentTimeMillis())
                            if (routing.appendSharingHint) "$localReply\n\n${AssistantDataSharing.SHARING_HINT}" else localReply
                        } else {
                            val latestOffer = runCatching {
                                RideOfferInboxStore(context.applicationContext).load()
                                    .maxByOrNull { it.receivedAtEpochMillis }
                            }.getOrNull()
                            val operationsState = runCatching { driverOperationsStore.load() }.getOrNull()
                            val vehicleProfile = operationsState?.vehicleProfile
                            val operationalContext = FleetOperationalContext.build(
                                nowEpochMillis = System.currentTimeMillis(),
                                activeShift = activeShiftAtPrompt,
                                latestOffer = latestOffer,
                                vehicleProfile = vehicleProfile,
                                rideHistory = operationsState?.rideHistory.orEmpty(),
                                includeRideHistory = routing.attachRideHistory,
                            )
                            val providerReply = ProviderApiClient.generateReply(
                                provider = selectedLlm.provider,
                                apiKey = selectedLlm.apiKey,
                                modelId = selectedLlm.modelId,
                                history = previous.takeLast(8).map {
                                    LlmChatTurn(fromCaptain = it.fromCaptain, text = it.text)
                                },
                                userText = FleetOperationalContext.attach(clean, operationalContext),
                            )
                            AssistantNumberGuard.annotate(providerReply, operationalContext, clean)
                        }
                    }.take(20_000)
                } catch (error: ProviderApiException) {
                    providerResponseSucceeded = false
                    response = error.message ?: "تعذر الوصول إلى مزود الذكاء. لم يتم تنفيذ أي إجراء."
                } catch (_: Exception) {
                    providerResponseSucceeded = false
                    response = "تعذر إكمال طلب الذكاء. تحقق من الاتصال وإعدادات النموذج؛ لم يتم تنفيذ أي إجراء."
                }

                val assistantMessage = ChatMessage(
                    UUID.randomUUID().toString(),
                    response,
                    false,
                    now + 1L,
                )
                val updated = userOnly + assistantMessage
                try {
                    withContext(Dispatchers.IO) {
                        repository.saveState(FleetAppState(updated, shiftSessions.toList()))
                    }
                    messages.clear()
                    messages.addAll(updated)
                    lastAssistantReply = response
                    storageStatus = if (selectedLlm == null) {
                        "تم حفظ الرد المحلي على الجهاز."
                    } else {
                        providerResponseStorageStatus(selectedLlm.provider.displayName, providerResponseSucceeded)
                    }
                } catch (_: Exception) {
                    messages.clear()
                    messages.addAll(userOnly)
                    lastAssistantReply = previous.lastOrNull { !it.fromCaptain }?.text
                        ?: "لا يوجد رد سابق محفوظ."
                    storageReady = false
                    storageStatus = "حُفظ سؤالك، لكن تعذر حفظ رد المساعد؛ أوقفنا الكتابة لحماية السجل."
                } finally {
                    assistantResponding = false
                    storageBusy = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Teal,
            secondary = Violet,
            background = Night,
            surface = Panel,
            onPrimary = Night,
            onBackground = Color(0xFFEAF4F7),
            onSurface = Color(0xFFEAF4F7),
        ),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(modifier = Modifier.fillMaxSize(), color = Night) {
                Column(modifier = Modifier.fillMaxSize()) {
                    AssistantSettingsDialog(
                        visible = settingsVisible,
                        voiceInputEnabled = voiceInputEnabled,
                        voiceOutputEnabled = voiceOutputEnabled,
                        shareRideHistoryEnabled = shareRideHistory,
                        liveModelApproved = ExternalProviderAccessPolicy.isApproved,
                        onVoiceInputEnabledChange = { enabled ->
                            voiceInputEnabled = enabled
                            if (!enabled && (voiceState == VoiceState.LISTENING || voiceState == VoiceState.PROCESSING)) {
                                voiceController.stopListening()
                            }
                        },
                        onVoiceOutputEnabledChange = { enabled ->
                            voiceOutputEnabled = enabled
                            if (!enabled) voiceController.stopSpeaking()
                        },
                        onShareRideHistoryChange = { enabled ->
                            assistantConsentStore.setRideHistorySharingEnabled(enabled)
                            shareRideHistory = assistantConsentStore.isRideHistorySharingEnabled()
                        },
                        onDismiss = { settingsVisible = false },
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color(0xFF0B1B27), Night)))
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Header(onSettingsClick = { settingsVisible = true })
                        Text(
                            selectedDestination.label,
                            color = Teal,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        when (selectedDestination) {
                            CommanderDestination.COMMANDER -> {
                                CommanderHero(
                                    voiceState = voiceState,
                                    assistantResponding = assistantResponding,
                                    liveModelEnabled = effectiveActiveLlmConfiguration(activeLlmConfiguration, ExternalProviderAccessPolicy.isApproved) != null,
                                )
                                StatusNotice()
                                Text("محادثة القائد", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                LazyColumn(
                                    modifier = Modifier.fillMaxWidth().height(250.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(messages, key = { it.id }) { message ->
                                        MessageBubble(message)
                                    }
                                }
                                if (voiceState != VoiceState.IDLE) {
                                    Text(
                                        text = voiceStateLabel(voiceState),
                                        color = Teal,
                                        fontSize = 12.sp,
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Start,
                                    )
                                }
                                Composer(
                                    draft = draft,
                                    enabled = storageReady && llmConfigurationReady && !storageBusy,
                                    voiceInputEnabled = voiceInputEnabled,
                                    voiceOutputEnabled = voiceOutputEnabled,
                                    listening = voiceState == VoiceState.LISTENING || voiceState == VoiceState.PROCESSING,
                                    onDraftChange = { draft = it },
                                    onSend = sendMessage,
                                    onMic = {
                                        when {
                                            !voiceInputEnabled -> Unit
                                            voiceState == VoiceState.LISTENING || voiceState == VoiceState.PROCESSING -> voiceController.stopListening()
                                            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> voiceController.startListening()
                                            else -> microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    onReadReply = {
                                        if (voiceOutputEnabled) voiceController.speakEgyptianArabic(lastAssistantReply)
                                    },
                                )
                                Text(
                                    "المحادثة محفوظة محليًا. عند اعتماد مزود خارجي وفق سياسة الوصول، يرسل التطبيق السؤال مع ملخص تشغيلي محدود لا يتضمن العناوين أو إحداثيات GPS، ومعه إجماليات رحلاتك المسجلة (أعداد ومجاميع فقط) إذا كان سؤالك عن الدخل أو الأداء.",
                                    color = Muted,
                                    fontSize = 9.sp,
                                    lineHeight = 14.sp,
                                )
                            }

                            CommanderDestination.OFFERS -> {
                                Text(
                                    "مصادر العرض: إشعارات التطبيقات، وقراءة نص الشاشة بعد تفعيلك اليدوي لخدمة إمكانية الوصول.",
                                    color = Muted,
                                    fontSize = 10.sp,
                                    lineHeight = 15.sp,
                                )
                                RideOfferNotificationPanel()
                                ScreenReadingAccessPanel()
                                androidx.compose.runtime.key(localDataResetToken) {
                                    LiveShiftDecisionPanel(
                                        driverOperationsStore = driverOperationsStore,
                                        vehicleProfileRevision = vehicleProfileRevision,
                                        voiceOutputEnabled = voiceOutputEnabled,
                                        onSpeak = { voiceController.speakEgyptianArabic(it) },
                                    )
                                    RideOfferEconomicsPanel(driverOperationsStore, vehicleProfileRevision)
                                }
                            }

                            CommanderDestination.DRIVING -> {
                                Text(
                                    "توصيات الحركة تعتمد على GPS حديث ومؤكد؛ لا يتم تنفيذ قبول أو رفض أو تحريك تلقائي.",
                                    color = Muted,
                                    fontSize = 10.sp,
                                    lineHeight = 15.sp,
                                )
                                androidx.compose.runtime.key(localDataResetToken) {
                                    VehicleOperatingProfilePanel(driverOperationsStore) { vehicleProfileRevision++ }
                                    LiveDrivingPanel(
                                        driverOperationsStore = driverOperationsStore,
                                        vehicleProfileRevision = vehicleProfileRevision,
                                        activeShiftSession = shiftSessions.singleOrNull { it.endedAtEpochMillis == null },
                                        voiceOutputEnabled = voiceOutputEnabled,
                                        onSpeak = { voiceController.speakEgyptianArabic(it) },
                                    )
                                }
                            }

                            CommanderDestination.SHIFT -> {
                                androidx.compose.runtime.key(localDataResetToken) {
                                    RideJournalPanel(driverOperationsStore)
                                    RideHistoryCalibrationPanel(driverOperationsStore)
                                }
                                ShiftClockPanel(
                                    repository = repository,
                                    messages = messages.toList(),
                                    sessions = shiftSessions.toList(),
                                    enabled = storageReady && !storageBusy,
                                    onBusyChanged = { storageBusy = it },
                                    onSessionsChanged = { updated ->
                                        shiftSessions.clear()
                                        shiftSessions.addAll(updated)
                                    },
                                    onStatus = { storageStatus = it },
                                )
                                ShiftInsightsPanel(sessions = shiftSessions.toList())
                                ConversationBackupPanel(
                                    repository = repository,
                                    state = FleetAppState(
                                        messages = messages.toList(),
                                        shiftSessions = shiftSessions.toList(),
                                    ),
                                    enabled = storageReady && !storageBusy,
                                    onBusyChanged = { storageBusy = it },
                                    onStatus = { storageStatus = it },
                                    onRestored = { restored ->
                                        messages.clear()
                                        messages.addAll(restored.messages)
                                        shiftSessions.clear()
                                        shiftSessions.addAll(restored.shiftSessions)
                                        lastAssistantReply = restored.messages.lastOrNull { !it.fromCaptain }?.text
                                            ?: "لا يوجد رد سابق محفوظ."
                                    },
                                    onDeleteLocalData = {
                                        storageBusy = true
                                        storageStatus = "جارٍ إيقاف تتبع الموقع وحذف البيانات المحلية ومفاتيح التشفير…"
                                        scope.launch {
                                            val clearRequestId = UUID.randomUUID().toString()
                                            val clearAcknowledgement = async(start = CoroutineStart.UNDISPATCHED) {
                                                withTimeout(10_000L) {
                                                    DrivingTelemetryEventBus.clearAcknowledgements.first {
                                                        it.requestId == clearRequestId
                                                    }
                                                }
                                            }
                                            try {
                                                val clearComponent = context.startService(
                                                    Intent(context, LocationForegroundService::class.java)
                                                        .setAction(LocationForegroundService.ACTION_CLEAR_AND_STOP)
                                                        .putExtra(LocationForegroundService.EXTRA_CLEAR_REQUEST_ID, clearRequestId)
                                                )
                                                if (clearComponent == null) {
                                                    throw IllegalStateException("Unable to start location telemetry deletion")
                                                }
                                                val clearResult = clearAcknowledgement.await()
                                                if (!clearResult.success) {
                                                    throw IllegalStateException("Encrypted location telemetry could not be cleared")
                                                }
                                                withContext(Dispatchers.IO) {
                                                    RideOfferInboxStore(context.applicationContext).clear()
                                                    driverOperationsStore.clear()
                                                    ProviderCredentialsVault(context.applicationContext).clear()
                                                    repository.clear()
                                                    if (!assistantConsentStore.clear()) {
                                                        throw IllegalStateException("Assistant consent could not be cleared")
                                                    }
                                                }
                                                shareRideHistory = false
                                                activeLlmConfiguration = null
                                                llmConfigurationReady = true
                                                localDataResetToken++
                                                vehicleProfileRevision = 0
                                                providerSettingsResetToken++
                                                messages.clear()
                                                shiftSessions.clear()
                                                draft = ""
                                                lastAssistantReply = ""
                                                storageReady = true
                                                storageStatus = "تم حذف المحادثة والشيفتات وعروض الرحلات وبيانات GPS وميزانية الشيفت وملف السيارة ودفتر الرحلات ومفاتيح Groq/Gemini المحلية. النسخ الخارجية لم تتأثر."
                                            } catch (_: Exception) {
                                                storageStatus = "تعذر إكمال حذف كل البيانات؛ قد يكون الحذف جزئيًا. راجع مساحة التطبيق والخزنة قبل المتابعة."
                                            } finally {
                                                clearAcknowledgement.cancel()
                                                storageBusy = false
                                            }
                                        }
                                    },
                                )
                            }

                            CommanderDestination.INTELLIGENCE -> {
                                StatusNotice()
                                ProviderSettingsPanel(
                                    onActiveConfigurationChanged = { activeLlmConfiguration = it },
                                    onConfigurationReady = { llmConfigurationReady = true },
                                    credentialsResetToken = providerSettingsResetToken,
                                )
                                Text(
                                    "سياق التشغيل المرسل للنموذج عند السماح بالاتصال يقتصر على حالة الشيفت وملف السيارة والأرقام الأساسية لأحدث عرض حديث. لا تُرسل عناوين الالتقاط أو الوجهة أو إحداثيات GPS.",
                                    color = Muted,
                                    fontSize = 9.sp,
                                    lineHeight = 14.sp,
                                )
                            }
                        }
                        Text(
                            text = storageStatus,
                            color = if (storageReady) Muted else Color(0xFFFFD38A),
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }

                    NavigationBar(
                        containerColor = Color(0xFF081722),
                        contentColor = Teal,
                    ) {
                        CommanderDestination.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = selectedDestination == destination,
                                onClick = { selectedDestination = destination },
                                icon = { Text(destination.glyph, fontSize = 17.sp) },
                                label = { Text(destination.label, fontSize = 9.sp, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Teal,
                                    selectedTextColor = Teal,
                                    indicatorColor = Color(0xFF183847),
                                    unselectedIconColor = Muted,
                                    unselectedTextColor = Muted,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}
@Composable
private fun Header(onSettingsClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text("FLEET COMMANDER", color = Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Text("القائد الذكي", color = Color(0xFFF1F7F9), fontSize = 23.sp, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onSettingsClick) {
            Text("الإعدادات", color = Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CommanderHero(
    voiceState: VoiceState,
    assistantResponding: Boolean,
    liveModelEnabled: Boolean,
) {
    val orbMode = assistantOrbModeFor(voiceState, assistantResponding)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF132A38)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("مساعدك أثناء الشيفت", color = Muted, fontSize = 11.sp)
            AssistantNeuralOrb(mode = orbMode, orbSize = 64.dp)
            Text(
                assistantOrbTitle(orbMode, liveModelEnabled),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(
                assistantOrbHint(orbMode, liveModelEnabled),
                color = Color(0xFFD1E0E6),
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (liveModelEnabled) "نموذج Groq / Gemini مختار بعد الاختبار"
                else "ردود محلية ثابتة · لم يتم تفعيل نموذج حي",
                color = Teal,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun StatusNotice() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF251F28)),
    ) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("حدود النسخة الحالية", color = Color(0xFFFFD38A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                "المحادثة تستخدم القواعد المحلية حاليًا. محولات Groq/Gemini موجودة لكن الاتصال الخارجي مغلق حتى إثبات المعالجة داخل مصر وضمان التكلفة الصفرية وموافقة Human Director. لا يوجد اتصال مباشر بـ Uber أو DiDi ولا ينفذ التطبيق قبول الرحلات أو النقر أو الأوامر.",
                color = Color(0xFFE2D9CC),
                fontSize = 11.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromCaptain) Arrangement.Start else Arrangement.End,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(0.88f),
            shape = RoundedCornerShape(19.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (message.fromCaptain) Color(0xFF183847) else Color(0xFF13212B),
            ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                Text(
                    text = if (message.fromCaptain) "أنت" else "القائد",
                    color = if (message.fromCaptain) Color(0xFFB9C9D1) else Teal,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(message.text, color = Color(0xFFE8F0F3), fontSize = 13.sp, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
private fun Composer(
    draft: String,
    enabled: Boolean,
    voiceInputEnabled: Boolean,
    voiceOutputEnabled: Boolean,
    listening: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onMic: () -> Unit,
    onReadReply: () -> Unit,
) {
    OutlinedTextField(
        value = draft,
        onValueChange = onDraftChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("اكتب سؤالك للقائد…", color = Muted) },
        minLines = 1,
        maxLines = 3,
        shape = RoundedCornerShape(18.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        enabled = enabled,
    )
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onSend,
            enabled = enabled && draft.isNotBlank(),
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Teal, contentColor = Night),
        ) {
            Text("إرسال", fontWeight = FontWeight.Bold)
        }
        Button(
            onClick = onMic,
            enabled = enabled && voiceInputEnabled,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26384C)),
        ) {
            Text(if (listening) "إيقاف" else "🎙 صوت", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onReadReply, enabled = enabled && voiceOutputEnabled, modifier = Modifier.height(48.dp)) {
            Text("اقرأ الرد", color = Violet, fontWeight = FontWeight.Bold)
        }
    }
}
private fun voiceStateLabel(state: VoiceState): String = when (state) {
    VoiceState.IDLE -> "جاهز"
    VoiceState.LISTENING -> "بيسمعك الآن — قل كلامك ثم انتظر النتيجة"
    VoiceState.PROCESSING -> "بيحوّل كلامك لنص"
    VoiceState.SPEAKING -> "القائد بيتكلم بصوت محلي"
    VoiceState.PERMISSION_DENIED -> "إذن الميكروفون غير متاح؛ تقدر تكتب بدل الصوت"
    VoiceState.UNSUPPORTED -> "التعرف أو الصوت المصري المحلي غير مدعوم على هذا الجهاز"
    VoiceState.ERROR -> "حصل تعذر في الصوت؛ جرّب الكتابة أو أعد المحاولة"
}
