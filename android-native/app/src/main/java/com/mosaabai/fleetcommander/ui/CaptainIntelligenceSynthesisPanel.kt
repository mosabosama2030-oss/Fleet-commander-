package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.mosaabai.fleetcommander.intelligence.CaptainIntelligenceReport
import com.mosaabai.fleetcommander.intelligence.CaptainIntelligenceStatus

@Composable
fun CaptainIntelligenceSynthesisPanel(report: CaptainIntelligenceReport?) {
    if (report == null) return

    val statusColor = when (report.status) {
        CaptainIntelligenceStatus.PRIORITY_PROTECTED,
        CaptainIntelligenceStatus.COHERENT -> Color(0xFF42E6D0)
        CaptainIntelligenceStatus.GUARDED,
        CaptainIntelligenceStatus.BLOCKED -> Color(0xFFFFD38A)
        CaptainIntelligenceStatus.WAITING_FOR_SIGNALS -> Color(0xFF9CB0BC)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF172C39)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "تركيب القائد — توافق المحركات",
                color = Color(0xFF9CB0BC),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                report.headlineArabic,
                color = statusColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                report.summaryArabic,
                color = Color(0xFFEAF4F7),
                fontSize = 10.sp,
            )
            report.supportingSignals.forEach { signal ->
                Text("• $signal", color = Color(0xFFB7C8D1), fontSize = 9.sp)
            }
            report.cautions.forEach { caution ->
                Text("تنبيه: $caution", color = Color(0xFFFFD38A), fontSize = 9.sp)
            }
            if (report.guardApplied) {
                Text(
                    "تم تطبيق حاجز توافق؛ لم يصدر أمر قبول أو حركة آلي.",
                    color = Color(0xFFFFD38A),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
