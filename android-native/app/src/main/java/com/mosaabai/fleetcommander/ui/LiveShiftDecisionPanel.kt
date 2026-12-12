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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.shift.RideOfferShiftFactMapper
import com.mosaabai.fleetcommander.shift.ShiftDecisionSession
import com.mosaabai.fleetcommander.shift.ShiftDecisionSessionState
import com.mosaabai.fleetcommander.shift.ShiftDataQualityAnalyzer
import com.mosaabai.fleetcommander.shift.ShiftDataQualityReport
import com.mosaabai.fleetcommander.shift.ShiftDataReadiness
import com.mosaabai.fleetcommander.shift.ShiftFareBasis
import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.ShiftOperationalFacts
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import com.mosaabai.fleetcommander.shift.SourcedValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.util.Locale

private const val LIVE_SIGNAL_WINDOW_MILLIS = 120_000L
private val DecisionPanelBackground = Color(0xFF10212D)
private val DecisionText = Color(0xFFEAF4F7)
private val DecisionMuted = Color(0xFF9CB0BC)
private val DecisionAccent = Color(0xFF42E6D0)

/**
 * Connects the encrypted notification inbox and event bus to the local decision
 * session and Compose UI. Restored events are history only; a live estimate is
 * shown only for a newly delivered event within the local freshness window.
 */
