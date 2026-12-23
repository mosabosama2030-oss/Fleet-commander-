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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.intelligence.DecisionEvidenceDimension
import com.mosaabai.fleetcommander.intelligence.DecisionEvidenceDimensionResult
import com.mosaabai.fleetcommander.intelligence.DecisionEvidenceDimensionStatus
import com.mosaabai.fleetcommander.intelligence.DecisionEvidenceFusionReport
import com.mosaabai.fleetcommander.intelligence.DecisionEvidenceReadiness
import java.util.Locale

private val EvidencePanelBackground = Color(0xFF10212D)
private val EvidencePanelText = Color(0xFFEAF4F7)
private val EvidencePanelMuted = Color(0xFF9CB0BC)
private val EvidencePanelAccent = Color(0xFF42E6D0)
private val EvidencePanelWarning = Color(0xFFFFD38A)
private val EvidencePanelBlocked = Color(0xFFFF8B8B)

/** Diagnostic surface only; it never gates or replaces the existing decision engines. */
@Composable
fun DecisionEvidenceFusionPanel(report: DecisionEvidenceFusionReport) {
    val readinessText = when (report.readiness) {
        DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE -> "أدلة إلزامية مفقودة أو غير صالحة"
        DecisionEvidenceReadiness.LIMITED_EVIDENCE -> "الأدلة متاحة لكن جودتها محدودة"
        DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW -> "الأدلة جاهزة لمراجعة السائق"
    }
    val readinessColor = when (report.readiness) {
        DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE -> EvidencePanelBlocked
        DecisionEvidenceReadiness.LIMITED_EVIDENCE -> EvidencePanelWarning
        DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW -> EvidencePanelAccent
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = EvidencePanelBackground),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                "طبقة دمج أدلة القرار",
                color = EvidencePanelText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                readinessText,
                color = readinessColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("مؤشر تغطية الدليل", color = EvidencePanelMuted, fontSize = 9.sp)
                Text(
                    String.format(Locale.US, "%.0f%%", report.evidenceScore * 100.0),
                    color = readinessColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            report.dimensions.forEach { dimension ->
                EvidenceDimensionRow(dimension)
            }
            if (report.missingRequiredDimensions.isNotEmpty()) {
                Text(
                    "المطلوب استكماله: " + report.missingRequiredDimensions.joinToString("، ") { it.labelArabic() },
                    color = EvidencePanelWarning,
                    fontSize = 9.sp,
                )
            }
            Text(
                "المؤشر يقيس حداثة المدخلات واكتمالها ونضج عينتها؛ ليس احتمال ربح أو دقة تنبؤ. هذه البطاقة تشخيصية فقط ولا تغيّر قرار القبول أو التحرك.",
                color = EvidencePanelMuted,
                fontSize = 8.sp,
                lineHeight = 13.sp,
            )
        }
    }
}

@Composable
private fun EvidenceDimensionRow(result: DecisionEvidenceDimensionResult) {
    val statusText = when (result.status) {
        DecisionEvidenceDimensionStatus.AVAILABLE -> "متاح"
        DecisionEvidenceDimensionStatus.MISSING -> "مفقود"
        DecisionEvidenceDimensionStatus.INVALID -> "غير صالح"
        DecisionEvidenceDimensionStatus.FUTURE -> "توقيت مستقبلي"
        DecisionEvidenceDimensionStatus.STALE -> "قديم"
    }
    val statusColor = when (result.status) {
        DecisionEvidenceDimensionStatus.AVAILABLE -> EvidencePanelAccent
        DecisionEvidenceDimensionStatus.MISSING,
        DecisionEvidenceDimensionStatus.INVALID,
        DecisionEvidenceDimensionStatus.FUTURE,
        DecisionEvidenceDimensionStatus.STALE -> EvidencePanelWarning
    }
    val age = result.ageMillis?.let { "${it / 1_000L} ث" } ?: "—"
    val requiredText = if (result.required) "إلزامي" else "اختياري"

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(modifier = Modifier.weight(1f)) {
            Text(result.dimension.labelArabic(), color = EvidencePanelText, fontSize = 9.sp)
            Text("$requiredText · عمر الدليل $age", color = EvidencePanelMuted, fontSize = 8.sp)
        }
        Text(
            "$statusText · ${String.format(Locale.US, "%.0f%%", result.score * 100.0)}",
            color = statusColor,
            fontSize = 8.sp,
        )
    }
}

private fun DecisionEvidenceDimension.labelArabic(): String = when (this) {
    DecisionEvidenceDimension.OFFER -> "العرض الحالي"
    DecisionEvidenceDimension.GPS_TELEMETRY -> "إشارة GPS"
    DecisionEvidenceDimension.SHIFT_STATE -> "حالة الشيفت والميزانية"
    DecisionEvidenceDimension.VEHICLE_PROFILE -> "تكاليف السيارة"
    DecisionEvidenceDimension.ZONE_HISTORY -> "سجل المنطقة"
    DecisionEvidenceDimension.CONFIRMED_ROUTE -> "المسار الذي أكده السائق"
}
