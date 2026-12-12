package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.shift.ShiftDecisionFactsMapper
import com.mosaabai.fleetcommander.shift.ShiftDecisionSession
import com.mosaabai.fleetcommander.shift.ShiftManualDecisionInputs
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import com.mosaabai.fleetcommander.shift.ShiftFareBasis
import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import com.mosaabai.fleetcommander.shift.ShiftInputSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val LiveDecisionSurface = Color(0xFF10212D)
private val LiveDecisionText = Color(0xFFEAF4F7)
private val LiveDecisionMuted = Color(0xFF9CB0BC)
private val LiveDecisionAccent = Color(0xFF42E6D0)
private val LiveDecisionWarning = Color(0xFFFFD38A)
private val LiveDecisionDanger = Color(0xFFFF8A8A)

/**
 * Live offer decision panel. It listens to the existing notification event bus,
 * reads the saved vehicle profile, and evaluates locally without network/LLM calls.
 */
@Composable
fun LiveShiftDecisionPanel(
    operationsStore: DriverOperationsStore,
    profileRevision: Int
) {
    val context = LocalContext.current
    val inboxStore = remember(context) {
        RideOfferInboxStore(context.applicationContext)
    }
    val session = remember { ShiftDecisionSession() }

    var latestOffer by remember { mutableStateOf<RideOfferEvent?>(null) }
    var vehicleProfile by remember { mutableStateOf<VehicleOperatingProfile?>(null) }
    var decisionCard by remember { mutableStateOf<ShiftDecisionCard?>(null) }
    var status by remember { mutableStateOf("في انتظار عرض رحلة من إشعارات Uber أو DiDi.") }

    var fareBasis by remember { mutableStateOf<ShiftFareBasis?>(null) }
    var fareOverride by remember { mutableStateOf("") }
    var commissionPercent by remember { mutableStateOf("") }
    var pickupDistance by remember { mutableStateOf("") }
    var tripDistance by remember { mutableStateOf("") }
    var emptyReturnDistance by remember { mutableStateOf("") }
    var durationMinutes by remember { mutableStateOf("") }
    var otherCosts by remember { mutableStateOf("") }

    LaunchedEffect(inboxStore) {
        runCatching {
            withContext(Dispatchers.IO) {
                inboxStore.load().maxByOrNull(RideOfferEvent::receivedAtEpochMillis)
            }
        }.onSuccess { stored ->
            latestOffer = stored
            if (stored != null) status = "تم تحميل آخر عرض محفوظ محليًا."
        }.onFailure {
            status = "تعذر قراءة سجل العروض المشفر؛ لن نستخدم بيانات غير مؤكدة."
        }

        RideOfferEventBus.events.collect { event ->
            latestOffer = event
            status = "وصل عرض جديد من ${event.provider.displayName}؛ يتم تحديث التقييم محليًا."
        }
    }

    LaunchedEffect(operationsStore, profileRevision) {
        runCatching {
            withContext(Dispatchers.IO) {
                operationsStore.load().vehicleProfile
            }
        }.onSuccess {
            vehicleProfile = it
        }.onFailure {
            vehicleProfile = null
            status = "تعذر قراءة ملف السيارة؛ أدخل بيانات التشغيل واحفظها أولًا."
        }
    }

    LaunchedEffect(latestOffer?.id) {
        fareBasis = null
        fareOverride = ""
        commissionPercent = ""
        pickupDistance = ""
        tripDistance = ""
        emptyReturnDistance = ""
        durationMinutes = ""
        otherCosts = ""
    }

    val manualInputs = ShiftManualDecisionInputs(
        fareOverrideEgp = fareOverride.toDecisionNumberOrNull(),
        fareBasis = fareBasis,
        commissionPercent = commissionPercent.toDecisionNumberOrNull(),
        pickupDistanceOverrideKm = pickupDistance.toDecisionNumberOrNull(),
        tripDistanceOverrideKm = tripDistance.toDecisionNumberOrNull(),
        emptyReturnDistanceKm = emptyReturnDistance.toDecisionNumberOrNull(),
        durationMinutes = durationMinutes.toDecisionNumberOrNull(),
        otherCostsEgp = otherCosts.toDecisionNumberOrNull()
    )

    LaunchedEffect(latestOffer, vehicleProfile, manualInputs) {
        val offer = latestOffer
        if (offer == null) {
            session.clear()
            decisionCard = null
        } else {
            val facts = ShiftDecisionFactsMapper.map(offer, vehicleProfile, manualInputs)
            val state = session.onOfferReceived(
                notification = facts.notification,
                operations = facts.operations,
                receivedAtEpochMillis = offer.receivedAtEpochMillis
            )
            decisionCard = state.decisionCard
            status = when (state.decisionCard?.recommendation) {
                ShiftRecommendation.NEEDS_DATA -> "التقييم متوقف حتى استكمال البيانات المطلوبة."
                ShiftRecommendation.INVALID_INPUT -> "هناك قيمة غير صالحة؛ راجع الحقول المدخلة."
                else -> "تم تحديث التقييم تلقائيًا على الجهاز."
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = LiveDecisionSurface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                "قرار الرحلة المباشر",
                color = LiveDecisionText,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )

            val offer = latestOffer
            if (offer == null) {
                Text(
                    "لا يوجد عرض محفوظ أو وارد حاليًا. فعّل صلاحية قراءة الإشعارات من لوحة التقاط العروض.",
                    color = LiveDecisionMuted,
                    fontSize = 10.sp
                )
            } else {
                Text(
                    "${offer.provider.displayName} · ${offer.pickup ?: "موقع الانطلاق غير معروف"} ← ${offer.destination ?: "الوجهة غير معروفة"}",
                    color = LiveDecisionAccent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "الأجرة المكتشفة: ${
                        if (offer.currency == "EGP" && offer.fareAmount != null) {
                            offer.fareAmount.moneyEgp()
                        } else {
                            "غير مؤكدة بالجنيه المصري"
                        }
                    } · المسافة: ${
                        offer.distanceKm?.let { it.oneDecimal() + " كم · " + offer.distanceMeaning.name }
                            ?: "غير ظاهرة"
                    }",
                    color = LiveDecisionText,
                    fontSize = 10.sp
                )

                Text(
                    "نوع الأجرة التي ستُحسب:",
                    color = LiveDecisionMuted,
                    fontSize = 10.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { fareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE }) {
                        Text(
                            if (fareBasis == ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) "✓ صافي مستحق السائق" else "صافي مستحق السائق",
                            color = LiveDecisionAccent,
                            fontSize = 9.sp
                        )
                    }
                    TextButton(onClick = { fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE }) {
                        Text(
                            if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) "✓ قبل العمولة" else "قبل العمولة",
                            color = LiveDecisionAccent,
                            fontSize = 9.sp
                        )
                    }
                }

                LiveDecisionField(
                    label = "أجرة يدوية بديلة (اختياري، جنيه)",
                    value = fareOverride,
                    onValueChange = { fareOverride = it }
                )
                if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
                    LiveDecisionField(
                        label = "عمولة المنصة (%) — مطلوبة",
                        value = commissionPercent,
                        onValueChange = { commissionPercent = it }
                    )
                }

                Text(
                    "اترك مسافة الوصول أو الرحلة فارغة فقط عندما يكون معناها واضحًا في الإشعار. الرجوع الفارغ والزمن والتكاليف الإضافية تحتاج إدخالًا صريحًا.",
                    color = LiveDecisionWarning,
                    fontSize = 9.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveDecisionField(
                        label = "مسافة الوصول اليدوية (كم)",
                        value = pickupDistance,
                        modifier = Modifier.weight(1f),
                        onValueChange = { pickupDistance = it }
                    )
                    LiveDecisionField(
                        label = "مسافة الرحلة اليدوية (كم)",
                        value = tripDistance,
                        modifier = Modifier.weight(1f),
                        onValueChange = { tripDistance = it }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveDecisionField(
                        label = "الرجوع الفارغ (كم) — مطلوب",
                        value = emptyReturnDistance,
                        modifier = Modifier.weight(1f),
                        onValueChange = { emptyReturnDistance = it }
                    )
                    LiveDecisionField(
                        label = "المدة الكلية (دقيقة) — مطلوبة",
                        value = durationMinutes,
                        modifier = Modifier.weight(1f),
                        onValueChange = { durationMinutes = it }
                    )
                }
                LiveDecisionField(
                    label = "تكاليف أخرى (جنيه) — اكتب 0 إن لم توجد",
                    value = otherCosts,
                    onValueChange = { otherCosts = it }
                )

                decisionCard?.let { card ->
                    DecisionCardContent(card)
                } ?: Text(
                    "جارٍ إعداد التقييم…",
                    color = LiveDecisionMuted,
                    fontSize = 10.sp
                )
            }
            Text(
                status,
                color = LiveDecisionMuted,
                fontSize = 9.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            Text(
                "التوصية تقديرية للمساعدة فقط. لا يقبل Fleet Commander الرحلة ولا يرفضها تلقائيًا، ولا يرسل بياناتها إلى نماذج الذكاء.",
                color = LiveDecisionWarning,
                fontSize = 9.sp,
                lineHeight = 13.sp
            )
        }
    }
}

