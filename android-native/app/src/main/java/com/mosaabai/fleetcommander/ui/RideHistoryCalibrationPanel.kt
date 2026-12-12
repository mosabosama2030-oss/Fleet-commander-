package com.mosaabai.fleetcommander.ui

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
import androidx.compose.runtime.LaunchedEffect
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
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.shift.CalibrationEvidenceLevel
import com.mosaabai.fleetcommander.shift.ProviderEstimateCalibration
import com.mosaabai.fleetcommander.shift.RideHistoryCalibrationEngine
import com.mosaabai.fleetcommander.shift.RideHistoryCalibrationReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val CalibrationPanelBackground = Color(0xFF10212D)
private val CalibrationText = Color(0xFFEAF4F7)
private val CalibrationMuted = Color(0xFF9CB0BC)
private val CalibrationAccent = Color(0xFF42E6D0)

/**
 * Retrospective estimate-vs-actual feedback.
 * It reads only the existing device-local encrypted ride journal.
 * Suggestions are displayed for human review and never applied automatically.
 */
@Composable
fun RideHistoryCalibrationPanel(driverOperationsStore: DriverOperationsStore) {
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<RideHistoryCalibrationReport?>(null) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("جارٍ تحليل الرحلات المكتملة المسجلة محليًا…") }

    val refresh: () -> Unit = {
        if (!loading) {
            scope.launch {
                loading = true
                try {
                    report = withContext(Dispatchers.IO) {
                        RideHistoryCalibrationEngine.analyze(
                            driverOperationsStore.load().rideHistory
                        )
                    }
                    status = "تم تحديث المقارنة من سجل الرحلات المحلي."
                } catch (_: Exception) {
                    status = "تعذر قراءة سجل الرحلات؛ لم نغيّر أي إعداد أو هدف."
                } finally {
                    loading = false
                }
            }
        }
    }

    LaunchedEffect(driverOperationsStore) {
        refresh()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CalibrationPanelBackground),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "دقة تقديرات الربحية",
                    color = CalibrationText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
                TextButton(onClick = refresh, enabled = !loading) {
                    Text(if (loading) "جارٍ التحليل…" else "تحديث", color = CalibrationAccent, fontSize = 10.sp)
                }
            }

            val current = report
            if (current == null) {
                Text(status, color = CalibrationMuted, fontSize = 10.sp)
            } else if (current.eligibleCompletedComparisons == 0) {
                Text(
                    "لا توجد رحلات مكتملة تحتوي على تقدير سابق وصافي فعلي مكتمل. سجّل نتائج الرحلات ثم حدّث التحليل.",
                    color = CalibrationMuted,
                    fontSize = 10.sp,
                )
                Text(
                    "رحلات مكتملة مستبعدة من المقارنة: ${current.excludedCompletedRecords}",
                    color = CalibrationMuted,
                    fontSize = 9.sp,
                )
            } else {
                Text(
                    "مقارنات مكتملة صالحة: ${current.eligibleCompletedComparisons} · سجلات مكتملة غير قابلة للمقارنة: ${current.excludedCompletedRecords}",
                    color = CalibrationMuted,
                    fontSize = 9.sp,
                )
                current.providers.forEach { calibration ->
                    ProviderCalibrationRow(calibration)
                }
                Text(
                    "هذا تحليل رجعي. التصحيح المقترح لا يغيّر المحرك ولا أهدافك؛ اعتماده يحتاج قرارًا صريحًا منك.",
                    color = Color(0xFFFFD38A),
                    fontSize = 9.sp,
                )
            }
            Text(status, color = CalibrationMuted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun ProviderCalibrationRow(calibration: ProviderEstimateCalibration) {
    val providerLabel = when (calibration.provider) {
        RideLogProvider.UBER -> "Uber"
        RideLogProvider.DIDI -> "DiDi"
        RideLogProvider.INDRIVE -> "inDrive"
        RideLogProvider.OTHER -> "منصات أخرى"
    }
    val evidenceLabel = when (calibration.evidenceLevel) {
        CalibrationEvidenceLevel.INSUFFICIENT -> "عينة غير كافية"
        CalibrationEvidenceLevel.EARLY_SIGNAL -> "إشارة أولية"
        CalibrationEvidenceLevel.MODERATE_SIGNAL -> "دليل متوسط"
        CalibrationEvidenceLevel.STRONG_SIGNAL -> "دليل أقوى"
    }
    val direction = when {
        calibration.medianResidualEgp < 0.0 -> "التقدير يميل للمبالغة في الصافي"
        calibration.medianResidualEgp > 0.0 -> "التقدير يميل لتقليل الصافي"
        else -> "وسيط الانحراف يساوي صفرًا"
    }
    val suggested = calibration.suggestedCorrectionEgp?.let {
        String.format(Locale.US, "%+.2f ج.م", it)
    } ?: "لا يوجد تصحيح مقترح قبل 5 مقارنات"

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            "$providerLabel · ${calibration.sampleCount} رحلة · $evidenceLabel",
            color = CalibrationAccent,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
        )
        Text(
            "$direction · وسيط الفرق الفعلي − المتوقع: ${String.format(Locale.US, "%+.2f", calibration.medianResidualEgp)} ج.م",
            color = CalibrationText,
            fontSize = 9.sp,
        )
        Text(
            "متوسط الخطأ المطلق: ${String.format(Locale.US, "%.2f", calibration.meanAbsoluteErrorEgp)} ج.م · مبالغة: ${calibration.overestimatedCount} · تقليل: ${calibration.underestimatedCount}",
            color = CalibrationMuted,
            fontSize = 9.sp,
        )
        Text(
            "التصحيح الإرشادي غير المطبق: $suggested",
            color = Color(0xFFFFD38A),
            fontSize = 9.sp,
        )
    }
}
