package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun AssistantSettingsDialog(
    visible: Boolean,
    voiceInputEnabled: Boolean,
    voiceOutputEnabled: Boolean,
    onVoiceInputEnabledChange: (Boolean) -> Unit,
    onVoiceOutputEnabledChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = FleetDesignTokens.Surface,
        tonalElevation = 8.dp,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    "إعدادات المساعد",
                    color = FleetDesignTokens.TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "تحكم في الصوت والخصوصية وحالة النموذج",
                    color = FleetDesignTokens.TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsInfo(
                    title = "النموذج والاتصال",
                    value = "Groq / Gemini اختياري",
                    detail = "من لوحة إعداد الذكاء الاصطناعي يمكنك إدخال مفتاح المزود، اختبار الكتالوج، ثم اعتماد نموذج نجح في اختبار المحادثة.",
                    accent = FleetDesignTokens.Intelligence,
                )
                SettingsToggle(
                    title = "الإملاء الصوتي",
                    detail = "لا يبدأ تلقائيًا؛ يُفعّل عند ضغط زر الصوت ويُعالج محليًا إذا كان التعرف متاحًا. يُطبق الخيار خلال هذه الجلسة.",
                    checked = voiceInputEnabled,
                    onCheckedChange = onVoiceInputEnabledChange,
                )
                SettingsToggle(
                    title = "قراءة الرد بصوت",
                    detail = "يستخدم صوت ar-EG المثبت وغير المحتاج للشبكة إن توفر؛ وإلا يبقى الرد نصيًا.",
                    checked = voiceOutputEnabled,
                    onCheckedChange = onVoiceOutputEnabledChange,
                )
                SettingsInfo(
                    title = "اللغة",
                    value = "العربية المصرية · ar-EG",
                    detail = "لغة الواجهة وإعداد الصوت الحاليان؛ تغيير اللغة غير متاح بعد.",
                    accent = FleetDesignTokens.Accent,
                )
                SettingsInfo(
                    title = "الخصوصية والتخزين",
                    value = "محلي ومشفّر",
                    detail = "المحادثة محفوظة مشفّرة على هذا الهاتف. لا مزامنة أو رفع للصوت الخام؛ التعرف الصوتي محلي عند دعمه.",
                    accent = FleetDesignTokens.Success,
                )
                SettingsInfo(
                    title = "المظهر والنسخ الاحتياطي",
                    value = "داكن · يدوي",
                    detail = "المظهر الداكن ثابت. النسخ والاستعادة والحذف من لوحة الذاكرة في الشاشة الرئيسية؛ لا نسخ سحابي.",
                    accent = FleetDesignTokens.Warning,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("تم", color = FleetDesignTokens.Accent, fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
private fun SettingsInfo(
    title: String,
    value: String,
    detail: String,
    accent: androidx.compose.ui.graphics.Color,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        border = BorderStroke(1.dp, FleetDesignTokens.Border),
        colors = CardDefaults.cardColors(containerColor = FleetDesignTokens.SurfaceRaised),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                title,
                color = FleetDesignTokens.TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                value,
                color = accent,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                detail,
                color = FleetDesignTokens.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SettingsToggle(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        border = BorderStroke(1.dp, FleetDesignTokens.Border),
        colors = CardDefaults.cardColors(containerColor = FleetDesignTokens.SurfaceSoft),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    title,
                    color = FleetDesignTokens.TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    detail,
                    color = FleetDesignTokens.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = FleetDesignTokens.Canvas,
                    checkedTrackColor = FleetDesignTokens.Accent,
                    checkedBorderColor = FleetDesignTokens.Accent,
                    uncheckedThumbColor = FleetDesignTokens.TextMuted,
                    uncheckedTrackColor = FleetDesignTokens.BorderStrong,
                    uncheckedBorderColor = FleetDesignTokens.BorderStrong,
                ),
                modifier = Modifier
                    .semantics { contentDescription = title }
                    .heightIn(min = FleetDesignTokens.MinimumTouchTarget),
            )
        }
    }
}
