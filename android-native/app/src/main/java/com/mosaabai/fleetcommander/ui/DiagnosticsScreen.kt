package com.mosaabai.fleetcommander.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.mosaabai.fleetcommander.diagnostics.DiagnosticCheck
import com.mosaabai.fleetcommander.diagnostics.DiagnosticClock
import com.mosaabai.fleetcommander.diagnostics.DiagnosticOfferRow
import com.mosaabai.fleetcommander.diagnostics.DiagnosticState
import com.mosaabai.fleetcommander.diagnostics.DiagnosticTone
import com.mosaabai.fleetcommander.diagnostics.DiagnosticVerdict
import com.mosaabai.fleetcommander.diagnostics.DiagnosticsInputs
import com.mosaabai.fleetcommander.diagnostics.DiagnosticsReport
import com.mosaabai.fleetcommander.diagnostics.OfferDiagnosticsPolicy
import com.mosaabai.fleetcommander.diagnostics.OfferReaderErrorLog
import com.mosaabai.fleetcommander.diagnostics.RideAppFact
import com.mosaabai.fleetcommander.diagnostics.RideAppPresence
import com.mosaabai.fleetcommander.notifications.LiveShiftStateCache
import com.mosaabai.fleetcommander.notifications.OfferReaderStatus
import com.mosaabai.fleetcommander.notifications.OfferVerdictBus
import com.mosaabai.fleetcommander.notifications.RideOfferAccessibilityService
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import com.mosaabai.fleetcommander.shift.OfferVerdictFormatter
import com.mosaabai.fleetcommander.shift.OfferVerdictInputsFactory
import com.mosaabai.fleetcommander.shift.VerdictAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one screen that says why the reader is not working.
 *
 * It is a viewer, not a switchboard: it reads the same switches, the same
 * encrypted offer inbox and the same verdict engine the live path uses, and it
 * writes nothing back except a text report on the clipboard. Wiring it into the
 * navigation is the app shell's job; nothing here changes behaviour.
 */
@Composable
fun DiagnosticsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<DiagnosticsReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        busy = true
        scope.launch {
            val built = withContext(Dispatchers.IO) {
                runCatching { DiagnosticsSnapshotReader.read(context.applicationContext) }
                    .onFailure {
                        OfferReaderErrorLog.record(
                            source = "شاشة التشخيص",
                            message = it.message ?: it::class.java.simpleName,
                        )
                    }
                    .getOrNull()
            }
            report = built
            busy = false
        }
    }

    LaunchedEffect(Unit) { refresh() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // A new offer is the moment the picture changes most; refresh on it.
    LaunchedEffect(Unit) {
        RideOfferEventBus.events.collect { refresh() }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FleetDesignTokens.PanelRadius),
        colors = CardDefaults.cardColors(containerColor = FleetDesignTokens.Surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "تشخيص قارئ العروض",
                    color = FleetDesignTokens.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
                Text(
                    if (busy) "بيقرا…" else "قراءة فقط",
                    color = FleetDesignTokens.TextMuted,
                    fontSize = 10.sp,
                )
            }

            val current = report
            if (current == null) {
                Text(
                    "بيقرا حالة الموبايل والمخزن…",
                    color = FleetDesignTokens.TextSecondary,
                    fontSize = 11.sp,
                )
            } else {
                Headline(current)
                Text(
                    current.conclusionArabic,
                    color = FleetDesignTokens.TextSecondary,
                    fontSize = 10.sp,
                    lineHeight = 16.sp,
                )
                Text(
                    "${current.deviceText} · ${current.appText}",
                    color = FleetDesignTokens.TextMuted,
                    fontSize = 9.sp,
                    lineHeight = 14.sp,
                )
                Rule()
                current.checks.forEach { check ->
                    CheckRow(
                        check = check,
                        onOpenSettings = { id ->
                            val opened = openSettingsFor(context, id)
                            note = if (opened) null else "مفيش إعدادات مفتوحة للحاجة دي — افتحها من إعدادات الموبايل."
                        },
                    )
                }
                Rule()
                Text(
                    "آخر 20 حدث قراءة",
                    color = FleetDesignTokens.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                )
                if (current.offers.isEmpty()) {
                    Text(
                        "مفيش حدث قراءة واحد في المخزن.",
                        color = FleetDesignTokens.Warning,
                        fontSize = 10.sp,
                    )
                } else {
                    current.offers.forEach { row -> OfferRow(row) }
                }
                Rule()
                Text(
                    "آخر حكم ظهر: ${current.liveVerdictLine ?: "مفيش حكم ظاهر دلوقتي"}",
                    color = FleetDesignTokens.TextSecondary,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
                Text(
                    current.lastError?.let { "آخر خطأ: ${it.timeText} · ${it.source} · ${it.message}" }
                        ?: "آخر خطأ: مفيش خطأ مسجّل",
                    color = if (current.lastError == null) FleetDesignTokens.TextMuted else FleetDesignTokens.Danger,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
                current.notes.forEach { noteLine ->
                    Text(
                        "• $noteLine",
                        color = FleetDesignTokens.TextMuted,
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val text = current.plainText()
                            val copied = copyToClipboard(context, text)
                            note = if (copied) "اتنسخ التقرير — الصقه في المحادثة" else "مش قادر أنسخ — جرّب تاني"
                        },
                    ) {
                        Text("انسخ التقرير", fontSize = 11.sp)
                    }
                    TextButton(onClick = { refresh() }) {
                        Text("حدّث", fontSize = 11.sp, color = FleetDesignTokens.Accent)
                    }
                }
            }
            note?.let {
                Text(it, color = FleetDesignTokens.Accent, fontSize = 10.sp, lineHeight = 15.sp)
            }
        }
    }
}