@Composable
fun LiveShiftDecisionPanel(
    driverOperationsStore: DriverOperationsStore,
    vehicleProfileRevision: Int,
) {
    val context = LocalContext.current
    val inboxStore = remember(context) { RideOfferInboxStore(context.applicationContext) }

    var currentOffer by remember { mutableStateOf<RideOfferEvent?>(null) }
    var isLiveSignal by remember { mutableStateOf(false) }
    var panelStatus by remember { mutableStateOf("بانتظار إشعار عرض جديد من تطبيق السائق.") }
    var vehicleProfile by remember { mutableStateOf<VehicleOperatingProfile?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var decisionState by remember { mutableStateOf(ShiftDecisionSessionState()) }
    var qualityReport by remember { mutableStateOf<ShiftDataQualityReport?>(null) }
    val decisionSession = remember { ShiftDecisionSession() }
    var processedOfferId by remember { mutableStateOf<String?>(null) }

    var fareOverride by remember { mutableStateOf("") }
    var fareBasis by remember { mutableStateOf<ShiftFareBasis?>(null) }
    var commissionPercent by remember { mutableStateOf("") }
    var pickupDistance by remember { mutableStateOf("") }
    var tripDistance by remember { mutableStateOf("") }
    var emptyReturnDistance by remember { mutableStateOf("") }
    var durationMinutes by remember { mutableStateOf("") }
    var otherCosts by remember { mutableStateOf("") }

    LaunchedEffect(driverOperationsStore, vehicleProfileRevision) {
        runCatching {
            withContext(Dispatchers.IO) { driverOperationsStore.load().vehicleProfile }
        }.onSuccess {
            vehicleProfile = it
        }.onFailure {
            vehicleProfile = null
            panelStatus = "تعذر تحميل ملف السيارة؛ لن نفترض قيمًا بديلة."
        }
    }

    LaunchedEffect(inboxStore) {
        val storedLatest = runCatching {
            withContext(Dispatchers.IO) {
                inboxStore.load().maxByOrNull { it.receivedAtEpochMillis }
            }
        }.getOrNull()
        if (currentOffer == null && storedLatest != null) {
            currentOffer = storedLatest
            isLiveSignal = false
            panelStatus = "آخر عرض محفوظ فقط؛ انتظر إشعارًا جديدًا لتقييم حي."
        }

        RideOfferEventBus.events.collect { event ->
            if (currentOffer?.id != event.id) {
                fareOverride = ""
                fareBasis = null
                commissionPercent = ""
                pickupDistance = ""
                tripDistance = ""
                emptyReturnDistance = ""
                durationMinutes = ""
                otherCosts = ""
                processedOfferId = null
                decisionState = ShiftDecisionSessionState()
                qualityReport = null
            }
            currentOffer = event
            isLiveSignal = isWithinFreshnessWindow(event.receivedAtEpochMillis)
            panelStatus = if (isLiveSignal) {
                "وصل إشعار حديث؛ تحقق من بقاء العرض ظاهرًا داخل تطبيق السائق."
            } else {
                "الإشارة أقدم من نافذة الحداثة المحلية؛ لا تستخدمها كتوصية حالية."
            }
        }
    }

    LaunchedEffect(currentOffer?.id, isLiveSignal) {
        val offer = currentOffer ?: return@LaunchedEffect
        if (!isLiveSignal) {
            decisionState = decisionSession.clear()
            processedOfferId = null
            return@LaunchedEffect
        }
        val expiresAt = offer.receivedAtEpochMillis + LIVE_SIGNAL_WINDOW_MILLIS
        val remaining = (expiresAt - System.currentTimeMillis()).coerceAtLeast(0L)
        if (remaining > 0L) delay(remaining)
        if (currentOffer?.id == offer.id) {
            isLiveSignal = false
            decisionState = decisionSession.clear()
            processedOfferId = null
            panelStatus = "انتهت نافذة الحداثة المحلية؛ انتظر إشعارًا حديثًا جديدًا."
        }
    }

    LaunchedEffect(
        currentOffer, isLiveSignal, vehicleProfile, fareOverride, fareBasis,
        commissionPercent, pickupDistance, tripDistance, emptyReturnDistance,
        durationMinutes, otherCosts,
    ) {
        val offer = currentOffer ?: return@LaunchedEffect
        if (!isLiveSignal) return@LaunchedEffect

        val operations = ShiftOperationalFacts(
            fareManualOverrideEgp = manualNumber(fareOverride),
            fareBasis = fareBasis?.let { SourcedValue(it, ShiftInputSource.MANUAL_ENTRY) }
                ?: SourcedValue(null, null),
            commissionPercent = manualNumber(commissionPercent),
            pickupDistanceManualKm = manualNumber(pickupDistance),
            tripDistanceManualKm = manualNumber(tripDistance),
            emptyReturnDistanceKm = manualNumber(emptyReturnDistance),
            durationManualMinutes = manualNumber(durationMinutes),
            fuelConsumptionLitersPer100Km = profileNumber(vehicleProfile?.fuelConsumptionLitersPer100Km),
            fuelPriceEgpPerLiter = profileNumber(vehicleProfile?.fuelPriceEgpPerLiter),
            maintenanceCostEgpPerKm = profileNumber(vehicleProfile?.maintenanceCostEgpPerKm),
            otherCostEgp = manualNumber(otherCosts),
            minimumNetPerHourEgp = profileNumber(vehicleProfile?.minimumNetPerHourEgp),
            minimumNetPerKmEgp = profileNumber(vehicleProfile?.minimumNetPerKmEgp),
        )
        val notificationFacts = RideOfferShiftFactMapper.map(offer)

        val nextState = if (processedOfferId != offer.id) {
            processedOfferId = offer.id
            decisionSession.onOfferReceived(
                notificationFacts,
                operations,
                offer.receivedAtEpochMillis.coerceAtLeast(0L),
            )
        } else {
            decisionSession.onOperatingFactsChanged(operations)
        }
        decisionState = nextState
        qualityReport = nextState.decisionCard?.let { card ->
            ShiftDataQualityAnalyzer.analyze(notificationFacts, operations, card)
        }
    }

    val offer = currentOffer
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = DecisionPanelBackground),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("قرار الرحلة الحي", color = DecisionText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    if (isLiveSignal) "إشارة حديثة" else "لا يوجد عرض حي",
                    color = if (isLiveSignal) DecisionAccent else Color(0xFFFFD38A),
                    fontSize = 10.sp,
                )
            }

            if (offer == null) {
                Text("عند وصول إشعار رحلة من Uber أو DiDi سيظهر التقييم هنا.", color = DecisionMuted, fontSize = 11.sp)
            } else {
                val fareText = offer.fareAmount?.let {
                    String.format(Locale.US, "%.2f", it) + " " + (offer.currency ?: "عملة غير محددة")
                } ?: "غير متاح"
                val distanceText = offer.distanceKm?.let {
                    String.format(Locale.US, "%.1f كم", it)
                } ?: "غير متاحة"
                Text(
                    offer.provider.displayName + " · " +
                        (offer.pickup ?: "مكان الانطلاق غير ظاهر") + " ← " +
                        (offer.destination ?: "الوجهة غير ظاهرة"),
                    color = DecisionText,
                    fontSize = 10.sp,
                )
                Text("السعر المستخرج: " + fareText + " · المسافة: " + distanceText, color = DecisionMuted, fontSize = 10.sp)
            }

            if (isLiveSignal && decisionState.decisionCard != null) {
                val result = decisionState.decisionCard!!
                val resultColor = when (result.recommendation) {
                    ShiftRecommendation.ACCEPT -> Color(0xFF8FE6C0)
                    ShiftRecommendation.WAIT -> Color(0xFFFFD38A)
                    ShiftRecommendation.SKIP -> Color(0xFFFF8D9B)
                    ShiftRecommendation.NEEDS_DATA, ShiftRecommendation.INVALID_INPUT -> Color(0xFFFFC27A)
                }
                Text(
                    result.headlineArabic,
                    color = resultColor,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Start,
                )
                Text(result.explanationArabic, color = DecisionText, fontSize = 10.sp)

                qualityReport?.let { quality ->
                    val ready = quality.readiness == ShiftDataReadiness.READY_FOR_DRIVER_REVIEW
                    Text(
                        "اكتمال المدخلات: ${quality.completenessPercent}% " +
                            "(${quality.completeFieldCount}/${quality.requiredFieldCount})",
                        color = if (ready) Color(0xFF8FE6C0) else Color(0xFFFFD38A),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (ready) "البيانات مكتملة حسابيًا؛ المراجعة البشرية ما زالت مطلوبة."
                        else "التقييم محجوب حتى استكمال المدخلات وتصحيح القيم.",
                        color = if (ready) DecisionMuted else Color(0xFFFFD38A),
                        fontSize = 9.sp,
                    )
                    quality.caveats.take(4).forEach { caveat ->
                        Text("• " + caveat, color = DecisionMuted, fontSize = 9.sp)
                    }
                }
                if (result.netEgp != null) {
                    Text(
                        "الصافي: " + money(result.netEgp) + " ج.م · الساعة: " +
                            money(result.netPerHourEgp) + " ج.م · الكيلومتر: " +
                            money(result.netPerKmEgp) + " ج.م",
                        color = DecisionAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "المسافة المحسوبة: " +
                            (result.totalDistanceKm?.let { String.format(Locale.US, "%.1f كم", it) } ?: "غير محددة"),
                        color = DecisionMuted,
                        fontSize = 10.sp,
                    )
                }
                if (result.missingFields.isNotEmpty()) {
                    Text(
                        "بيانات مطلوبة: " + result.missingFields.joinToString("، ") { fieldArabicName(it) },
                        color = Color(0xFFFFD38A),
                        fontSize = 10.sp,
                    )
                }
                if (result.invalidFields.isNotEmpty()) {
                    Text(
                        "راجع القيم: " + result.invalidFields.joinToString("، ") { fieldArabicName(it) },
                        color = Color(0xFFFF8D9B),
                        fontSize = 10.sp,
                    )
                }
                if (result.provenance.isNotEmpty()) {
                    val sources = result.provenance.entries.joinToString(" · ") {
                        fieldArabicName(it.key) + ": " + sourceArabicName(it.value)
                    }
                    Text("مصادر البيانات: " + sources, color = DecisionMuted, fontSize = 9.sp)
                }
                Text(
                    "التوصية تقديرية فقط. تحقق من بقاء العرض ظاهرًا واتخذ القرار بنفسك داخل تطبيق السائق.",
                    color = Color(0xFFFFD38A),
                    fontSize = 9.sp,
                )
            } else if (offer != null && !isLiveSignal) {
                Text(
                    "آخر إشعار محفوظ للرجوع إليه فقط؛ لا نصدر توصية قبول أو رفض من سجل قديم.",
                    color = Color(0xFFFFD38A),
                    fontSize = 10.sp,
                )
            }

            Text(panelStatus, color = DecisionMuted, fontSize = 9.sp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "إخفاء مدخلات التقييم" else "إعداد بيانات التقييم", color = DecisionAccent, fontSize = 10.sp)
                }
                if (isLiveSignal && offer != null) {
                    TextButton(
                        onClick = {
                            decisionState = decisionSession.dismissCurrentOffer(offer.id)
                            isLiveSignal = false
                            panelStatus = "تم إخفاء بطاقة التقييم فقط؛ لم يحدث أي إجراء على الرحلة."
                        },
                    ) {
                        Text("إخفاء العرض", color = Color(0xFFFFD38A), fontSize = 10.sp)
                    }
                }
            }

            if (expanded) {
                Text("أساس السعر", color = DecisionText, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Button(
                        onClick = { fareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (fareBasis == ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) DecisionAccent else Color(0xFF253B49),
                            contentColor = if (fareBasis == ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) Color(0xFF07121B) else DecisionText,
                        ),
                    ) { Text("صافي السائق بعد العمولة", fontSize = 9.sp) }
                    Button(
                        onClick = { fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) DecisionAccent else Color(0xFF253B49),
                            contentColor = if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) Color(0xFF07121B) else DecisionText,
                        ),
                    ) { Text("السعر قبل العمولة", fontSize = 9.sp) }
                }
                Text(
                    "املأ المسافات والوقت والتكاليف غير الظاهرة بوضوح. اكتب 0 فقط عندما تكون متأكدًا أن التكلفة صفر.",
                    color = DecisionMuted,
                    fontSize = 9.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    DecisionNumberField("سعر بديل (ج.م)", fareOverride, { fareOverride = it }, Modifier.weight(1f))
                    DecisionNumberField("العمولة ٪", commissionPercent, { commissionPercent = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    DecisionNumberField("الوصول كم", pickupDistance, { pickupDistance = it }, Modifier.weight(1f))
                    DecisionNumberField("الرحلة كم", tripDistance, { tripDistance = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    DecisionNumberField("الرجوع الفارغ كم", emptyReturnDistance, { emptyReturnDistance = it }, Modifier.weight(1f))
                    DecisionNumberField("الوقت دقيقة", durationMinutes, { durationMinutes = it }, Modifier.weight(1f))
                }
                DecisionNumberField(
                    "تكاليف أخرى (ج.م؛ اكتب 0 إن لم توجد)",
                    otherCosts,
                    { otherCosts = it },
                    Modifier.fillMaxWidth(),
                )
                Text(
                    if (vehicleProfile == null) {
                        "ملف السيارة غير محفوظ أو غير متاح. أدخل الوقود والصيانة وأهداف الربحية في قسم ملف تشغيل السيارة."
                    } else {
                        "تُحمّل افتراضات الوقود والصيانة وأهداف الربحية من ملف السيارة المحلي."
                    },
                    color = DecisionMuted,
                    fontSize = 9.sp,
                )
            }
        }
    }
}

