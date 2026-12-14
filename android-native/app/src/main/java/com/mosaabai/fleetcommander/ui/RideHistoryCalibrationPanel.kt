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
import com.mosaabai.fleetcommander.shift.RideDecisionSnapshotCalibrationEngine
import com.mosaabai.fleetcommander.shift.SnapshotCalibrationReport
import com.mosaabai.fleetcommander.shift.SnapshotProviderCalibration
import com.mosaabai.fleetcommander.shift.DecisionOutcomeCohort
import com.mosaabai.fleetcommander.shift.DecisionOutcomeIntelligenceReport
import com.mosaabai.fleetcommander.shift.OutcomeSampleMaturity
import com.mosaabai.fleetcommander.shift.RideDecisionOutcomeIntelligence
import com.mosaabai.fleetcommander.shift.ZoneOutcomeIntelligenceEngine
import com.mosaabai.fleetcommander.shift.ZoneOutcomeIntelligenceReport
import com.mosaabai.fleetcommander.shift.ZoneEvidenceMaturity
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
    var snapshotReport by remember { mutableStateOf<SnapshotCalibrationReport?>(null) }
    var outcomeReport by remember { mutableStateOf<DecisionOutcomeIntelligenceReport?>(null) }
    var zoneReport by remember { mutableStateOf<ZoneOutcomeIntelligenceReport?>(null) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("جارٍ تحليل الرحلات المكتملة المسجلة محليًا…") }

    val refresh: () -> Unit = {
        if (!loading) {
            scope.launch {
                loading = true
                try {
                    val stored = withContext(Dispatchers.IO) { driverOperationsStore.load() }
                    report = RideHistoryCalibrationEngine.analyze(stored.rideHistory)
                    snapshotReport = RideDecisionSnapshotCalibrationEngine.analyze(
                        records = stored.rideHistory,
                        snapshots = stored.decisionSnapshots,
                    )
                    outcomeReport = RideDecisionOutcomeIntelligence.analyze(
                        records = stored.rideHistory,
                        snapshots = stored.decisionSnapshots,
                    )
                    zoneReport = ZoneOutcomeIntelligenceEngine.analyze(
                        records = stored.rideHistory,
                        nowEpochMillis = System.currentTimeMillis(),
                    )
                    status = "تم تحديث التحليلين من سجل الجهاز المشفّر."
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
            snapshotReport?.let { SnapshotLinkedCalibrationSection(it) }
            outcomeReport?.let { DecisionOutcomeIntelligenceSection(it) }
            zoneReport?.let { ZoneOutcomeIntelligenceSection(it) }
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


@Composable
private fun SnapshotLinkedCalibrationSection(report: SnapshotCalibrationReport) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            "دقة التوقعات المرتبطة بعرضه الأصلي",
            color = CalibrationAccent,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
        )
        Text(
            "رحلات مكتملة: ${report.completedRecords} · مقارنات مرتبطة صالحة: ${report.eligibleComparisons}",
            color = CalibrationText,
            fontSize = 9.sp,
        )
        Text(
            "غير مربوط: ${report.unlinkedRecords} · لا توجد لقطة: ${report.missingSnapshotRecords} · ربط ملتبس: ${report.ambiguousSnapshotRecords}",
            color = CalibrationMuted,
            fontSize = 9.sp,
        )
        Text(
            "اختلاف المنصة: ${report.providerMismatchRecords} · لا يوجد صافي متوقع: ${report.missingEstimateRecords} · بيانات فعلية ناقصة: ${report.incompleteActualRecords}",
            color = CalibrationMuted,
            fontSize = 9.sp,
        )
        if (report.providers.isEmpty()) {
            Text(
                "لا توجد مقارنة مرتبطة مؤهلة بعد. اربط الرحلة بمعرّف العرض الأصلي وأكمل بيانات الصافي الفعلي.",
                color = CalibrationMuted,
                fontSize = 9.sp,
            )
        } else {
            report.providers.forEach { SnapshotProviderCalibrationRow(it) }
        }
        Text(
            "هذا القياس يستخدم لقطة التوصية الأصلية المطابقة لمعرّف العرض، ولا يغيّر قرارات القبول أو إعدادات السيارة تلقائيًا.",
            color = Color(0xFFFFD38A),
            fontSize = 9.sp,
        )
    }
}

@Composable
private fun SnapshotProviderCalibrationRow(calibration: SnapshotProviderCalibration) {
    val providerLabel = when (calibration.provider) {
        RideLogProvider.UBER -> "Uber"
        RideLogProvider.DIDI -> "DiDi"
        RideLogProvider.INDRIVE -> "inDrive"
        RideLogProvider.OTHER -> "منصات أخرى"
    }
    Text(
        "$providerLabel · ${calibration.sampleCount} مقارنة · وسيط الفرق: ${String.format(Locale.US, "%+.2f", calibration.medianResidualEgp)} ج.م · متوسط الخطأ المطلق: ${String.format(Locale.US, "%.2f", calibration.meanAbsoluteErrorEgp)} ج.م",
        color = CalibrationText,
        fontSize = 9.sp,
    )
}


@Composable
private fun DecisionOutcomeIntelligenceSection(report: DecisionOutcomeIntelligenceReport) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            "ذكاء نتائج القرارات",
            color = CalibrationAccent,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
        )
        Text(
            "سجلات الرحلات: ${report.totalRideRecords} · ربط دقيق وفريد: ${report.exactLinkedOutcomes}",
            color = CalibrationText,
            fontSize = 9.sp,
        )
        Text(
            "بلا معرّف: ${report.unlinkedOutcomes} · اللقطة مفقودة: ${report.missingSnapshotOutcomes} · ربط مكرر: ${report.ambiguousSnapshotOutcomes} · اختلاف المنصة: ${report.providerMismatchOutcomes}",
            color = CalibrationMuted,
            fontSize = 8.sp,
        )
        if (report.cohorts.isEmpty()) {
            Text(
                "لا توجد نتائج مرتبطة بلقطة قرار فريدة حتى الآن. لا يتم تخمين الربط حسب الوقت أو اسم المنصة.",
                color = CalibrationMuted,
                fontSize = 9.sp,
            )
        } else {
            report.cohorts.forEach { DecisionOutcomeCohortRow(it) }
        }
        Text(
            "مستوى العينة وصفي فقط وليس فاصل ثقة إحصائيًا. لا تُحتسب الرحلات المتروكة كدخل صفري، ولا تتغير سياسة القبول تلقائيًا.",
            color = Color(0xFFFFD38A),
            fontSize = 8.sp,
        )
    }
}

