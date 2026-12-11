package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mosaabai.fleetcommander.core.ChatMessage
import com.mosaabai.fleetcommander.core.FleetAppState
import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.RideOutcome
import com.mosaabai.fleetcommander.core.ShiftSessionPolicy
import com.mosaabai.fleetcommander.data.LocalConversationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ShiftClockPanel(
    repository: LocalConversationRepository,
    messages: List<ChatMessage>,
    sessions: List<ShiftSession>,
    rideOutcomes: List<RideOutcome>,
    enabled: Boolean,
    onBusyChanged: (Boolean) -> Unit,
    onSessionsChanged: (List<ShiftSession>) -> Unit,
    onStatus: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var nowEpochMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    // Refresh only while the Activity is visible; stop the ticker in the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, scope) {
        var ticker: Job? = null

        fun startTicker() {
            if (ticker?.isActive == true) return
            ticker = scope.launch {
                while (isActive) {
                    nowEpochMillis = System.currentTimeMillis()
                    delay(1_000L)
                }
            }
        }

        fun stopTicker() {
            ticker?.cancel()
            ticker = null
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> startTicker()
                Lifecycle.Event.ON_STOP -> stopTicker()
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startTicker()
        }

        onDispose {
            stopTicker()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val activeSession = sessions.singleOrNull { it.endedAtEpochMillis == null }
    val isPaused = activeSession?.pauseStartedAtEpochMillis != null

    fun persistChange(transform: (List<ShiftSession>) -> List<ShiftSession>, successMessage: String) {
        if (!enabled) return
        val previous = sessions
        val updated = try {
            transform(previous)
        } catch (_: IllegalArgumentException) {
            onStatus("تعذر تنفيذ انتقال الشيفت. راجع حالة الوردية والوقت.")
            return
        } catch (_: ArithmeticException) {
            onStatus("تجاوزت مدة الشيفت النطاق المسموح. لم يتغير السجل.")
            return
        }
        onSessionsChanged(updated)
        onBusyChanged(true)
        onStatus("جارٍ حفظ حالة الشيفت محليًا…")
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    repository.saveState(
                        FleetAppState(
                            messages = messages,
                            shiftSessions = updated,
                            rideOutcomes = rideOutcomes,
                        ),
                    )
                }
                onStatus(successMessage)
            } catch (_: Exception) {
                onSessionsChanged(previous)
                onStatus("فشل حفظ الشيفت. أعدنا الحالة السابقة ولم نعتمد التغيير.")
            } finally {
                onBusyChanged(false)
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("إدارة الشيفت", color = Color(0xFFEAF4F7), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = when {
                        activeSession == null -> "لا يوجد شيفت مفتوح"
                        isPaused -> "متوقف مؤقتًا"
                        else -> "الشيفت يعمل"
                    },
                    color = when {
                        activeSession == null -> Color(0xFF9CB0BC)
                        isPaused -> Color(0xFFFFD38A)
                        else -> Color(0xFF42E6D0)
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (activeSession != null) {
                MetricRow(
                    label = "الوقت منذ بدء الشيفت",
                    value = formatDuration(
                        ShiftSessionPolicy.wallClockElapsedMillis(activeSession, nowEpochMillis),
                    ),
                )
                MetricRow(
                    label = "وقت العمل الفعلي دون الاستراحات",
                    value = formatDuration(
                        ShiftSessionPolicy.activeElapsedMillis(activeSession, nowEpochMillis),
                    ),
                )
                if (isPaused) {
                    Text(
                        "المؤقت يحسب الاستراحة منفصلة ولا يضيفها إلى وقت العمل الفعلي.",
                        color = Color(0xFFFFD38A),
                        fontSize = 10.sp,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val current = activeSession
                            persistChange(
                                transform = { old ->
                                    if (current.pauseStartedAtEpochMillis == null) {
                                        ShiftSessionPolicy.pause(old, current.id, System.currentTimeMillis())
                                    } else {
                                        ShiftSessionPolicy.resume(old, current.id, System.currentTimeMillis())
                                    }
                                },
                                successMessage = if (isPaused) "تم استئناف الشيفت وحفظه." else "تم إيقاف الشيفت مؤقتًا وحفظه.",
                            )
                        },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26384C)),
                    ) {
                        Text(if (isPaused) "استئناف" else "استراحة")
                    }
                    Button(
                        onClick = {
                            val current = activeSession
                            persistChange(
                                transform = { old ->
                                    ShiftSessionPolicy.end(old, current.id, System.currentTimeMillis())
                                },
                                successMessage = "تم إنهاء الشيفت وحفظ مدته.",
                            )
                        },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF5A3037),
                            contentColor = Color(0xFFFFE7E8),
                        ),
                    ) {
                        Text("إنهاء الشيفت")
                    }
                }
            } else {
                Text(
                    text = if (sessions.isEmpty()) {
                        "ابدأ الشيفت يدويًا عند بداية العمل. لا يتتبع التطبيق موقعك ولا يتصل بمنصات الرحلات."
                    } else {
                        "آخر شيفت محفوظ: ${formatDuration(ShiftSessionPolicy.wallClockElapsedMillis(sessions.last(), nowEpochMillis))}."
                    },
                    color = Color(0xFF9CB0BC),
                    fontSize = 10.sp,
                    lineHeight = 16.sp,
                )
                Button(
                    onClick = {
                        persistChange(
                            transform = { old ->
                                ShiftSessionPolicy.start(old, System.currentTimeMillis())
                            },
                            successMessage = "بدأ الشيفت وتم حفظ وقت البداية.",
                        )
                    },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF42E6D0),
                        contentColor = Color(0xFF07121B),
                    ),
                ) {
                    Text("ابدأ الشيفت", fontWeight = FontWeight.Bold)
                }
            }

            Text(
                "سجل محلي فقط: لا حساب دخل أو وقود أو ربح، ولا بدء/إنهاء تلقائي. المؤقت يتحدث أثناء فتح التطبيق ويستعيد المدة من الأوقات المحفوظة بعد العودة.",
                color = Color(0xFF8197A3),
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color(0xFFB8C8D0), fontSize = 10.sp)
        Text(value, color = Color(0xFF42E6D0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

private fun formatDuration(durationMillis: Long): String {
    val totalSeconds = durationMillis.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
}
