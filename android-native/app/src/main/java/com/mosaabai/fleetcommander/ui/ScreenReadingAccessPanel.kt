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
import com.mosaabai.fleetcommander.notifications.RideOfferAccessibilityService
import com.mosaabai.fleetcommander.notifications.RideOfferPrivacyPolicy

@Composable
fun ScreenReadingAccessPanel() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(isScreenReaderEnabled(context)) }
    var status by remember {
        mutableStateOf(
            if (enabled) "قارئ الشاشة مفعّل؛ التقط نصًا محدودًا من تطبيق السائق فقط."
            else "قارئ الشاشة غير مفعّل. لن تتم قراءة أي محتوى حتى تفعّله يدويًا من إعدادات Android.",
        )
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
                    if (enabled) "مفعّل" else "يتطلب إذنك",
                    color = if (enabled) Color(0xFF8FE6C0) else Color(0xFFFFD38A),
                    fontSize = 10.sp,
                )
            }
            Text(
                "خدمة اختيارية تستخدم AccessibilityService لقراءة النص الظاهر فقط أثناء وجود Uber Driver أو DiDi Captain في الواجهة. لا تلتقط صورًا، ولا تراقب التطبيقات الأخرى، ولا تضغط أزرارًا أو تقبل/ترفض رحلات. يُحلل النص مؤقتًا وتُحفظ الحقول المنظمة فقط.",
                color = Color(0xFFB7C8D1),
                fontSize = 10.sp,
                lineHeight = 16.sp,
            )
            Text(
                "اللي بيتحفظ: ${RideOfferPrivacyPolicy.STORED_FIELDS_AR} — مش اسم الراكب ولا رقمه ولا عنوان الاستلام أو الوجهة. الملف مشفّر بمفتاح داخل الجهاز، وبيمسح أي عرض أقدم من ٢٤ ساعة.",
                color = Color(0xFF9CB0BC),
                fontSize = 10.sp,
                lineHeight = 16.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }.onFailure {
                            status = "تعذر فتح إعدادات إمكانية الوصول؛ افتح إعدادات Android يدويًا."
                        }
                    },
                ) {
                    Text("فتح إعدادات Android", fontSize = 10.sp)
                }
                TextButton(
                    onClick = {
                        enabled = isScreenReaderEnabled(context)
                        status = if (enabled) {
                            "قارئ الشاشة مفعّل. افتح تطبيق السائق لتجربة التقاط عرض حقيقي."
                        } else {
                            "لم يتم تفعيل الخدمة. لا توجد قراءة للشاشة حتى تمنح الإذن بنفسك."
                        }
                    },
                ) {
                    Text("تحديث", fontSize = 10.sp, color = Color(0xFF42E6D0))
                }
            }
            Text(status, color = Color(0xFF9CB0BC), fontSize = 9.sp, lineHeight = 14.sp)
        }
    }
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