@Composable
private fun DecisionOutcomeCohortRow(cohort: DecisionOutcomeCohort) {
    val provider = when (cohort.provider) {
        RideLogProvider.UBER -> "Uber"
        RideLogProvider.DIDI -> "DiDi"
        RideLogProvider.INDRIVE -> "inDrive"
        RideLogProvider.OTHER -> "منصات أخرى"
    }
    val recommendation = when (cohort.recommendation) {
        com.mosaabai.fleetcommander.shift.ShiftRecommendation.ACCEPT -> "اقبل"
        com.mosaabai.fleetcommander.shift.ShiftRecommendation.SKIP -> "سيب"
        com.mosaabai.fleetcommander.shift.ShiftRecommendation.WAIT -> "انتظر"
        com.mosaabai.fleetcommander.shift.ShiftRecommendation.NEEDS_DATA -> "بيانات ناقصة"
        com.mosaabai.fleetcommander.shift.ShiftRecommendation.INVALID_INPUT -> "مدخل غير صالح"
    }
    val maturity = when (cohort.sampleMaturity) {
        OutcomeSampleMaturity.EXPLORATORY -> "استكشافية"
        OutcomeSampleMaturity.LIMITED -> "محدودة"
        OutcomeSampleMaturity.PROVISIONAL -> "أولية"
    }
    val agreement = cohort.actionAgreementPercent?.let {
        String.format(Locale.US, "%.1f%%", it)
    } ?: "غير قابل للقياس"
    val medianNet = cohort.medianActualNetEgp?.let {
        String.format(Locale.US, "%.2f ج.م", it)
    } ?: "غير متاح"
    val hourlyNet = cohort.meanActualNetPerHourEgp?.let {
        String.format(Locale.US, "%.2f ج.م/ساعة", it)
    } ?: "غير متاح"

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            "$provider · توصية $recommendation · ${cohort.linkedOutcomeCount} نتائج · عينة $maturity",
            color = CalibrationAccent,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
        )
        Text(
            "توافق السلوك مع التوصية: $agreement · متوافق: ${cohort.recommendationFollowedCount} · مخالف: ${cohort.recommendationOverriddenCount} · غير محسوم: ${cohort.cancelledCount}",
            color = CalibrationText,
            fontSize = 8.sp,
        )
        Text(
            "مكتمل بصافي فعلي: ${cohort.completedWithActualNetCount} · وسيط الصافي: $medianNet · متوسط صافي الساعة: $hourlyNet",
            color = CalibrationMuted,
            fontSize = 8.sp,
        )
    }
}


