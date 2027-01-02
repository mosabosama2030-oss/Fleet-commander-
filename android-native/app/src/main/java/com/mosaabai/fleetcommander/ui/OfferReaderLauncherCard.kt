package com.mosaabai.fleetcommander.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mosaabai.fleetcommander.notifications.OFFER_VERDICT_BUDGET_MILLIS
import com.mosaabai.fleetcommander.notifications.OfferReaderBlocker
import com.mosaabai.fleetcommander.notifications.OfferReaderReadinessPolicy
import com.mosaabai.fleetcommander.notifications.OfferReaderStatus
import com.mosaabai.fleetcommander.notifications.OfferVerdictLatency
import com.mosaabai.fleetcommander.notifications.OfferVerdictService

private val CardBackground = Color(0xFF10212D)
private val Accent = Color(0xFF42E6D0)
private val Muted = Color(0xFF9CB0BC)
private val Warning = Color(0xFFFFB74D)

/**
 * One card that says whether the offer reader is actually working, and the exact
 * switch to flip when it is not.
 *
 * The driver never has to guess why nothing appeared on screen: every missing
 * permission has its own line and its own button, and the start button is here
 * rather than buried in Android settings.
 */
@Composable
fun OfferReaderLauncherCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var inputs by remember { mutableStateOf(OfferReaderStatus.snapshot(context)) }
    var note by remember { mutableStateOf<String?>(null) }
    var showLatencyDetail by remember { mutableStateOf(false) }
    var latencyLine by remember { mutableStateOf("") }
    var latencyDetail by remember { mutableStateOf("") }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) inputs = OfferReaderStatus.snapshot(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val readiness = OfferReaderReadinessPolicy.evaluate(inputs)

    // The same line the service writes, so the app log shows the state from the
    // moment the screen opens even before the service has been started.
    LaunchedEffect(readiness.diagnosticLine) {
        Log.i(OfferReaderReadinessPolicy.DIAGNOSTIC_TAG, "screen ${readiness.diagnosticLine}")
        if (!readiness.ready) {
            readiness.detailLinesArabic.forEach {
                Log.w(OfferReaderReadinessPolicy.DIAGNOSTIC_TAG, "screen missing: $it")
            }
        }
    }

    fun refresh() {
        inputs = OfferReaderStatus.snapshot(context)
        val snapshot = runCatching { OfferVerdictLatency.snapshot() }.getOrNull()
        latencyDetail = snapshot?.report().orEmpty()
        latencyLine = when {
            snapshot == null -> "زمن الحكم: تعذر قراءة القياسات"
            snapshot.offers == 0 -> "زمن الحكم: مفيش عروض مقاسة لسه — أول عرض هيظهر رقمه هنا"
            else -> "زمن الحكم: p50 ${millis(snapshot.totalP50Millis)} مللي · p95 ${millis(snapshot.totalP95Millis)} · أقصى ${millis(snapshot.totalMaxMillis)} — ${snapshot.offers} عرض، ${snapshot.overBudgetCount} فوق ${OFFER_VERDICT_BUDGET_MILLIS.toInt()}"
        }
    }

    LaunchedEffect(Unit) { refresh() }

    fun open(intent: Intent, failure: String) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { note = failure }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                if (readiness.ready) "قارئ العروض" else "قارئ العروض — محتاج تفعيل",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                readiness.headlineArabic,
                color = if (readiness.ready) Accent else Warning,
                fontSize = 11.sp,
                lineHeight = 17.sp,
            )

            readiness.detailLinesArabic.forEach { line ->
                Text(line, color = Muted, fontSize = 10.sp, lineHeight = 15.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = {
                        val started = runCatching { OfferVerdictService.start(context) }
                        note = if (started.isSuccess) {
                            if (inputs.accessibilityEnabled) {
                                "تم تشغيل الخدمة. افتح تطبيق السائق، وأول عرض هيطلع حكمه فوق الشاشة."
                            } else {
                                "تم تشغيل الخدمة، لكن قراءة الشاشة لسه مش مفعّلة — مش هيظهر حكم لحد ما تفعّلها."
                            }
                        } else {
                            "تعذر تشغيل الخدمة. جرّب تفتح التطبيق تاني."
                        }
                        refresh()
                        Log.i(OfferReaderReadinessPolicy.DIAGNOSTIC_TAG, "launcher-start success=${started.isSuccess}")
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("شغّل قارئ العروض", fontSize = 10.sp)
                }
                TextButton(
                    onClick = {
                        runCatching { OfferVerdictService.stop(context) }
                        note = "تم إيقاف الخدمة. مفيش قراءة ولا حكم لحد ما تشغّلها تاني."
                        refresh()
                        Log.i(OfferReaderReadinessPolicy.DIAGNOSTIC_TAG, "launcher-stop")
                    },
                ) {
                    Text("إيقاف", fontSize = 10.sp)
                }
            }

            OfferReaderBlocker.entries.forEach { blocker ->
                if (blocker in readiness.blockers) {
                    PermissionRow(
                        label = blockerLabel(blocker),
                        onClick = {
                            val intent = when (blocker) {
                                OfferReaderBlocker.ACCESSIBILITY ->
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                OfferReaderBlocker.NOTIFICATION_ACCESS ->
                                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                OfferReaderBlocker.OVERLAY -> Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                                OfferReaderBlocker.NOTIFICATIONS -> Intent(
                                    Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                ).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                OfferReaderBlocker.SERVICE -> Intent(
                                    context,
                                    com.mosaabai.fleetcommander.MainActivity::class.java,
                                )
                                OfferReaderBlocker.VEHICLE_PROFILE -> Intent(
                                    context,
                                    com.mosaabai.fleetcommander.MainActivity::class.java,
                                )
                            }
                            open(intent, "تعذر فتح الإعدادات؛ افتحها يدويًا من إعدادات Android.")
                            refresh()
                        },
                    )
                }
            }

            TextButton(onClick = { refresh() }) {
                Text("تحديث الحالة", fontSize = 10.sp, color = Accent)
            }

            // The latency number sits where the driver and I both look: if the bar
            // never appeared, this line says how far the offer got.
            Text(
                latencyLine,
                color = if (latencyDetail.isNotEmpty() && inputs.serviceRunning) Accent else Muted,
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
            if (latencyDetail.isNotEmpty()) {
                TextButton(onClick = { showLatencyDetail = !showLatencyDetail }) {
                    Text(if (showLatencyDetail) "اخفِ تفاصيل الزمن" else "تفاصيل الزمن", fontSize = 9.sp, color = Accent)
                }
                if (showLatencyDetail) {
                    Text(latencyDetail, color = Muted, fontSize = 8.sp, lineHeight = 12.sp)
                }
            }
            note?.let { Text(it, color = Muted, fontSize = 9.sp, lineHeight = 14.sp) }
            Text(
                "كل القراءة والقرار على الموبايل؛ مفيش أي بيانات بتطلع منه.",
                color = Muted,
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
        }
    }
}

@Composable
private fun PermissionRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        TextButton(onClick = onClick) {
            Text("افتح", fontSize = 10.sp, color = Accent)
        }
    }
}

private fun millis(value: Double): String = String.format(java.util.Locale.US, "%.0f", value)

private fun blockerLabel(blocker: OfferReaderBlocker): String = when (blocker) {
    OfferReaderBlocker.ACCESSIBILITY -> "إذن قراءة الشاشة"
    OfferReaderBlocker.NOTIFICATION_ACCESS -> "إذن الوصول للإشعارات"
    OfferReaderBlocker.OVERLAY -> "إذن الرسم فوق التطبيقات"
    OfferReaderBlocker.NOTIFICATIONS -> "إشعارات التطبيق"
    OfferReaderBlocker.SERVICE -> "الخدمة"
    OfferReaderBlocker.VEHICLE_PROFILE -> "ملف السيارة"
}
