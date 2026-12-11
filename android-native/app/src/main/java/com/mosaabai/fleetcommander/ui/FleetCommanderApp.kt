package com.mosaabai.fleetcommander.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.ai.LlmChatTurn
import com.mosaabai.fleetcommander.ai.ProviderApiClient
import com.mosaabai.fleetcommander.ai.ProviderApiException
import com.mosaabai.fleetcommander.core.AssistantPolicy
import com.mosaabai.fleetcommander.core.ChatMessage
import com.mosaabai.fleetcommander.core.FleetAppState
import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.VoiceState
import com.mosaabai.fleetcommander.data.LocalConversationRepository
import com.mosaabai.fleetcommander.voice.OnDeviceVoiceController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private val Night = Color(0xFF07121B)
private val Panel = Color(0xFF10212D)
private val Teal = Color(0xFF42E6D0)
private val Violet = Color(0xFF8C7CFF)
private val Muted = Color(0xFF9CB0BC)


@Composable
fun FleetCommanderApp() {
    val context = LocalContext.current
    val repository = remember(context) { LocalConversationRepository(context.applicationContext) }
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
        if (granted) voiceController.startListening() else voiceState = VoiceState.PERMISSION_DENIED
    }

    LaunchedEffect(repository) {
        try {
            val stored = withContext(Dispatchers.IO) { repository.loadState() }
            val initial = if (stored.messages.isEmpty()) {
                listOf(
                    ChatMessage(
                        id = UUID.randomUUID().toString(),
                        text = "أنا معاك في تنظيم الشيفت. سجل المحادثة وسجل الشيفت محفوظان محليًا، لكن بيانات الرحلات والدخل والطلب الحي لسه مش متصلة.",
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
            storageReady = true
            storageStatus = "تم تحميل سجل المحادثة المحلي المشفر."
        } catch (_: Exception) {
            storageReady = false
            storageStatus = "تعذر فتح السجل المحلي أو التحقق من سلامته. لم نبدأ سجلًا جديدًا حتى لا نستبدل بياناتك."
        }
    }

    val sendMessage: () -> Unit = {
        val clean = draft.trim()
        if (clean.isNotEmpty() && storageReady && !storageBusy) {
            val previous = messages.toList()
            val selectedLlm = activeLlmConfiguration
            val now = System.currentTimeMillis()
            val userMessage = ChatMessage(UUID.randomUUID().toString(), clean, true, now)
            val userOnly = previous + userMessage
            messages.clear()
            messages.addAll(userOnly)
            draft = ""
            storageBusy = true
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
                    storageStatus = "فشل حفظ رسالتك محليًا؛ لم نرسلها إلى أي مزود."
                    return@launch
                }

                var response = ""
                var providerResponseSucceeded = true
                try {
                    response = withContext(Dispatchers.IO) {
                        if (selectedLlm == null) {
                            AssistantPolicy.reply(clean)
                        } else {
                            ProviderApiClient.generateReply(
                                provider = selectedLlm.provider,
                                apiKey = selectedLlm.apiKey,
                                modelId = selectedLlm.modelId,
                                history = previous.takeLast(8).map {
                                    LlmChatTurn(fromCaptain = it.fromCaptain, text = it.text)
                                },
                                userText = clean,
                            )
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
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0xFF0B1B27), Night)))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Header()
                    Spacer(Modifier.height(14.dp))
                    CommanderHero(voiceState = voiceState)
                    Spacer(Modifier.height(12.dp))
                    StatusNotice()
                    Spacer(Modifier.height(6.dp))
                    ProviderSettingsPanel(
                        onActiveConfigurationChanged = { activeLlmConfiguration = it },
                    )
                    Spacer(Modifier.height(8.dp))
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
                    Spacer(Modifier.height(8.dp))
                    ShiftInsightsPanel(sessions = shiftSessions.toList())
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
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
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            textAlign = TextAlign.Start,
                        )
                    }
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
                            storageStatus = "جارٍ حذف كل البيانات المحلية ومفتاح تشفيرها…"
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { repository.clear() }
                                    messages.clear()
                                    shiftSessions.clear()
                                    draft = ""
                                    lastAssistantReply = ""
                                    storageReady = true
                                    storageStatus = "تم حذف المحادثة والشيفتات ومفتاح التشفير. النسخ الخارجية لم تتأثر."
                                } catch (_: Exception) {
                                    storageStatus = "تعذر إكمال حذف البيانات المحلية. راجع مساحة التطبيق قبل المتابعة."
                                } finally {
                                    storageBusy = false
                                }
                            }
                        },
                    )
                    Composer(
                        draft = draft,
                        enabled = storageReady && !storageBusy,
                        onDraftChange = { draft = it },
                        onSend = sendMessage,
                        onMic = {
                            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                voiceController.startListening()
                            } else {
                                microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onReadReply = { voiceController.speakEgyptianArabic(lastAssistantReply) },
                    )
                    Text(
                        text = storageStatus,
                        color = if (storageReady) Muted else Color(0xFFFFD38A),
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                    Text(
                        text = "سجل المحادثة محلي. عند تفعيل LLM تُرسل الرسائل إلى المزود الذي اخترته مباشرة؛ لا توجد مزامنة Fleet Commander سحابية.",
                        color = Muted,
                        fontSize = 9.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                    )
                }
            }
        }
    }
}
@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text("FLEET COMMANDER", color = Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Text("القائد الذكي", color = Color(0xFFF1F7F9), fontSize = 23.sp, fontWeight = FontWeight.Bold)
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF143A3D)),
            shape = RoundedCornerShape(50),
        ) {
            Text(
                "نواة محلية",
                color = Teal,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun CommanderHero(voiceState: VoiceState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF132A38)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("مساعدك أثناء الشيفت", color = Muted, fontSize = 12.sp)
                Text("جاهز أسمعك", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                Text(
                    "اسأل كتابةً أو جرّب الصوت المحلي إذا كان مدعومًا على جهازك.",
                    color = Color(0xFFD1E0E6),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
                Text(voiceStateLabel(voiceState), color = Teal, fontSize = 10.sp)
            }
            Spacer(Modifier.width(8.dp))
            NeuralOrb()
        }
    }
}

@Composable
private fun NeuralOrb() {
    Canvas(Modifier.size(104.dp)) {
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.42f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Teal.copy(alpha = 0.38f), Violet.copy(alpha = 0.18f), Color.Transparent),
                center = center,
                radius = radius * 1.65f,
            ),
            radius = radius * 1.65f,
            center = center,
        )
        drawCircle(color = Teal.copy(alpha = 0.8f), radius = radius * 0.72f, center = center)
        drawCircle(color = Color(0xFFB5FFF5), radius = radius * 0.34f, center = center)
        drawCircle(
            color = Violet.copy(alpha = 0.85f),
            radius = radius * 0.95f,
            center = center,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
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
                "يمكن تفعيل LLM اختياريًا عبر Groq أو Gemini. لا يوجد اتصال بـ Uber أو DiDi أو GPS أو بيانات دخل وطلب حي، ولا ينفذ التطبيق قبول الرحلات أو النقر أو الأوامر.",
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
            enabled = enabled,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26384C)),
        ) {
            Text("🎙 صوت", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onReadReply, enabled = enabled, modifier = Modifier.height(48.dp)) {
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