@Composable
private fun ZoneOutcomeIntelligenceSection(report: ZoneOutcomeIntelligenceReport) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            "ذكاء أداء المناطق من نتائجك الفعلية",
            color = CalibrationAccent,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
        )
        Text(
            "رحلات مكتملة داخل النافذة: ${report.completedRecordsInWindow} · مؤهلة للتحليل: ${report.eligibleRideCount} · مناطق قابلة للمقارنة: ${report.zones.size}",
            color = CalibrationText,
            fontSize = 9.sp,
        )
        Text(
            "منطقة غير مسجلة: ${report.missingZoneIdCount} · وقت انتظار ناقص: ${report.missingWaitTimeCount} · خارج النافذة: ${report.outsideWindowCount}",
            color = CalibrationMuted,
            fontSize = 8.sp,
        )
        if (report.zones.isEmpty()) {
            Text(
                "لا توجد بيانات كافية بعد. عند تسجيل الرحلة، أدخل منطقة بداية البحث ومدة الانتظار السابقة لقبولها. لا تُحوّل البيانات الناقصة إلى صفر.",
                color = CalibrationMuted,
                fontSize = 9.sp,
            )
        } else {
            report.zones.forEach { zone ->
                val maturity = when (zone.maturity) {
                    ZoneEvidenceMaturity.EXPLORATORY -> "استكشافية"
                    ZoneEvidenceMaturity.LIMITED -> "محدودة"
                    ZoneEvidenceMaturity.PROVISIONAL -> "أولية"
                }
                Text(
                    "${zone.zoneId} · ${zone.rideCount} رحلات · عينة $maturity",
                    color = CalibrationAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                )
                Text(
                    "صافي فعلي/ساعة: ${String.format(Locale.US, "%.2f", zone.realizedNetPerHourEgp)} ج.م · صافي/كم: ${String.format(Locale.US, "%.2f", zone.realizedNetPerKmEgp)} ج.م",
                    color = CalibrationText,
                    fontSize = 8.sp,
                )
                Text(
                    "زمن التشغيل والانتظار: ${String.format(Locale.US, "%.1f", zone.totalOnlineMinutes)} دقيقة · آخر رصد: ${zone.latestObservedAtEpochMillis}",
                    color = CalibrationMuted,
                    fontSize = 8.sp,
                )
            }
        }
        Text(
            "هذه إحصاءات وصفية من سجلّك الفعلي، وليست قياسًا للطلب الحي ولا تصدر أمر تحرك تلقائيًا.",
            color = Color(0xFFFFD38A),
            fontSize = 8.sp,
        )
    }
}
