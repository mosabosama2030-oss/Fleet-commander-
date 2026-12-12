package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.shift.LiveShiftManualInputs
import com.mosaabai.fleetcommander.shift.RideOfferShiftAdapter
import com.mosaabai.fleetcommander.shift.ShiftDecisionSession
import com.mosaabai.fleetcommander.shift.ShiftDecisionSessionState
import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import com.mosaabai.fleetcommander.shift.ShiftSessionStatus
import com.mosaabai.fleetcommander.shift.ShiftFareBasis
import com.mosaabai.fleetcommander.shift.SourcedValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val LiveShiftText = Color(0xFFEAF4F7)
private val LiveShiftMuted = Color(0xFF9CB0BC)
private val LiveShiftAccent = Color(0xFF42E6D0)
private val LiveShiftWarning = Color(0xFFFFD38A)
private val LiveShiftDanger = Color(0xFFFF8A8A)

/**
 * Live screen binding: notification inbox + event stream + encrypted vehicle
 * profile -> source-aware coordinator -> in-memory decision session.
 */
@Composable
fun LiveShiftDecisionPanel(
    operationsStore: DriverOperationsStore,
    profileRevision: Int
) {
    val context = LocalContext.current
    val inboxStore = remember(context) { RideOfferInboxStore(context.applicationContext) }
    var latestOffer by remember { mutableStateOf<RideOfferEvent?>(null) }
    var vehicleProfile by remember { mutableStateOf<VehicleOperatingProfile?>(null) }
    var profileLoadFailed by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(inboxStore) {
        runCatching {
            withContext(Dispatchers.IO) {
                inboxStore.load().maxByOrNull { it.receivedAtEpochMillis }
            }
        }.onSuccess {
            latestOffer = it
        }
        RideOfferEventBus.events.collect { event ->
            latestOffer = event
        }
    }

    LaunchedEffect(operationsStore, profileRevision) {
        runCatching {
            withContext(Dispatchers.IO) { operationsStore.load().vehicleProfile }
        }.onSuccess { profile ->
            vehicleProfile = profile
            profileLoadFailed = false
        }.onFailure {
            profileLoadFailed = true
        }
    }

    var fareOverride by remember(latestOffer?.id) { mutableStateOf("") }
    var fareBasis by remember(latestOffer?.id) { mutableStateOf<ShiftFareBasis?>(null) }
    var commissionPercent by remember(latestOffer?.id) { mutableStateOf("") }
    var pickupDistanceOverride by remember(latestOffer?.id) { mutableStateOf("") }
    var tripDistanceOverride by remember(latestOffer?.id) { mutableStateOf("") }
    var emptyReturnDistance by remember(latestOffer?.id) { mutableStateOf("") }
    var durationMinutes by remember(latestOffer?.id) { mutableStateOf("") }
    var otherCosts by remember(latestOffer?.id) { mutableStateOf("") }

    val manualInputs = remember(
        latestOffer?.id,
        fareOverride,
        fareBasis,
        commissionPercent,
        pickupDistanceOverride,
        tripDistanceOverride,
        emptyReturnDistance,
        durationMinutes,
        otherCosts
    ) {
        LiveShiftManualInputs(
            fareOverrideEgp = manualShiftNumber(fareOverride),
            fareBasis = SourcedValue(
                fareBasis,
                if (fareBasis != null) ShiftInputSource.MANUAL_ENTRY else null
            ),
            commissionPercent = manualShiftNumber(commissionPercent),
            pickupDistanceKm = manualShiftNumber(pickupDistanceOverride),
            tripDistanceKm = manualShiftNumber(tripDistanceOverride),
            emptyReturnDistanceKm = manualShiftNumber(emptyReturnDistance),
            durationMinutes = manualShiftNumber(durationMinutes),
            otherCostEgp = manualShiftNumber(otherCosts)
        )
    }
    val operationalFacts = remember(vehicleProfile, manualInputs) {
        RideOfferShiftAdapter.operationalFacts(vehicleProfile, manualInputs)
    }

    val decisionSession = remember { ShiftDecisionSession() }
    var decisionState by remember { mutableStateOf(decisionSession.currentState()) }
    val lastEvaluatedOffer = remember { mutableStateOf<RideOfferEvent?>(null) }

    LaunchedEffect(latestOffer, operationalFacts) {
        val event = latestOffer ?: return@LaunchedEffect
        val notificationFacts = RideOfferShiftAdapter.notificationFacts(event)
        val previousOffer = lastEvaluatedOffer.value
        val current = decisionSession.currentState()

        if (previousOffer != event) {
            if (current.status == ShiftSessionStatus.DISMISSED && current.offerId == event.id) {
                lastEvaluatedOffer.value = event
                decisionState = current
                return@LaunchedEffect
            }
            decisionState = decisionSession.onOfferReceived(
                notification = notificationFacts,
                operations = operationalFacts,
                receivedAtEpochMillis = event.receivedAtEpochMillis
            )
            lastEvaluatedOffer.value = event
        } else {
            decisionState = decisionSession.onOperatingFactsChanged(operationalFacts)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "قرار الرحلة الحي",
                        color = LiveShiftText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        when {
                            profileLoadFailed -> "تعذر تحميل إعدادات السيارة المحفوظة"
                            vehicleProfile == null -> "أكمل ملف السيارة حتى تُحسب تكلفة التشغيل"
                            latestOffer == null -> "في انتظار عرض جديد من Uber أو DiDi"
                            else -> "تقييم محلي من بيانات الإشعار وملف السيارة ومدخلاتك"
                        },
                        color = LiveShiftMuted,
                        fontSize = 9.sp
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "إخفاء المدخلات" else "مدخلات القرار", color = LiveShiftAccent, fontSize = 10.sp)
                }
            }

            latestOffer?.let { offer ->
                Text(
                    text = buildString {
                        append(offer.provider.displayName)
                        offer.pickup?.let { append(" · $it") }
                        offer.destination?.let { append(" ← $it") }
                    },
                    color = LiveShiftText,
                    fontSize = 10.sp
                )
                Text(
                    text = buildString {
                        append("الأجرة المكتشفة: ")
                        append(
                            if (offer.fareAmount != null && offer.currency == "EGP") {
                                "${offer.fareAmount} جنيه"
                            } else {
                                "غير مؤكدة بالجنيه المصري"
                            }
                        )
                        append(" · المسافة: ")
                        append(offer.distanceKm?.let { "$it كم" } ?: "غير متاحة")
                        append(" · معنى المسافة: ")
                        append(
                            when (offer.distanceMeaning.name) {
                                "TO_PICKUP" -> "إلى الراكب"
                                "TRIP" -> "مسافة الرحلة"
                                else -> "غير محدد"
                            }
                        )
                    },
                    color = LiveShiftMuted,
                    fontSize = 9.sp
                )
            } ?: Text(
                "لم يصل عرض رحلة بعد. فعّل إذن قراءة الإشعارات من لوحة الإشعارات أعلاه.",
                color = LiveShiftWarning,
                fontSize = 10.sp
            )

            decisionState.decisionCard?.let { card ->
                val decisionColor = when (card.recommendation) {
                    ShiftRecommendation.ACCEPT -> LiveShiftAccent
                    ShiftRecommendation.SKIP, ShiftRecommendation.INVALID_INPUT -> LiveShiftDanger
                    else -> LiveShiftWarning
                }
                Text(
                    card.headlineArabic,
                    color = decisionColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(card.explanationArabic, color = LiveShiftText, fontSize = 10.sp, lineHeight = 15.sp)
                if (card.netEgp != null) {
                    Text(
                        "الصافي التقديري: ${card.netEgp.moneyEgp()} جنيه",
                        color = LiveShiftText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        "صافي الساعة: ${card.netPerHourEgp?.moneyEgp() ?: "—"} · صافي الكيلومتر: ${card.netPerKmEgp?.moneyEgp() ?: "—"} · إجمالي المسافة: ${card.totalDistanceKm?.moneyEgp() ?: "—"} كم",
                        color = LiveShiftMuted,
                        fontSize = 9.sp
                    )
                }
                if (card.missingFields.isNotEmpty()) {
                    Text(
                        "بيانات مطلوبة: " + card.missingFields.joinToString("، ") { liveShiftFieldLabel(it) },
                        color = LiveShiftWarning,
                        fontSize = 9.sp,
                        lineHeight = 14.sp
                    )
                }
                if (card.invalidFields.isNotEmpty()) {
                    Text(
                        "قيم غير صالحة: " + card.invalidFields.joinToString("، ") { liveShiftFieldLabel(it) },
                        color = LiveShiftDanger,
                        fontSize = 9.sp
                    )
                }
                if (card.provenance.isNotEmpty()) {
                    val sources = card.provenance.entries.joinToString(" · ") {
                        "${liveShiftFieldLabel(it.key)}: ${liveShiftSourceLabel(it.value)}"
                    }
                    Text("مصادر الحساب: $sources", color = LiveShiftMuted, fontSize = 8.sp, lineHeight = 12.sp)
                }
                Text(
                    "التوصية استشارية فقط. لا يقبل التطبيق الرحلة أو يرفضها تلقائيًا؛ القرار النهائي لك.",
                    color = LiveShiftWarning,
                    fontSize = 9.sp
                )
                if (decisionState.status == ShiftSessionStatus.ACTIVE) {
                    TextButton(
                        onClick = {
                            decisionState = decisionSession.dismissCurrentOffer(decisionState.offerId)
                        }
                    ) {
                        Text("إخفاء تقييم العرض الحالي", color = LiveShiftMuted, fontSize = 9.sp)
                    }
                } else if (decisionState.status == ShiftSessionStatus.DISMISSED) {
                    Text("تم إخفاء هذا التقييم. سيظهر تقييم العرض التالي عند وصوله.", color = LiveShiftMuted, fontSize = 9.sp)
                }
            }

            if (expanded) {
                Text(
                    "املأ القيم الناقصة. المسافة والوقت والرجوع الفارغ لا تُقدّر تلقائيًا، والفراغ لا يعني صفرًا.",
                    color = LiveShiftWarning,
                    fontSize = 9.sp,
                    lineHeight = 14.sp
                )
                Text("أساس الأجرة:", color = LiveShiftText, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE },
                    ) {
                        Text(
                            if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) "✓ قبل العمولة" else "قبل العمولة",
                            color = LiveShiftAccent,
                            fontSize = 9.sp
                        )
                    }
                    TextButton(
                        onClick = { fareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE },
                    ) {
                        Text(
                            if (fareBasis == ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) "✓ صافي السائق" else "صافي السائق",
                            color = LiveShiftAccent,
                            fontSize = 9.sp
                        )
                    }
                }
                LiveShiftNumberField("تعديل الأجرة يدويًا (جنيه، اختياري)", fareOverride) { fareOverride = it }
                if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
                    LiveShiftNumberField("عمولة المنصة (%)", commissionPercent) { commissionPercent = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveShiftNumberField(
                        "مسافة الوصول (كم، تعديل اختياري)",
                        pickupDistanceOverride,
                        Modifier.weight(1f)
                    ) { pickupDistanceOverride = it }
                    LiveShiftNumberField(
                        "مسافة الرحلة (كم، تعديل اختياري)",
                        tripDistanceOverride,
                        Modifier.weight(1f)
                    ) { tripDistanceOverride = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveShiftNumberField(
                        "الرجوع الفارغ (كم)",
                        emptyReturnDistance,
                        Modifier.weight(1f)
                    ) { emptyReturnDistance = it }
                    LiveShiftNumberField(
                        "المدة الكلية (دقيقة)",
                        durationMinutes,
                        Modifier.weight(1f)
                    ) { durationMinutes = it }
                }
                LiveShiftNumberField("تكاليف أخرى (جنيه؛ اكتب 0 عند عدم وجودها)", otherCosts) { otherCosts = it }

                Text(
                    "إعدادات السيارة المحفوظة:",
                    color = LiveShiftText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
                Text(
                    vehicleProfile?.let {
                        "استهلاك: ${it.fuelConsumptionLitersPer100Km ?: "—"} لتر/100كم · سعر اللتر: ${it.fuelPriceEgpPerLiter ?: "—"} · صيانة/كم: ${it.maintenanceCostEgpPerKm ?: "—"} · هدف الساعة: ${it.minimumNetPerHourEgp ?: "—"} · هدف الكيلومتر: ${it.minimumNetPerKmEgp ?: "—"}"
                    } ?: "لا يوجد ملف سيارة محفوظ أو تعذر تحميله. احفظ إعدادات السيارة من قسم ملف السيارة.",
                    color = LiveShiftMuted,
                    fontSize = 9.sp,
                    lineHeight = 14.sp
                )
                Text(
                    "البيانات اليدوية لا تُرسل إلى Groq أو Gemini. الحساب محلي داخل الجهاز.",
                    color = LiveShiftMuted,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun LiveShiftNumberField(
    label: String,
    value: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(16)) },
        label = { Text(label, fontSize = 9.sp) },
        modifier = modifier,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}

private fun manualShiftNumber(raw: String): SourcedValue<Double> {
    if (raw.isBlank()) return SourcedValue(null, null)
    return SourcedValue(raw.toShiftFiniteDouble(), ShiftInputSource.MANUAL_ENTRY)
}

private fun String.toShiftFiniteDouble(): Double? {
    val normalized = map { char ->
        when (char) {
            in '٠'..'٩' -> '0' + (char - '٠')
            in '۰'..'۹' -> '0' + (char - '۰')
            '٫', ',' -> '.'
            else -> char
        }
    }.joinToString("").trim()
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun Double.moneyEgp(): String = String.format(Locale.US, "%.2f", this)

private fun liveShiftFieldLabel(field: String): String = when (field) {
    "fareEgp" -> "الأجرة"
    "fareBasis" -> "نوع الأجرة"
    "commissionPercent" -> "العمولة"
    "pickupDistanceKm" -> "مسافة الوصول"
    "tripDistanceKm" -> "مسافة الرحلة"
    "emptyReturnDistanceKm" -> "الرجوع الفارغ"
    "totalDurationMinutes" -> "المدة الكلية"
    "fuelConsumptionLitersPer100Km" -> "استهلاك الوقود"
    "fuelPriceEgpPerLiter" -> "سعر الوقود"
    "maintenanceCostEgpPerKm" -> "تكلفة الصيانة لكل كم"
    "otherCostEgp" -> "التكاليف الأخرى"
    "minimumNetPerHourEgp" -> "هدف صافي الساعة"
    "minimumNetPerKmEgp" -> "هدف صافي الكيلومتر"
    "totalDistanceKm" -> "إجمالي المسافة"
    else -> field
}

private fun liveShiftSourceLabel(source: ShiftInputSource): String = when (source) {
    ShiftInputSource.NOTIFICATION -> "إشعار"
    ShiftInputSource.MANUAL_ENTRY -> "إدخال يدوي"
    ShiftInputSource.VEHICLE_PROFILE -> "ملف السيارة"
    ShiftInputSource.LOCAL_HISTORY -> "السجل المحلي"
    ShiftInputSource.DERIVED -> "محسوب"
}
