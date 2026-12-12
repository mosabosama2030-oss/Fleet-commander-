package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.shift.RideOfferShiftAdapter
import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import com.mosaabai.fleetcommander.shift.ShiftManualEntry
import com.mosaabai.fleetcommander.shift.ShiftFareBasis
import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val LiveShiftText = Color(0xFFEAF4F7)
private val LiveShiftMuted = Color(0xFF9CB0BC)
private val LiveShiftAccent = Color(0xFF42E6D0)
private val LiveShiftWarning = Color(0xFFFFD38A)

@Composable
fun LiveShiftDecisionPanel(
    operationsStore: DriverOperationsStore,
    vehicleProfileRevision: Int
) {
    val context = LocalContext.current
    val inboxStore = remember(context) { RideOfferInboxStore(context.applicationContext) }

    var latestOffer by remember { mutableStateOf<RideOfferEvent?>(null) }
    var vehicleProfile by remember { mutableStateOf<VehicleOperatingProfile?>(null) }
    var fareBasis by remember { mutableStateOf<ShiftFareBasis?>(null) }
    var fareOverride by remember { mutableStateOf("") }
    var commission by remember { mutableStateOf("") }
    var pickupOverride by remember { mutableStateOf("") }
    var tripOverride by remember { mutableStateOf("") }
    var emptyReturn by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("") }
    var otherCost by remember { mutableStateOf("") }
    var assessment by remember { mutableStateOf<ShiftDecisionCard?>(null) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("جارٍ تحميل أحدث عرض وملف السيارة…") }

    LaunchedEffect(inboxStore, operationsStore, vehicleProfileRevision) {
        loading = true
        val inboxResult = runCatching {
            withContext(Dispatchers.IO) { inboxStore.load() }
        }
        val operationsResult = runCatching {
            withContext(Dispatchers.IO) { operationsStore.load() }
        }

        inboxResult.onSuccess { records ->
            latestOffer = records.maxByOrNull(RideOfferEvent::receivedAtEpochMillis)
        }.onFailure {
            status = "تعذر قراءة صندوق عروض الرحلات المشفر."
        }
        operationsResult.onSuccess { state ->
            vehicleProfile = state.vehicleProfile
            if (state.vehicleProfile == null) {
                status = "ملف السيارة غير مكتمل؛ أدخل إعدادات التشغيل أولًا."
            } else if (inboxResult.isSuccess) {
                status = "تم تحميل العرض وبيانات السيارة المحلية."
            }
        }.onFailure {
            status = "تعذر قراءة ملف السيارة المشفر."
        }
        loading = false

        RideOfferEventBus.events.collect { event ->
            if (latestOffer?.id != event.id) {
                latestOffer = event
                fareOverride = ""
                pickupOverride = ""
                tripOverride = ""
                emptyReturn = ""
                duration = ""
                otherCost = ""
                assessment = null
                status = "وصل عرض جديد؛ راجع البيانات وأعد التقييم."
            }
        }
    }

    fun clearAssessment() {
        assessment = null
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "قرار الرحلة الحي",
                    color = LiveShiftText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    if (loading) "تحميل…" else if (latestOffer != null) "عرض مرصود" else "بانتظار عرض",
                    color = if (latestOffer != null) LiveShiftAccent else LiveShiftWarning,
                    fontSize = 10.sp
                )
            }

            val offer = latestOffer
            if (offer == null) {
                Text(
                    "عند وصول إشعار عرض جديد من Uber أو DiDi سيظهر هنا. لا تُقرأ أوامر قبول الرحلة ولا يتم الضغط على الإشعارات.",
                    color = LiveShiftMuted,
                    fontSize = 10.sp,
                    lineHeight = 15.sp
                )
            } else {
                Text(
                    "${offer.provider.displayName} · ${offer.pickup ?: "موقع الاستلام غير ظاهر"} ← ${offer.destination ?: "الوجهة غير ظاهرة"}",
                    color = LiveShiftText,
                    fontSize = 10.sp
                )
                Text(
                    "الأجرة المرصودة: ${offer.fareAmount?.let { String.format(Locale.US, "%.2f", it) + " " + (offer.currency ?: "عملة غير محددة") } ?: "غير ظاهرة"}",
                    color = LiveShiftText,
                    fontSize = 10.sp
                )
                Text(
                    "المسافة المرصودة: ${offer.distanceKm?.let { String.format(Locale.US, "%.1f كم", it) } ?: "غير ظاهرة"} · ${distanceMeaningText(offer.distanceMeaning)}",
                    color = LiveShiftText,
                    fontSize = 10.sp
                )
                Text(
                    "وقت الإشعار: ${offer.receivedAtEpochMillis}",
                    color = LiveShiftMuted,
                    fontSize = 9.sp
                )
            }

            Text(
                "حدد أساس الأجرة. اترك التعديلات الاختيارية فارغة لاستخدام قيمة الإشعار الواضحة؛ القيم المطلوبة غير المتاحة تمنع إصدار توصية.",
                color = LiveShiftWarning,
                fontSize = 9.sp,
                lineHeight = 14.sp
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = { fareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE; clearAssessment() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (fareBasis == ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) LiveShiftAccent else Color(0xFF26384C),
                        contentColor = if (fareBasis == ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) Color(0xFF07121B) else LiveShiftText
                    )
                ) { Text("صافي السائق", fontSize = 9.sp) }
                Button(
                    onClick = { fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE; clearAssessment() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) LiveShiftAccent else Color(0xFF26384C),
                        contentColor = if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) Color(0xFF07121B) else LiveShiftText
                    )
                ) { Text("قبل العمولة", fontSize = 9.sp) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                LiveShiftField("تعديل الأجرة (اختياري)", fareOverride, Modifier.weight(1f)) { fareOverride = it; clearAssessment() }
                LiveShiftField("العمولة ٪", commission, Modifier.weight(1f)) { commission = it; clearAssessment() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                LiveShiftField("مسافة الوصول كم", pickupOverride, Modifier.weight(1f)) { pickupOverride = it; clearAssessment() }
                LiveShiftField("مسافة الرحلة كم", tripOverride, Modifier.weight(1f)) { tripOverride = it; clearAssessment() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                LiveShiftField("الرجوع الفارغ كم", emptyReturn, Modifier.weight(1f)) { emptyReturn = it; clearAssessment() }
                LiveShiftField("المدة الكلية بالدقيقة", duration, Modifier.weight(1f)) { duration = it; clearAssessment() }
            }
            LiveShiftField("تكاليف أخرى جنيه (اكتب 0 عند عدم وجودها)", otherCost) {
                otherCost = it
                clearAssessment()
            }

            Button(
                enabled = !loading && offer != null,
                onClick = {
                    val current = latestOffer
                    if (current != null) {
                        assessment = RideOfferShiftAdapter.evaluate(
                            event = current,
                            vehicleProfile = vehicleProfile,
                            manual = ShiftManualEntry(
                                fareOverrideEgp = fareOverride.parseShiftNumber(),
                                fareBasis = fareBasis,
                                commissionPercent = commission.parseShiftNumber(),
                                pickupDistanceKm = pickupOverride.parseShiftNumber(),
                                tripDistanceKm = tripOverride.parseShiftNumber(),
                                emptyReturnDistanceKm = emptyReturn.parseShiftNumber(),
                                durationMinutes = duration.parseShiftNumber(),
                                otherCostEgp = otherCost.parseShiftNumber()
                            )
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("احسب قرار العرض", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            assessment?.let { ShiftDecisionResult(it) }
            Text(status, color = LiveShiftMuted, fontSize = 9.sp)
            Text(
                "توصية حسابية محلية وليست تنفيذًا للرحلة. راجع التطبيق الأصلي واتخذ القرار بنفسك؛ لا يوجد قبول أو رفض أو نقر تلقائي.",
                color = LiveShiftWarning,
                fontSize = 9.sp,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun LiveShiftField(
    label: String,
    value: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(18)) },
        label = { Text(label, fontSize = 9.sp) },
        modifier = modifier,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}

@Composable
private fun ShiftDecisionResult(card: ShiftDecisionCard) {
    val decisionColor = when (card.recommendation) {
        ShiftRecommendation.ACCEPT -> LiveShiftAccent
        ShiftRecommendation.SKIP, ShiftRecommendation.INVALID_INPUT -> Color(0xFFFF8A8A)
        else -> LiveShiftWarning
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            card.headlineArabic,
            color = decisionColor,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Text(card.explanationArabic, color = LiveShiftText, fontSize = 10.sp, lineHeight = 15.sp)
        if (card.missingFields.isNotEmpty()) {
            Text(
                "بيانات مطلوبة: ${card.missingFields.joinToString("، ") { shiftFieldArabic(it) }}",
                color = LiveShiftWarning,
                fontSize = 9.sp
            )
        }
        if (card.invalidFields.isNotEmpty()) {
            Text(
                "بيانات غير صالحة: ${card.invalidFields.joinToString("، ") { shiftFieldArabic(it) }}",
                color = Color(0xFFFF8A8A),
                fontSize = 9.sp
            )
        }
        card.netEgp?.let { Text("صافي تقديري: ${it.moneyShift()} جنيه", color = LiveShiftText, fontSize = 10.sp) }
        card.netPerHourEgp?.let { Text("صافي الساعة: ${it.moneyShift()} جنيه", color = LiveShiftText, fontSize = 10.sp) }
        card.netPerKmEgp?.let { Text("صافي الكيلومتر: ${it.moneyShift()} جنيه", color = LiveShiftText, fontSize = 10.sp) }
        card.totalDistanceKm?.let { Text("إجمالي المسافة المحتسبة: ${it.moneyShift()} كم", color = LiveShiftText, fontSize = 10.sp) }
        if (card.provenance.isNotEmpty()) {
            Text(
                "مصادر البيانات: " + card.provenance.entries.joinToString(" · ") {
                    "${shiftFieldArabic(it.key)}: ${sourceArabic(it.value)}"
                },
                color = LiveShiftMuted,
                fontSize = 8.sp,
                lineHeight = 12.sp
            )
        }
    }
}

private fun shiftFieldArabic(field: String): String = when (field) {
    "fareEgp" -> "الأجرة"
    "fareBasis" -> "أساس الأجرة"
    "commissionPercent" -> "العمولة"
    "pickupDistanceKm" -> "مسافة الوصول"
    "tripDistanceKm" -> "مسافة الرحلة"
    "emptyReturnDistanceKm" -> "الرجوع الفارغ"
    "totalDurationMinutes" -> "المدة"
    "fuelConsumptionLitersPer100Km" -> "استهلاك الوقود"
    "fuelPriceEgpPerLiter" -> "سعر الوقود"
    "maintenanceCostEgpPerKm" -> "صيانة الكيلومتر"
    "otherCostEgp" -> "التكاليف الأخرى"
    "minimumNetPerHourEgp" -> "هدف صافي الساعة"
    "minimumNetPerKmEgp" -> "هدف صافي الكيلومتر"
    "totalDistanceKm" -> "إجمالي المسافة"
    "calculatedResult" -> "نتيجة الحساب"
    else -> field
}

private fun sourceArabic(source: ShiftInputSource): String = when (source) {
    ShiftInputSource.NOTIFICATION -> "إشعار"
    ShiftInputSource.MANUAL_ENTRY -> "إدخال يدوي"
    ShiftInputSource.VEHICLE_PROFILE -> "ملف السيارة"
    ShiftInputSource.LOCAL_HISTORY -> "سجل محلي"
    ShiftInputSource.DERIVED -> "مشتق"
}

private fun distanceMeaningText(meaning: RideDistanceMeaning): String = when (meaning) {
    RideDistanceMeaning.UNKNOWN -> "معنى المسافة غير محدد"
    RideDistanceMeaning.TO_PICKUP -> "إلى نقطة الاستلام"
    RideDistanceMeaning.TRIP -> "مسافة الرحلة"
}

private fun String.parseShiftNumber(): Double? {
    if (isBlank()) return null
    val normalized = map { char ->
        when (char) {
            in '٠'..'٩' -> '0' + (char - '٠')
            in '۰'..'۹' -> '0' + (char - '۰')
            '٫', ',' -> '.'
            else -> char
        }
    }.joinToString("").trim()
    return normalized.toDoubleOrNull() ?: Double.NaN
}

private fun Double.moneyShift(): String = String.format(Locale.US, "%.2f", this)
