package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
    shareRideHistoryEnabled: Boolean,
    liveModelApproved: Boolean,
    onVoiceInputEnabledChange: (Boolean) -> Unit,
    onVoiceOutputEnabledChange: (Boolean) -> Unit,
    onShareRideHistoryChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إعدادات المساعد", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsInfo(
                    title = "النموذج والاتصال",
                    value = "Groq / Gemini اختياري",
                    detail = "من لوحة إعداد الذكاء الاصطناعي يمكنك إدخال مفتاح المزود، اختبار الكتالوج، ثم اعتماد نموذج نجح في اختبار المحادثة.",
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
                SettingsToggle(
                    title = "إرسال إجماليات رحلاتي للنموذج الحي",
                    detail = if (liveModelApproved) {
                        "مغلق افتراضيًا. عند التشغيل، ولما تسأل عن الدخل أو الأداء فقط، تُرسل مع سؤالك إجماليات رحلاتك المسجلة (أعداد ومجاميع صافي وكم) بدون معرّفات أو مناطق أو أوقات. المزوّد المجاني قد يحتفظ بالمحتوى أو يستخدمه لتحسين خدماته أو يراجعه بشر وفق شروطه، فشغّل المفتاح فقط لو موافق. عند الإغلاق تُجاب أسئلة الدخل على جهازك من سجلك ولا يُرسل شيء."
                    } else {
                        "مغلق افتراضيًا. النموذج الحي غير معتمد في هذه النسخة، فلن يُرسل شيء حتى لو شغّلت المفتاح. عند الإغلاق أو عدم الاعتماد تُجاب أسئلة الدخل على جهازك من سجلك."
                    },
                    checked = shareRideHistoryEnabled,
                    onCheckedChange = onShareRideHistoryChange,
                )
                SettingsInfo(
                    title = "اللغة",
                    value = "العربية المصرية · ar-EG",
                    detail = "لغة الواجهة وإعداد الصوت الحاليان؛ تغيير اللغة غير متاح بعد.",
                )
                SettingsInfo(
                    title = "الخصوصية والتخزين",
                    value = "محلي ومشفّر",
                    detail = "المحادثة محفوظة مشفّرة على هذا الهاتف. لا مزامنة أو رفع للصوت الخام؛ التعرف الصوتي محلي عند دعمه.",
                )
                SettingsInfo(
                    title = "المظهر والنسخ الاحتياطي",
                    value = "داكن · يدوي",
                    detail = "المظهر الداكن ثابت. النسخ والاستعادة والحذف من لوحة الذاكرة في الشاشة الرئيسية؛ لا نسخ سحابي.",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("تم")
            }
        },
    )
}

@Composable
private fun SettingsInfo(title: String, value: String, detail: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsToggle(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}