@Composable
private fun DecisionNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label, fontSize = 9.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp),
    )
}

private fun manualNumber(text: String): SourcedValue<Double> {
    if (text.isBlank()) return SourcedValue(null, null)
    val parsed = text.trim().replace(',', '.').toDoubleOrNull() ?: Double.NaN
    return SourcedValue(parsed, ShiftInputSource.MANUAL_ENTRY)
}

private fun profileNumber(value: Double?): SourcedValue<Double> =
    if (value == null) SourcedValue(null, null)
    else SourcedValue(value, ShiftInputSource.VEHICLE_PROFILE)

private fun isWithinFreshnessWindow(receivedAtEpochMillis: Long): Boolean {
    val age = System.currentTimeMillis() - receivedAtEpochMillis
    return age in 0L..LIVE_SIGNAL_WINDOW_MILLIS
}

private fun money(value: Double?): String =
    value?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f", it) } ?: "—"

private fun fieldArabicName(field: String): String = when (field) {
    "fareEgp" -> "السعر"
    "fareBasis" -> "نوع السعر"
    "commissionPercent" -> "العمولة"
    "pickupDistanceKm" -> "مسافة الوصول"
    "tripDistanceKm" -> "مسافة الرحلة"
    "emptyReturnDistanceKm" -> "الرجوع الفارغ"
    "totalDurationMinutes" -> "الوقت"
    "fuelConsumptionLitersPer100Km" -> "استهلاك الوقود"
    "fuelPriceEgpPerLiter" -> "سعر الوقود"
    "maintenanceCostEgpPerKm" -> "الصيانة لكل كم"
    "otherCostEgp" -> "تكاليف أخرى"
    "minimumNetPerHourEgp" -> "هدف الساعة"
    "minimumNetPerKmEgp" -> "هدف الكيلومتر"
    "totalDistanceKm" -> "إجمالي المسافة"
    "calculatedResult" -> "الحساب النهائي"
    else -> field
}

private fun sourceArabicName(source: ShiftInputSource): String = when (source) {
    ShiftInputSource.NOTIFICATION -> "الإشعار"
    ShiftInputSource.MANUAL_ENTRY -> "إدخال يدوي"
    ShiftInputSource.VEHICLE_PROFILE -> "ملف السيارة"
    ShiftInputSource.LOCAL_HISTORY -> "السجل المحلي"
    ShiftInputSource.DERIVED -> "محسوب"
}