@Composable
private fun LiveDecisionField(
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

@Composable
private fun DecisionCardContent(card: ShiftDecisionCard) {
    val color = when (card.recommendation) {
        ShiftRecommendation.ACCEPT -> LiveDecisionAccent
        ShiftRecommendation.SKIP, ShiftRecommendation.INVALID_INPUT -> LiveDecisionDanger
        else -> LiveDecisionWarning
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            card.headlineArabic,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Text(card.explanationArabic, color = LiveDecisionText, fontSize = 10.sp)
        card.netEgp?.let { Text("صافي الرحلة التقديري: ${it.moneyEgp()}", color = LiveDecisionText, fontSize = 10.sp) }
        card.netPerHourEgp?.let { Text("صافي الساعة: ${it.moneyEgp()}", color = LiveDecisionText, fontSize = 10.sp) }
        card.netPerKmEgp?.let { Text("صافي الكيلومتر: ${it.moneyEgp()}", color = LiveDecisionText, fontSize = 10.sp) }
        card.totalDistanceKm?.let { Text("المسافة المحسوبة: ${it.oneDecimal()} كم", color = LiveDecisionMuted, fontSize = 9.sp) }

        if (card.missingFields.isNotEmpty()) {
            Text(
                "بيانات مطلوبة: " + card.missingFields.joinToString("، ") { it.arabicDecisionField() },
                color = LiveDecisionWarning,
                fontSize = 9.sp
            )
        }
        if (card.invalidFields.isNotEmpty()) {
            Text(
                "قيم غير صالحة: " + card.invalidFields.joinToString("، ") { it.arabicDecisionField() },
                color = LiveDecisionDanger,
                fontSize = 9.sp
            )
        }
        if (card.provenance.isNotEmpty()) {
            Text(
                "مصادر البيانات: " + card.provenance.entries.joinToString(" · ") {
                    "${it.key.arabicDecisionField()}: ${it.value.arabicDecisionSource()}"
                },
                color = LiveDecisionMuted,
                fontSize = 8.sp,
                lineHeight = 12.sp
            )
        }
    }
}

private fun String.toDecisionNumberOrNull(): Double? {
    if (isBlank()) return null
    val normalized = map { char ->
        when (char) {
            in '٠'..'٩' -> '0' + (char - '٠')
            in '۰'..'۹' -> '0' + (char - '۰')
            '٫', ',' -> '.'
            else -> char
        }
    }.joinToString("").trim()
    // Keep malformed non-empty input visible to the domain validator as invalid.
    return normalized.toDoubleOrNull() ?: Double.NaN
}

private fun Double.moneyEgp(): String = String.format(Locale.US, "%.2f جنيه", this)
private fun Double.oneDecimal(): String = String.format(Locale.US, "%.1f", this)

private fun String.arabicDecisionField(): String = when (this) {
    "fareEgp" -> "الأجرة"
    "fareBasis" -> "نوع الأجرة"
    "commissionPercent" -> "العمولة"
    "pickupDistanceKm" -> "مسافة الوصول"
    "tripDistanceKm" -> "مسافة الرحلة"
    "emptyReturnDistanceKm" -> "الرجوع الفارغ"
    "totalDurationMinutes" -> "المدة"
    "fuelConsumptionLitersPer100Km" -> "استهلاك الوقود"
    "fuelPriceEgpPerLiter" -> "سعر الوقود"
    "maintenanceCostEgpPerKm" -> "الصيانة لكل كم"
    "otherCostEgp" -> "التكاليف الأخرى"
    "minimumNetPerHourEgp" -> "هدف صافي الساعة"
    "minimumNetPerKmEgp" -> "هدف صافي الكيلومتر"
    "totalDistanceKm" -> "المسافة الإجمالية"
    "calculatedResult" -> "نتيجة الحساب"
    else -> this
}

private fun ShiftInputSource.arabicDecisionSource(): String = when (this) {
    ShiftInputSource.NOTIFICATION -> "الإشعار"
    ShiftInputSource.MANUAL_ENTRY -> "إدخال السائق"
    ShiftInputSource.VEHICLE_PROFILE -> "ملف السيارة"
    ShiftInputSource.LOCAL_HISTORY -> "السجل المحلي"
    ShiftInputSource.DERIVED -> "قيمة محسوبة"
}
