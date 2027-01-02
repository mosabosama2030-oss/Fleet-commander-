package com.mosaabai.fleetcommander.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.mosaabai.fleetcommander.safety.CrashLogEntry
import com.mosaabai.fleetcommander.safety.FleetCrashGuardian

/**
 * The last failures the app recorded, on the phone.
 *
 * This is the slot for the full diagnostics screen another agent is building; it
 * shows the crash ring as it is today so a failure never needs a cable to read.
 */
@Composable
fun DiagnosticsPanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember(context) { FleetCrashGuardian.storeFor(context) }
    var entries by remember(context) { mutableStateOf(store.entriesNewestFirst()) }
    var note by remember { mutableStateOf<String?>(null) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = FleetDesignTokens.Surface),
        border = BorderStroke(1.dp, FleetDesignTokens.Border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("التشخيص", color = FleetDesignTokens.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                "آخر الأعطال اللي التطبيق سجّلها على الموبايل. مفيش أي حاجة بتطلع منه للشبكة.",
                color = FleetDesignTokens.TextMuted,
                fontSize = 11.sp,
            )
            if (entries.isEmpty()) {
                Text("مفيش أعطال مسجّلة.", color = FleetDesignTokens.Success, fontSize = 12.sp)
            } else {
                entries.take(10).forEach { entry: CrashLogEntry ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(entry.headline(), color = FleetDesignTokens.Warning, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Text(entry.detail.take(220), color = FleetDesignTokens.TextMuted, fontSize = 9.sp)
                    }
                }
                Text(
                    "الملف: ${store.path()}",
                    color = FleetDesignTokens.TextMuted,
                    fontSize = 9.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    val report = store.buildReport()
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Fleet Commander crash report", report))
                    note = if (clipboard == null) {
                        "النسخ مش متاح على الجهاز ده."
                    } else {
                        "اتنسخ التقرير — الصقه في المحادثة."
                    }
                }) {
                    Text("انسخ التقرير", color = FleetDesignTokens.Accent, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    store.clear()
                    entries = store.entriesNewestFirst()
                    note = "اتمسح سجل الأعطال."
                }) {
                    Text("امسح السجل", color = FleetDesignTokens.Accent, fontSize = 11.sp)
                }
                TextButton(onClick = { entries = store.entriesNewestFirst() }) {
                    Text("تحديث", color = FleetDesignTokens.Accent, fontSize = 11.sp)
                }
            }
            note?.let { Text(it, color = FleetDesignTokens.TextMuted, fontSize = 10.sp) }
            Text(
                "الشاشة دي مؤقتة: شاشة التشخيص الكاملة جاية من وكيل التشخيص وهتاخد نفس المكان.",
                color = FleetDesignTokens.TextMuted,
                fontSize = 9.sp,
            )
        }
    }
}
