package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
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
import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import com.mosaabai.fleetcommander.economics.RideOfferDecision
import com.mosaabai.fleetcommander.economics.RideOfferEconomicsEngine
import com.mosaabai.fleetcommander.economics.RideOfferEconomicsInput
import com.mosaabai.fleetcommander.economics.RideOfferEconomicsResult
import com.mosaabai.fleetcommander.economics.RideOfferFareBasis
import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationEngine
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val EconomicsText = FleetDesignTokens.TextPrimary
private val EconomicsMuted = FleetDesignTokens.TextMuted
private val EconomicsAccent = FleetDesignTokens.Accent
private val EconomicsWarning = FleetDesignTokens.Warning

@Composable
fun RideOfferEconomicsPanel(operationsStore: DriverOperationsStore, profileRevision: Int) {
    val context = LocalContext.current
    val store = remember(context) { RideOfferInboxStore(context.applicationContext) }
    var latestOffer by remember { mutableStateOf<RideOfferEvent?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<RideOfferEconomicsResult?>(null) }
    var fareBasis by remember { mutableStateOf<RideOfferFareBasis?>(null) }

    LaunchedEffect(store) {
        runCatching { withContext(Dispatchers.IO) { store.load().maxByOrNull { it.receivedAtEpochMillis } } }
            .onSuccess { latestOffer = it }
        RideOfferEventBus.events.collect { latestOffer = it }
    }

    var fare by remember(latestOffer?.id) {
        mutableStateOf(
            latestOffer?.takeIf { it.currency == "EGP" }?.fareAmount?.toString().orEmpty(),
        )
    }
    var pickupKm by remember(latestOffer?.id) {
        mutableStateOf(
            latestOffer?.takeIf { it.distanceMeaning == RideDistanceMeaning.TO_PICKUP }
                ?.distanceKm?.toString().orEmpty(),
        )
    }
    var tripKm by remember(latestOffer?.id) {
        mutableStateOf(
            latestOffer?.takeIf { it.distanceMeaning == RideDistanceMeaning.TRIP }
                ?.distanceKm?.toString().orEmpty(),
        )
    }
    var emptyReturnKm by remember(latestOffer?.id) { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var consumption by remember { mutableStateOf("") }
    var fuelPrice by remember { mutableStateOf("") }
    var feePercent by remember { mutableStateOf("") }
    var maintenancePerKm by remember { mutableStateOf("") }
    var otherCosts by remember { mutableStateOf("") }
    var minimumPerHour by remember { mutableStateOf("") }
    var minimumPerKm by remember { mutableStateOf("") }
    var vehicleProfile by remember { mutableStateOf<VehicleOperatingProfile?>(null) }

    LaunchedEffect(operationsStore, profileRevision) {
        runCatching { withContext(Dispatchers.IO) { operationsStore.load().vehicleProfile } }
            .onSuccess { saved ->
                vehicleProfile = saved
                if (saved != null) {
                    if (profileRevision == 0) {
                        consumption = consumption.ifBlank { saved.fuelConsumptionLitersPer100Km?.toString().orEmpty() }
                        fuelPrice = fuelPrice.ifBlank { saved.fuelPriceEgpPerLiter?.toString().orEmpty() }
                        maintenancePerKm = maintenancePerKm.ifBlank { saved.maintenanceCostEgpPerKm?.toString().orEmpty() }
                        minimumPerHour = minimumPerHour.ifBlank { saved.minimumNetPerHourEgp?.toString().orEmpty() }
                        minimumPerKm = minimumPerKm.ifBlank { saved.minimumNetPerKmEgp?.toString().orEmpty() }
                    } else {
                        consumption = saved.fuelConsumptionLitersPer100Km?.toString().orEmpty()
                        fuelPrice = saved.fuelPriceEgpPerLiter?.toString().orEmpty()
                        maintenancePerKm = saved.maintenanceCostEgpPerKm?.toString().orEmpty()
                        minimumPerHour = saved.minimumNetPerHourEgp?.toString().orEmpty()
                        minimumPerKm = saved.minimumNetPerKmEgp?.toString().orEmpty()
                    }
                }
            }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.PanelShape,
        border = BorderStroke(1.dp, FleetDesignTokens.Border),
        colors = CardDefaults.cardColors(containerColor = FleetDesignTokens.SurfaceSoft),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("محرك ربحية الرحلات", color = EconomicsText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(
                        latestOffer?.let { "آخر عرض: ${it.provider.displayName} · راجع الأجرة والمسافة قبل الحساب" }
                            ?: if (vehicleProfile != null) "ملف السيارة المحفوظ جاهز · الحساب محلي دون إرسال بيانات الرحلة" else "حساب محلي حتمي — لا يرسل بيانات الرحلة إلى أي نموذج",
                        color = EconomicsMuted,
                        fontSize = 9.sp,
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "إخفاء" else "الحاسبة", color = EconomicsAccent, fontSize = 10.sp)
                }
            }

            if (expanded) {
                Text(
                    "أدخل مسافة الوصول والرحلة والرجوع الفارغ كلًّا على حدة، وأدخل إجمالي زمن الدورة من الوصول حتى انتهاء الرجوع. لا يُفترض أن الرجوع صفر. حدّد أساس الأجرة وأدخل التكاليف الأخرى.",
                    color = EconomicsWarning,
                    fontSize = 9.sp,
                    lineHeight = 14.sp,
                )
                Text("نوع الأجرة الظاهرة — اختر بدقة حتى لا تُخصم العمولة مرتين:", color = EconomicsText, fontSize = 9.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { fareBasis = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE; result = null }) {
                        Text(if (fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) "✓ قبل العمولة" else "قبل العمولة", color = EconomicsAccent, fontSize = 9.sp)
                    }
                    TextButton(onClick = { fareBasis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE; result = null }) {
                        Text(if (fareBasis == RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) "✓ صافي السائق" else "صافي السائق", color = EconomicsAccent, fontSize = 9.sp)
                    }
                }
                EconomicsField("الأجرة (جنيه)", fare) { fare = it; result = null }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EconomicsField("إلى الراكب (كم)", pickupKm, Modifier.weight(1f)) { pickupKm = it; result = null }
                    EconomicsField("مسافة الرحلة (كم)", tripKm, Modifier.weight(1f)) { tripKm = it; result = null }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EconomicsField("الرجوع الفارغ (كم)", emptyReturnKm, Modifier.weight(1f)) { emptyReturnKm = it; result = null }
                    EconomicsField("زمن دورة العرض: وصول + رحلة + رجوع (دقيقة)", minutes, Modifier.weight(1f)) { minutes = it; result = null }
                }
                if (vehicleProfile?.blendedFuelCostEgpPerKm == null) {
                    EconomicsField("استهلاك السيارة (لتر/100كم)", consumption) { consumption = it; result = null }
                    EconomicsField("سعر اللتر (جنيه)", fuelPrice) { fuelPrice = it; result = null }
                } else {
                    Text("الوقود المجمّع من ملف السيارة: ${vehicleProfile?.blendedFuelCostEgpPerKm?.let { String.format(Locale.US, "%.2f", it) } ?: "غير متاح"} جنيه/كم", color = EconomicsMuted, fontSize = 9.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EconomicsField("صيانة/استهلاك لكل كم", maintenancePerKm, Modifier.weight(1f)) { maintenancePerKm = it; result = null }
                    EconomicsField("تكاليف أخرى (رسوم/انتظار)", otherCosts, Modifier.weight(1f)) { otherCosts = it; result = null }
                }
                EconomicsField("هدف صافي الساعة", minimumPerHour) { minimumPerHour = it; result = null }
                if (fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
                    EconomicsField("عمولة المنصة (%)", feePercent) { feePercent = it; result = null }
                }
                EconomicsField("هدف صافي الكيلومتر (جنيه)", minimumPerKm) { minimumPerKm = it; result = null }
                Button(
                    onClick = {
                        result = RideOfferEconomicsEngine.evaluate(
                            RideOfferEconomicsInput(
                                fareEgp = fare.toFiniteDouble(),
                                fareBasis = fareBasis,
                                pickupDistanceKm = pickupKm.toFiniteDouble(),
                                tripDistanceKm = tripKm.toFiniteDouble(),
                                emptyReturnDistanceKm = emptyReturnKm.toFiniteDouble(),
                                estimatedMinutes = minutes.toFiniteDouble(),
                                fuelConsumptionLitersPer100Km = if (vehicleProfile?.blendedFuelCostEgpPerKm != null) null else consumption.toFiniteDouble(),
                                fuelPriceEgpPerLiter = if (vehicleProfile?.blendedFuelCostEgpPerKm != null) null else fuelPrice.toFiniteDouble(),
                                platformFeePercent = if (fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) feePercent.toFiniteDouble() else null,
                                maintenanceCostEgpPerKm = maintenancePerKm.toFiniteDouble(),
                                otherCostsEgp = otherCosts.toFiniteDouble(),
                                minimumNetPerHourEgp = minimumPerHour.toFiniteDouble(),
                                minimumNetPerKmEgp = minimumPerKm.toFiniteDouble(),
                                blendedFuelCostEgpPerKm = vehicleProfile?.blendedFuelCostEgpPerKm,
                                allocatedRentalCostEgp = vehicleProfile.rentalAllocationFor(minutes.toFiniteDouble()),
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("احسب القرار", fontSize = 11.sp)
                }
                result?.let { EconomicsResultView(it) }
            }
        }
    }
}

@Composable
private fun EconomicsField(
    label: String,
    value: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(16)) },
        label = { Text(label, fontSize = 9.sp) },
        modifier = modifier,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun EconomicsResultView(result: RideOfferEconomicsResult) {
    val decisionText = when (result.decision) {
        RideOfferDecision.NEEDS_DATA -> "بيانات ناقصة — لا تصدر توصية"
        RideOfferDecision.INVALID_INPUT -> "مدخلات غير صالحة — راجع القيم"
        RideOfferDecision.ACCEPT -> "اقبل مبدئيًا — الهدفان تحققا"
        RideOfferDecision.WAIT -> "انتظر — الربح موجب لكنه دون أحد الهدفين"
        RideOfferDecision.SKIP -> "سيب — صافي العائد غير موجب"
    }
    val decisionColor = when (result.decision) {
        RideOfferDecision.ACCEPT -> FleetDesignTokens.Success
        RideOfferDecision.SKIP, RideOfferDecision.INVALID_INPUT -> FleetDesignTokens.Danger
        else -> FleetDesignTokens.Warning
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.ControlShape,
        border = BorderStroke(1.dp, FleetDesignTokens.Border),
        colors = CardDefaults.cardColors(containerColor = FleetDesignTokens.Surface),
    ) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(shape = RoundedCornerShape(50), color = decisionColor.copy(alpha = 0.13f)) {
                Text(
                    decisionText,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = decisionColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
            }
            if (result.missingInputs.isNotEmpty()) {
                Text("الخانات المطلوبة: ${result.missingInputs.joinToString("، ")}", color = FleetDesignTokens.Warning, fontSize = 10.sp)
            }
            if (result.validationErrors.isNotEmpty()) {
                result.validationErrors.forEach { Text(it, color = FleetDesignTokens.Danger, fontSize = 10.sp) }
            }
            result.netEarningsEgp?.let {
                Text(
                    "صافي السائق قبل المصروفات: ${result.driverPayoutBeforeCostsEgp!!.money()} جنيه · الصافي التقديري: ${it.money()} جنيه",
                    color = EconomicsText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "صافي الساعة: ${result.netPerHourEgp!!.money()} · صافي كم: ${result.netPerKmEgp!!.money()}",
                    color = EconomicsText,
                    fontSize = 11.sp,
                )
                Text(
                    "إجمالي مسافة التشغيل (وصول + رحلة + رجوع): ${result.totalDistanceKm!!.money()} كم",
                    color = EconomicsText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "عمولة: ${result.platformFeeEgp!!.money()} · وقود: ${result.fuelCostEgp!!.money()} · إيجار مخصص: ${result.rentalCostEgp!!.money()} · صيانة: ${result.maintenanceCostEgp!!.money()} · تكاليف أخرى: ${result.otherCostsEgp!!.money()} · إجمالي التكلفة: ${result.totalCostEgp!!.money()}",
                    color = EconomicsMuted,
                    fontSize = 10.sp,
                    lineHeight = 16.sp,
                )
            }
            Text(
                "تقدير أولي لا يضمن ربحًا فعليًا. راجع الأجرة والعمولة والوقت والمسافات على شاشة العرض قبل اتخاذ القرار.",
                color = FleetDesignTokens.Warning,
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
        }
    }
}

private fun VehicleOperatingProfile?.rentalAllocationFor(cycleDurationMinutes: Double?): Double? {
    val allocation = VehicleRentalAllocationEngine.allocate(this, cycleDurationMinutes)
    return when (allocation.status) {
        VehicleRentalAllocationStatus.NO_RENT_CONFIRMED -> 0.0
        VehicleRentalAllocationStatus.READY -> allocation.allocatedCostEgp
        VehicleRentalAllocationStatus.NEEDS_DATA,
        VehicleRentalAllocationStatus.INVALID_INPUT -> null
    }
}

private fun String.toFiniteDouble(): Double? = LocalizedDecimalInput.parse(this)

private fun Double.money(): String = String.format(Locale.US, "%.2f", this)
