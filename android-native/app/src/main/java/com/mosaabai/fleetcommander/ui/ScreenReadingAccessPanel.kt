package com.mosaabai.fleetcommander.ui

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.notifications.AccessibilityScreenConsent
import com.mosaabai.fleetcommander.notifications.RideOfferAccessibilityService

@Composable
fun ScreenReadingAccessPanel() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(isScreenReaderEnabled(context)) }
    var consented by remember { mutableStateOf(AccessibilityScreenConsent.hasCurrentConsent(context)) }
    var status by remember { mutableStateOf(accessStatus(enabled, consented)) }

    fun refreshStatus() {
        enabled = isScreenReaderEnabled(context)
        consented = AccessibilityScreenConsent.hasCurrentConsent(context)
        status = accessStatus(enabled, consented)
    }

    fun openAndroidSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            status = "تعذر فتح إعدادات إمكانية الوصول؛ افتح إعدادات Android يدويًا."
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF142738)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "قراءة عروض الرحلات من الشاشة",
                    color = Color(0xFFEAF4F7),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
                Text(
                    when {
                        enabled && consented -> "موافقة + تفعيل"
                        enabled -> "مفعّل بالنظام / محجوب بالتطبيق"
                        consented -> "الموافقة محفوظة"
                        else -> "غير مفعّل"
                    },
                    color = if (enabled && consented) Color(0xFF8FE6C0) else Color(0xFFFFD38A),
                    fontSize = 10.sp,
                )
            }
            Text(
                "إفصاح وموافقة: هذه خدمة اختيارية لا تعمل إلا بعد موافقتك داخل Fleet Commander وتفعيلها يدويًا من إعدادات Android. تقرأ النص الظاهر فقط عندما تكون Uber Driver أو DiDi Captain في الواجهة.",
                color = Color(0xFFB7C8D1),
                fontSize = 10.sp,
                lineHeight = 16.sp,
            )
            Text(
                "البيانات المنظمة التي قد تُحفظ: مزود الرحلة، التطبيق المصدر، وقت رصد العرض، السعر والعملة، المسافة ودلالتها، وموقع الاستلام والوجهة إذا أمكن استخراجهما، وحالة الاستخراج. لا يُستخرج وقت الالتقاط أو الموعد المتوقع حالياً. يُحلل النص مؤقتًا؛ لا تُحفظ شجرة الشاشة أو النص الخام، بل الحقول المنظمة فقط في صندوق محلي مشفّر على الهاتف.",
                color = Color(0xFFB7C8D1),
                fontSize = 10.sp,
                lineHeight = 16.sp,
            )
            Text(
                "الاستخدام والمشاركة: الغرض هو تقييم العرض وإظهار توصية استشارية. خدمة القراءة لا تلتقط صورًا ولا تضغط أزرارًا ولا تقبل/ترفض رحلة، ولا ترسل النص الخام أو شجرة الشاشة إلى خادم أو مزود خارجي. الاتصال الخارجي بمزودي LLM مغلق حاليًا ببوابة مستقلة. مدة الاحتفاظ النهائية للحقول المنظمة ما زالت ضمن قرارات الخصوصية A0-17.",
                color = Color(0xFFB7C8D1),
                fontSize = 10.sp,
                lineHeight = 16.sp,
            )
            if (!consented) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val saved = AccessibilityScreenConsent.grantCurrentConsent(context)
                        if (saved) {
                            consented = true
                            enabled = isScreenReaderEnabled(context)
                            status = if (enabled) {
                                "تم حفظ موافقتك. إذا كانت الخدمة مفعّلة في Android، يمكنها الآن تحليل حقول العروض المحددة فقط."
                            } else {
                                "تم حفظ موافقتك داخل التطبيق. الخطوة التالية هي تفعيل الخدمة يدويًا من إعدادات Android."
                            }
                        } else {
                            status = "تعذر حفظ الموافقة محليًا؛ لم يتم فتح القراءة. أعد المحاولة."
                        }
                    },
                ) {
                    Text("أوافق على قراءة حقول عروض الرحلات", fontSize = 10.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { openAndroidSettings() },
                ) {
                    Text("فتح إعدادات Android", fontSize = 10.sp)
                }
                TextButton(
                    onClick = { refreshStatus() },
                ) {
                    Text("تحديث", fontSize = 10.sp, color = Color(0xFF42E6D0))
                }
                if (consented) {
                    TextButton(
                        onClick = {
                            if (AccessibilityScreenConsent.revokeConsent(context)) {
                                consented = false
                                status = "تم سحب الموافقة. توقفت القراءة فورًا داخل Fleet Commander؛ أوقف الخدمة أيضًا من إعدادات Android لإزالتها بالكامل."
                            } else {
                                status = "تعذر سحب الموافقة محليًا. أوقف الخدمة من إعدادات Android."
                            }
                        },
                    ) {
                        Text("سحب الموافقة", fontSize = 10.sp, color = Color(0xFFFFD38A))
                    }
                }
            }
            Text(status, color = Color(0xFF9CB0BC), fontSize = 9.sp, lineHeight = 14.sp)
        }
    }
}

private fun accessStatus(enabled: Boolean, consented: Boolean): String = when {
    enabled && consented -> "الموافقة محفوظة وخدمة Android مفعّلة. القراءة تقتصر على الحقول المعلنة."
    enabled -> "خدمة Android مفعّلة، لكن القراءة محجوبة حتى توافق داخل Fleet Commander."
    consented -> "الموافقة محفوظة؛ فعّل الخدمة يدويًا من إعدادات Android."
    else -> "لا توجد موافقة محفوظة؛ لن تتم قراءة أي نص."
}

private fun isScreenReaderEnabled(context: android.content.Context): Boolean {
    val accessibilityEnabled = runCatching {
        Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
    }.getOrDefault(false)
    if (!accessibilityEnabled) return false

    val expected = ComponentName(context, RideOfferAccessibilityService::class.java)
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabledServices.split(':')
        .mapNotNull(ComponentName::unflattenFromString)
        .any { it == expected }
}