@Composable
private fun Headline(report: DiagnosticsReport) {
    val color = when {
        report.missingCount > 0 -> FleetDesignTokens.Danger
        report.offers.isEmpty() -> FleetDesignTokens.Warning
        else -> FleetDesignTokens.Success
    }
    Text(
        report.headlineArabic,
        color = color,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}

@Composable
private fun CheckRow(check: DiagnosticCheck, onOpenSettings: (String) -> Unit) {
    val color = when (check.state) {
        DiagnosticState.OK -> FleetDesignTokens.Success
        DiagnosticState.MISSING -> FleetDesignTokens.Danger
        DiagnosticState.UNKNOWN -> FleetDesignTokens.Warning
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "${check.symbol} ${check.titleArabic}",
                modifier = Modifier.weight(1f),
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(check.valueArabic, color = FleetDesignTokens.TextSecondary, fontSize = 10.sp)
        }
        check.detailArabic?.let { detail ->
            Text(detail, color = FleetDesignTokens.TextMuted, fontSize = 9.sp, lineHeight = 14.sp)
        }
        if (check.state == DiagnosticState.MISSING && hasSettingsAction(check.id)) {
            TextButton(onClick = { onOpenSettings(check.id) }) {
                Text("افتح الإعدادات", color = FleetDesignTokens.Accent, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun OfferRow(row: DiagnosticOfferRow) {
    val color = when (row.tone) {
        DiagnosticTone.GREEN -> FleetDesignTokens.Success
        DiagnosticTone.AMBER -> FleetDesignTokens.Warning
        DiagnosticTone.RED -> FleetDesignTokens.Danger
        DiagnosticTone.GREY -> FleetDesignTokens.TextSecondary
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            "${row.timeText} · ${row.providerText}",
            color = FleetDesignTokens.TextSecondary,
            fontSize = 10.sp,
        )
        Text(
            "${row.fareText} · ${row.distanceText} · ${row.verdictText}" + if (row.partial) " · قراءة ناقصة" else "",
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 15.sp,
        )
        Text(row.packageName, color = FleetDesignTokens.TextMuted, fontSize = 9.sp)
    }
}

@Composable
private fun Rule() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(FleetDesignTokens.Border),
    )
}

private fun copyToClipboard(context: Context, text: String): Boolean = runCatching {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Fleet Commander — تقرير التشخيص", text))
    true
}.getOrDefault(false)

private fun hasSettingsAction(id: String): Boolean = id == OfferDiagnosticsPolicy.ID_ACCESSIBILITY ||
    id == OfferDiagnosticsPolicy.ID_NOTIFICATION_ACCESS ||
    id == OfferDiagnosticsPolicy.ID_OVERLAY ||
    id == OfferDiagnosticsPolicy.ID_NOTIFICATIONS

/** Opens the exact settings page for the switch that is missing. Nothing is changed here. */
private fun openSettingsFor(context: Context, id: String): Boolean {
    val intent = when (id) {
        OfferDiagnosticsPolicy.ID_ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        OfferDiagnosticsPolicy.ID_NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        OfferDiagnosticsPolicy.ID_OVERLAY -> Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        OfferDiagnosticsPolicy.ID_NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        else -> return false
    }
    return runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}

/**
 * Everything the screen reads, in one place, on the IO thread.
 *
 * The report is built from the app's own stores and the phone's own switches.
 * Nothing is cached between openings and nothing is written back.
 */
private object DiagnosticsSnapshotReader {

    fun read(context: Context, nowEpochMillis: Long = System.currentTimeMillis()): DiagnosticsReport {
        val readerInputs = OfferReaderStatus.snapshot(context)
        val offers = mutableListOf<RideOfferEvent>()
        var inboxError: String? = null
        try {
            offers.addAll(RideOfferInboxStore(context.applicationContext).load())
        } catch (error: Exception) {
            inboxError = error.message ?: error::class.java.simpleName
            OfferReaderErrorLog.record("مخزن العروض", inboxError)
        }

        val inputs = DiagnosticsInputs(
            nowEpochMillis = nowEpochMillis,
            deviceText = deviceText(),
            appText = appText(context),
            readerInputs = readerInputs,
            accessibilityRegistered = accessibilityRegistered(context),
            accessibilityBound = accessibilityBound(context),
            rideApps = rideAppFacts(context),
            offers = offers,
            liveVerdictLine = OfferVerdictBus.current.value?.let { "${it.headlineArabic} · ${it.numbersArabic}" },
            inboxError = inboxError,
            lastError = OfferReaderErrorLog.latest(),
        )
        return OfferDiagnosticsPolicy.build(inputs, verdictProvider(context, nowEpochMillis))
    }

    /** The same engine the overlay uses, so a row's verdict is the verdict he saw. */
    private fun verdictProvider(context: Context, nowEpochMillis: Long): (RideOfferEvent) -> DiagnosticVerdict? {
        val state = runCatching { LiveShiftStateCache(context.applicationContext).state(nowEpochMillis) }.getOrNull()
            ?: return { null }
        return { event ->
            runCatching {
                val verdictContext: LiveVerdictContext =
                    state.toVerdictContext(OfferVerdictInputsFactory.serviceClassOf(event.system))
                val card = OfferVerdictFormatter.format(LiveOfferVerdictEngine.evaluate(event, verdictContext), event.id)
                DiagnosticVerdict(
                    text = "${card.headlineArabic} · ${card.numbersArabic}",
                    tone = toneOf(card.accent),
                )
            }.getOrNull()
        }
    }

    private fun toneOf(accent: VerdictAccent): DiagnosticTone = when (accent) {
        VerdictAccent.GREEN -> DiagnosticTone.GREEN
        VerdictAccent.AMBER -> DiagnosticTone.AMBER
        VerdictAccent.RED -> DiagnosticTone.RED
        VerdictAccent.GREY -> DiagnosticTone.GREY
    }

    /** Asked of the accessibility framework itself, not of the settings string. */
    private fun accessibilityRegistered(context: Context): Boolean? = runCatching {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val expected = ComponentName(context, RideOfferAccessibilityService::class.java)
        manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { info ->
                val service = info.resolveInfo?.serviceInfo ?: return@any false
                service.packageName == expected.packageName && service.name == expected.className
            }
    }.getOrNull()

    /** True when the system currently holds the service; null when the call is not allowed. */
    @Suppress("DEPRECATION")
    private fun accessibilityBound(context: Context): Boolean? = runCatching {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val expected = ComponentName(context, RideOfferAccessibilityService::class.java)
        manager.getRunningServices(Int.MAX_VALUE).any { it.service == expected }
    }.getOrNull()

    /**
     * Android 11+ hides other apps unless the manifest asks about them, so a
     * package that cannot be seen is reported as unknown, never as missing.
     */
    private fun rideAppFacts(context: Context): List<RideAppFact> = RideProvider.entries.map { provider ->
        val info = runCatching { context.packageManager.getPackageInfo(provider.packageName, 0) }.getOrNull()
        RideAppFact(
            packageName = provider.packageName,
            label = provider.displayName,
            presence = if (info == null) RideAppPresence.NOT_VISIBLE else RideAppPresence.INSTALLED,
            versionName = info?.versionName,
        )
    }

    private fun deviceText(): String {
        val name = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return "$name · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }

    private fun appText(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        val versionCode = info.versionCode
        val installedAt = DiagnosticClock.dateTimeText(info.lastUpdateTime)
        "${info.versionName ?: "نسخة غير معروفة"} ($versionCode) · متسطب $installedAt"
    }.getOrDefault("نسخة غير معروفة")
}
