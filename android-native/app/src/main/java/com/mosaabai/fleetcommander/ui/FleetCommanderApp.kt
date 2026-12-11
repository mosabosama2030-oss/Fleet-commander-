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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.mosaabai.fleetcommander.core.AssistantPolicy
import com.mosaabai.fleetcommander.core.VoiceState
import com.mosaabai.fleetcommander.voice.OnDeviceVoiceController

private val Night = Color(0xFF07121B)
private val Panel = Color(0xFF10212D)
private val Teal = Color(0xFF42E6D0)
private val Violet = Color(0xFF8C7CFF)
private val Muted = Color(0xFF9CB0BC)

private data class ChatMessage(val id: Int, val text: String, val fromCaptain: Boolean)

@Composable
fun FleetCommanderApp() {
    val context = LocalContext.current
    var voiceState by remember { mutableStateOf(VoiceState.IDLE) }
    var draft by remember { mutableStateOf("") }
    var lastAssistantReply by remember {
        mutableStateOf("أنا القائد المحلي. البيانات التشغيلية والذكاء الحي غير متصلين في هذه النسخة.")
    }
    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                id = 1,
                text = "أنا معاك في تنظيم الشيفت. أقدر أستقبل سؤالك نصًا أو صوتًا، لكن بيانات الرحلات والدخل والطلب الحي لسه مش متصلة.",
                fromCaptain = false,
            ),
        )
    }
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

    val sendMessage: () -> Unit = {
        val clean = draft.trim()
        if (clean.isNotEmpty()) {
            messages.add(ChatMessage(messages.size + 1, clean, true))
            val response = AssistantPolicy.reply(clean)
            messages.add(ChatMessage(messages.size + 1, response, false))
            lastAssistantReply = response
            draft = ""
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
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(messages, key = { it.id }) { message ->
                            MessageBubble(message)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (voiceState != VoiceState.IDLE) {
                        Text(
                            text = voiceStateLabel(voiceState),
                            color = Teal,
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp),
                            textAlign = TextAlign.Start,
                        )
                    }
                    Composer(
                        draft = draft,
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
                        text = "المحادثة مؤقتة في هذه الشريحة؛ لم يُفعّل حفظ السجل أو بيانات الشيفت بعد.",
                        color = Muted,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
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
                "لا يوجد اتصال بـ Uber أو DiDi أو GPS أو بيانات دخل وطلب حي. لا توجد قرارات قبول رحلات أو تنفيذ أوامر في هذه المرحلة.",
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
    )
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onSend,
            enabled = draft.isNotBlank(),
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Teal, contentColor = Night),
        ) {
            Text("إرسال", fontWeight = FontWeight.Bold)
        }
        Button(
            onClick = onMic,
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26384C)),
        ) {
            Text("🎙 صوت", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onReadReply, modifier = Modifier.height(48.dp)) {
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
