package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import com.mosaabai.fleetcommander.core.RideOutcome
import com.mosaabai.fleetcommander.core.RideOutcomeRules
import com.mosaabai.fleetcommander.core.ShiftEarningsInsightsPolicy
import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.notifications.RideProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun ShiftEarningsPanel(
    sessions: List<ShiftSession>,
    outcomes: List<RideOutcome>,
    enabled: Boolean,
    onSaveOutcome: (RideOutcome, (Boolean) -> Unit) -> Unit,
) {
    val activeShift = sessions.singleOrNull { it.endedAtEpochMillis == null }
    val selectedShift = activeShift ?: sessions.maxByOrNull { it.startedAtEpochMillis }
    val now = System.currentTimeMillis()
    val selectedOutcomes = remember(outcomes, selectedShift?.id) {
        outcomes.filter { it.shiftId == selectedShift?.id }
            .sortedWith(compareByDescending<RideOutcome> { it.completedAtEpochMillis }.thenByDescending { it.id })
    }
    val summary = remember(sessions, outcomes, now, selectedShift?.id) {
        selectedShift?.let { selected ->
            ShiftEarningsInsightsPolicy.summarize(sessions, outcomes, now)
                .shiftsNewestFirst.firstOrNull { it.shiftId == selected.id }
        }
    }

    var dialogVisible by remember { mutableStateOf(false) }
    var dialogShiftId by remember { mutableStateOf<String?>(null) }
    var provider by remember { mutableStateOf(RideProvider.UBER) }
    var payout by remember { mutableStateOf("") }
    var distance by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("") }
    var expenses by remember { mutableStateOf("0") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "سجل دخل الرحلات المكتملة",
                color = Color(0xFFEAF4F7),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                when {
                    activeShift == null && selectedShift == null -> "ابدأ شيفتًا أولًا لتسجيل نتائج الرحلات."
                    activeShift == null -> "لا يوجد شيفت مفتوح. يعرض هذا القسم آخر شيفت محفوظ."
                    activeShift.pauseStartedAtEpochMillis != null -> "الشيفت في استراحة. استأنفه قبل تسجيل رحلة جديدة."
                    else -> "الشيفت الحالي: يمكن تسجيل الرحلة بعد انتهائها وظهور مستحق السائق."
                },
                color = Color(0xFFB7C8D1),
                fontSize = 10.sp,
            )

            if (summary != null) {
                EarningsMetric("الرحلات المسجلة", summary.rideCount.toString())
                EarningsMetric("مستحق السائق بعد خصم المنصة", money(summary.driverPayoutTotalEgp) + " ج")
                EarningsMetric("المصاريف الإضافية المدخلة", money(summary.additionalExpensesTotalEgp) + " ج")
                EarningsMetric("الرصيد قبل الوقود والصيانة", money(summary.balanceBeforeFuelAndWearEgp) + " ج")
                EarningsMetric("المسافة الفعلية المسجلة", number(summary.actualDistanceTotalKm) + " كم")
                EarningsMetric("وقت الرحلات المسجل", number(summary.actualTripDurationTotalMinutes) + " دقيقة")
                summary.payoutPerActiveShiftHourEgp?.let {
                    EarningsMetric("المستحق لكل ساعة شيفت فعلية", money(it) + " ج/ساعة")
                }
                if (selectedOutcomes.isNotEmpty()) {
                    Text("آخر الرحلات المسجلة", color = Color(0xFF42E6D0), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    selectedOutcomes.take(5).forEach { outcome ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${outcome.provider.displayName} · ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(outcome.completedAtEpochMillis))}",
                                color = Color(0xFFB7C8D1),
                                fontSize = 9.sp,
                            )
                            Text(
                                "${money(outcome.driverPayoutEgp)} ج · ${number(outcome.actualDistanceKm)} كم",
                                color = Color(0xFFEAF4F7),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            } else {
                Text("لا توجد نتائج رحلات مسجلة لهذا الشيفت بعد.", color = Color(0xFFB7C8D1), fontSize = 10.sp)
            }

            Text(
                "الرصيد المعروض = مستحق السائق − المصاريف الإضافية التي أدخلتها فقط. لا يخصم الوقود أو استهلاك السيارة، لذلك ليس صافي الربح.",
                color = Color(0xFFFFD38A),
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
            Text(
                "التسجيل يدوي من تفاصيل الرحلة المكتملة. يعتمد وقت الانتهاء على ساعة الجهاز عند الحفظ، لذلك سجّل الرحلة فور انتهائها. لا نسحب الدخل من Uber أو DiDi، ولا نستخدم GPS.",
                color = Color(0xFF9CB0BC),
                fontSize = 9.sp,
            )

            Button(
                onClick = {
                    provider = RideProvider.UBER
                    payout = ""
                    distance = ""
                    duration = ""
                    expenses = "0"
                    error = null
                    dialogShiftId = activeShift?.id
                    dialogVisible = true
                },
                enabled = enabled && activeShift != null &&
                    activeShift.pauseStartedAtEpochMillis == null && !saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("تسجيل رحلة مكتملة")
            }
        }
    }

    if (dialogVisible && activeShift != null && dialogShiftId == activeShift.id) {
        AlertDialog(
            onDismissRequest = { if (!saving) dialogVisible = false },
            title = { Text("تسجيل نتيجة رحلة مكتملة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("المبلغ هو المستحق الذي وصل للسائق بعد خصم المنصة، وليس السعر الإجمالي قبل العمولة.", fontSize = 10.sp)
                    Text("أدخل إجمالي الكيلومترات التي قطعتها من التحرك لاستلام الراكب حتى نهاية التوصيل.", color = Color(0xFFB7C8D1), fontSize = 9.sp)
                    Text("احسب المدة من قبول الطلب حتى إكمال التوصيل، دون وقت انتظارك الشخصي بعد انتهاء الرحلة.", color = Color(0xFFB7C8D1), fontSize = 9.sp)
                    Text("سجّل فور انتهاء الرحلة؛ وقت الانتهاء المسجل هو ساعة الجهاز عند الحفظ.", color = Color(0xFFFFD38A), fontSize = 9.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { provider = RideProvider.UBER },
                            enabled = !saving && provider != RideProvider.UBER,
                            modifier = Modifier.weight(1f),
                        ) { Text("Uber") }
                        Button(
                            onClick = { provider = RideProvider.DIDI },
                            enabled = !saving && provider != RideProvider.DIDI,
                            modifier = Modifier.weight(1f),
                        ) { Text("DiDi") }
                    }
                    OutcomeField("مستحق السائق بعد الخصم (جنيه)", payout, { payout = it }, !saving)
                    OutcomeField("إجمالي المسافة الفعلية كم", distance, { distance = it }, !saving)
                    OutcomeField("مدة الرحلة الفعلية بالدقائق", duration, { duration = it }, !saving)
                    OutcomeField("مصاريف إضافية لهذه الرحلة (جنيه)", expenses, { expenses = it }, !saving)
                    if (error != null) {
                        Text(error.orEmpty(), color = Color(0xFFFF9A9A), fontSize = 10.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = enabled && !saving,
                    onClick = {
                        if (activeShift.pauseStartedAtEpochMillis != null) {
                            error = "لا يمكن تسجيل رحلة أثناء استراحة الشيفت. استأنف الشيفت أولًا."
                        } else {
                        val parsedPayout = LocalizedDecimalInput.parse(payout)
                        val parsedDistance = LocalizedDecimalInput.parse(distance)
                        val parsedDuration = LocalizedDecimalInput.parse(duration)
                        val parsedExpenses = LocalizedDecimalInput.parse(expenses)
                        if (parsedPayout == null || parsedDistance == null ||
                            parsedDuration == null || parsedExpenses == null
                        ) {
                            error = "أدخل قيمًا رقمية صحيحة في كل الحقول. أدخل صفرًا صراحةً للمصاريف غير الموجودة."
                        } else {
                            val outcome = RideOutcome(
                                id = UUID.randomUUID().toString(),
                                shiftId = activeShift.id,
                                provider = provider,
                                completedAtEpochMillis = System.currentTimeMillis(),
                                driverPayoutEgp = parsedPayout,
                                actualDistanceKm = parsedDistance,
                                actualDurationMinutes = parsedDuration,
                                additionalExpenseEgp = parsedExpenses,
                            )
                            try {
                                RideOutcomeRules.validate(outcome, activeShift)
                                saving = true
                                error = null
                                onSaveOutcome(outcome) { saved ->
                                    saving = false
                                    if (saved) {
                                        dialogVisible = false
                                        payout = ""
                                        distance = ""
                                        duration = ""
                                        expenses = "0"
                                    } else {
                                        error = "تعذر حفظ الرحلة محليًا. لم نضفها إلى السجل."
                                    }
                                }
                            } catch (validation: IllegalArgumentException) {
                                error = validation.message ?: "راجع القيم المدخلة."
                            }
                        }
                        }
                    },
                ) {
                    Text(if (saving) "جارٍ الحفظ…" else "حفظ الرحلة")
                }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { dialogVisible = false }) {
                    Text("إلغاء")
                }
            },
        )
    }
}

@Composable
private fun OutcomeField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 9.sp) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

private fun money(value: Double): String = String.format(Locale.US, "%.2f", value)
private fun number(value: Double): String = String.format(Locale.US, "%.1f", value)


@Composable
private fun EarningsMetric(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color(0xFFB7C8D1), fontSize = 10.sp)
        Text(value, color = Color(0xFFEAF4F7), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}
