package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mosaabai.fleetcommander.core.ShiftInsightsPolicy
import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.ShiftSessionPolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ShiftInsightsPanel(
    sessions: List<ShiftSession>,
) {
    var expanded by remember { mutableStateOf(false) }
    var nowEpochMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // Refresh only while the Activity is visible; stop the ticker in the background.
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

    val insights = remember(sessions, nowEpochMillis) {
        ShiftInsightsPolicy.summarize(sessions, nowEpochMillis)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = FleetDesignTokens.Surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "ملخص سجل الشيفتات",
                color = FleetDesignTokens.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (sessions.isEmpty()) {
                Text(
                    "لا توجد شيفتات محفوظة حتى الآن. ابدأ أول شيفت لتجميع سجل الوقت.",
                    color = FleetDesignTokens.TextMuted,
                    fontSize = 10.sp,
                )
            } else {
                ShiftInsightMetric("عدد الشيفتات", insights.shiftCount.toString())
                ShiftInsightMetric("وقت العمل الفعلي", formatDuration(insights.totalActiveMillis))
                ShiftInsightMetric("إجمالي الاستراحات", formatDuration(insights.totalPausedMillis))
                ShiftInsightMetric("الوقت الكلي المسجل", formatDuration(insights.totalWallClockMillis))
                ShiftInsightMetric("الشيفتات المفتوحة", insights.openShiftCount.toString())
                insights.averageCompletedActiveMillis?.let {
                    ShiftInsightMetric("متوسط وقت العمل للشيفت المكتمل", formatDuration(it))
                }

                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (expanded) "إخفاء سجل الشيفتات" else "عرض سجل الشيفتات", color = FleetDesignTokens.Accent)
                }

                if (expanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        insights.newestFirst.forEachIndexed { index, session ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "شيفت " + (index + 1),
                                        color = FleetDesignTokens.TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        when {
                                            session.endedAtEpochMillis != null -> "مكتمل"
                                            session.pauseStartedAtEpochMillis != null -> "استراحة"
                                            else -> "مفتوح"
                                        },
                                        color = if (session.endedAtEpochMillis == null) FleetDesignTokens.Warning else FleetDesignTokens.Accent,
                                        fontSize = 10.sp,
                                    )
                                }
                                Text(
                                    "البداية: " + formatDate(session.startedAtEpochMillis),
                                    color = FleetDesignTokens.TextMuted,
                                    fontSize = 9.sp,
                                )
                                session.endedAtEpochMillis?.let { end ->
                                    Text(
                                        "النهاية: " + formatDate(end),
                                        color = FleetDesignTokens.TextMuted,
                                        fontSize = 9.sp,
                                    )
                                }
                                ShiftInsightMetric(
                                    "وقت العمل",
                                    formatDuration(
                                        ShiftSessionPolicy.activeElapsedMillis(
                                            session,
                                            nowEpochMillis,
                                        ),
                                    ),
                                )
                            }
                            if (index < insights.newestFirst.lastIndex) {
                                Text("────────────────────────", color = FleetDesignTokens.Border, fontSize = 8.sp)
                            }
                        }
                    }
                }
            }
            Text(
                "مؤشرات وقت فقط من السجلات المحلية. لا تمثل دخلًا أو إنتاجية أو ربحية، ولا تتضمن بيانات منصة أو طلب حي.",
                color = FleetDesignTokens.TextMuted,
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
        }
    }
}

@Composable
private fun ShiftInsightMetric(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = FleetDesignTokens.TextSecondary, fontSize = 10.sp)
        Text(value, color = FleetDesignTokens.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private fun formatDate(epochMillis: Long): String =
    SimpleDateFormat("dd/MM/yyyy  HH:mm", Locale("ar", "EG"))
        .format(Date(epochMillis))

private fun formatDuration(durationMillis: Long): String {
    val totalSeconds = durationMillis.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
}
