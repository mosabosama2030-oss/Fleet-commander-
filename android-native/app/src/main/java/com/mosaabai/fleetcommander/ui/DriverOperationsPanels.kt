package com.mosaabai.fleetcommander.ui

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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.operations.DriverOperationsState
import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.RideHistoryAnalytics
import com.mosaabai.fleetcommander.operations.RideJournalSnapshotLinking
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.operations.VehicleRentalMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

private val OperationsText = Color(0xFFEAF4F7)
private val OperationsMuted = Color(0xFF9CB0BC)
private val OperationsAccent = Color(0xFF42E6D0)
private val OperationsWarning = Color(0xFFFFD38A)

@Composable
fun VehicleOperatingProfilePanel(store: DriverOperationsStore, onProfileSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("تحميل ملف السيارة المحلي المشفر…") }
    var expanded by remember { mutableStateOf(false) }
    var consumption by remember { mutableStateOf("") }
    var fuelPrice by remember { mutableStateOf("") }
    var blendedFuelCost by remember { mutableStateOf("1.50") }
    var rentalPerShift by remember { mutableStateOf("500") }
    var rentalFullDay by remember { mutableStateOf("800") }
    var rentalMode by remember { mutableStateOf<VehicleRentalMode?>(null) }
    var shiftCoverageMinutes by remember { mutableStateOf("") }
    var fullDayCoverageMinutes by remember { mutableStateOf("") }
    var maintenancePerKm by remember { mutableStateOf("") }
    var minimumPerHour by remember { mutableStateOf("") }
    var minimumPerKm by remember { mutableStateOf("") }

    LaunchedEffect(store) {
        runCatching { withContext(Dispatchers.IO) { store.load().vehicleProfile } }
            .onSuccess { saved ->
                consumption = saved?.fuelConsumptionLitersPer100Km?.plain() ?: ""
                fuelPrice = saved?.fuelPriceEgpPerLiter?.plain() ?: ""
                // Only a brand-new profile gets the current driver's approved Arrizo defaults.
                // Legacy profiles keep nulls so another vehicle is never silently reclassified.
                blendedFuelCost = saved?.blendedFuelCostEgpPerKm?.plain()
                    ?: if (saved == null) "1.50" else ""
                rentalPerShift = saved?.rentalPerShiftEgp?.plain()
                    ?: if (saved == null) "500" else ""
                rentalFullDay = saved?.rentalFullDayEgp?.plain()
                    ?: if (saved == null) "800" else ""
                rentalMode = saved?.rentalMode
                shiftCoverageMinutes = saved?.shiftCoverageMinutes?.plain() ?: ""
                fullDayCoverageMinutes = saved?.fullDayCoverageMinutes?.plain() ?: ""
                maintenancePerKm = saved?.maintenanceCostEgpPerKm?.plain() ?: ""
                minimumPerHour = saved?.minimumNetPerHourEgp?.plain() ?: ""
                minimumPerKm = saved?.minimumNetPerKmEgp?.plain() ?: ""
                status = if (saved == null) "لم يتم إعداد تكاليف السيارة بعد." else "تم تحميل إعدادات السيارة المحفوظة."
                loaded = true
            }
            .onFailure {
                loaded = false
                status = "تعذر قراءة إعدادات السيارة المشفرة؛ تم تعطيل الحفظ لحماية الملف السابق."
            }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("ملف السيارة وتكاليف التشغيل", color = OperationsText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "إخفاء" else "إعداد", color = OperationsAccent, fontSize = 9.sp)
                }
            }
            if (expanded) {
            Text(
                "الوقود المجمع والبدلات المبدئية مُدخلة حسب بيانات سيارتك. حدد مدة تغطية الإيجار الفعلية؛ من دونها لن تُحسب حصة الإيجار لكل عرض.",
                color = OperationsMuted,
                fontSize = 9.sp,
            )
            OperationsField("تكلفة الوقود المجمعة (غاز + بنزين، جنيه/كم)", blendedFuelCost) { blendedFuelCost = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("استهلاك بنزين (اختياري)", consumption, Modifier.weight(1f)) { consumption = it }
                OperationsField("سعر لتر البنزين (اختياري)", fuelPrice, Modifier.weight(1f)) { fuelPrice = it }
            }
            Text("اختر نمط إيجار واحدًا فقط؛ لا يجمع Fleet Commander بينهما.", color = OperationsWarning, fontSize = 9.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { rentalMode = VehicleRentalMode.PER_SHIFT }) {
                    Text(if (rentalMode == VehicleRentalMode.PER_SHIFT) "✓ وردية 500" else "وردية 500", color = OperationsAccent, fontSize = 9.sp)
                }
                TextButton(onClick = { rentalMode = VehicleRentalMode.FULL_DAY }) {
                    Text(if (rentalMode == VehicleRentalMode.FULL_DAY) "✓ يوم كامل 800" else "يوم كامل 800", color = OperationsAccent, fontSize = 9.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("إيجار الوردية (جنيه)", rentalPerShift, Modifier.weight(1f)) { rentalPerShift = it }
                OperationsField("إيجار اليوم الكامل (جنيه)", rentalFullDay, Modifier.weight(1f)) { rentalFullDay = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("مدة الوردية المغطاة (دقيقة)", shiftCoverageMinutes, Modifier.weight(1f)) { shiftCoverageMinutes = it }
                OperationsField("مدة اليوم المغطاة (دقيقة)", fullDayCoverageMinutes, Modifier.weight(1f)) { fullDayCoverageMinutes = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("صيانة/استهلاك لكل كم", maintenancePerKm, Modifier.weight(1f)) { maintenancePerKm = it }
                OperationsField("هدف صافي الساعة", minimumPerHour, Modifier.weight(1f)) { minimumPerHour = it }
            }
            OperationsField("هدف صافي الكيلومتر (جنيه)", minimumPerKm) { minimumPerKm = it }
            Button(
                enabled = loaded,
                onClick = {
                    val candidateResult = runCatching {
                        VehicleOperatingProfile(
                            fuelConsumptionLitersPer100Km = consumption.toOptionalDouble(),
                            fuelPriceEgpPerLiter = fuelPrice.toOptionalDouble(),
                            maintenanceCostEgpPerKm = maintenancePerKm.toOptionalDouble(),
                            minimumNetPerHourEgp = minimumPerHour.toOptionalDouble(),
                            minimumNetPerKmEgp = minimumPerKm.toOptionalDouble(),
                            updatedAtEpochMillis = System.currentTimeMillis(),
                            blendedFuelCostEgpPerKm = blendedFuelCost.toOptionalDouble(),
                            rentalPerShiftEgp = rentalPerShift.toOptionalDouble(),
                            rentalFullDayEgp = rentalFullDay.toOptionalDouble(),
                            rentalMode = rentalMode,
                            shiftCoverageMinutes = shiftCoverageMinutes.toOptionalDouble(),
                            fullDayCoverageMinutes = fullDayCoverageMinutes.toOptionalDouble(),
                        )
                    }
                    candidateResult.onSuccess { candidate ->
                        scope.launch {
                            status = "جارٍ التحقق والحفظ على الجهاز…"
                            runCatching {
                                withContext(Dispatchers.IO) { store.saveVehicleProfile(candidate) }
                            }.onSuccess {
                                status = "حُفظ ملف السيارة محليًا بتشفير Android Keystore."
                                onProfileSaved()
                            }.onFailure { error ->
                                status = error.message ?: "تعذر حفظ ملف السيارة. راجع القيم المدخلة."
                            }
                        }
                    }.onFailure { error ->
                        status = error.message ?: "قيمة رقمية غير صحيحة."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("حفظ إعدادات السيارة", fontSize = 10.sp)
            }
            Text(status, color = OperationsWarning, fontSize = 9.sp)
            }
        }
    }
}

@Composable
fun RideJournalPanel(store: DriverOperationsStore) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(DriverOperationsState()) }
    var loaded by remember { mutableStateOf(false) }
    var provider by remember { mutableStateOf(RideLogProvider.UBER) }
    var estimatedFare by remember { mutableStateOf("") }
    var estimatedNet by remember { mutableStateOf("") }
    var sourceOfferId by remember { mutableStateOf("") }
    var actualPayout by remember { mutableStateOf("") }
    var actualDistance by remember { mutableStateOf("") }
    var actualMinutes by remember { mutableStateOf("") }
    var actualFuel by remember { mutableStateOf("") }
    var actualMaintenance by remember { mutableStateOf("") }
    var actualOther by remember { mutableStateOf("0") }
    var zoneIdText by remember { mutableStateOf("") }
    var waitBeforeRideText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("دفتر الرحلات محلي ومشفّر.") }
    var expanded by remember { mutableStateOf(false) }
    var snapshotPickerExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(store) {
        runCatching { withContext(Dispatchers.IO) { store.load() } }
            .onSuccess {
                state = it
                status = "تم تحميل ${it.rideHistory.size} سجلًا محليًا."
            }
            .onFailure { status = "تعذر قراءة دفتر الرحلات المشفر." }
        loaded = true
    }

    val summary = remember(state.rideHistory) { RideHistoryAnalytics.summarize(state.rideHistory) }
    val availableSnapshots = remember(state, provider) {
        RideJournalSnapshotLinking.availableSnapshots(state, provider)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("دفتر الرحلات والنتائج الفعلية", color = OperationsText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "إخفاء" else "تسجيل", color = OperationsAccent, fontSize = 9.sp)
                }
            }
            Text(
                "مكتملة: ${summary.completedCount} · مقبولة: ${summary.acceptedCount} · متروكة: ${summary.skippedCount} · ملغاة: ${summary.cancelledCount} · منتهية: ${summary.expiredCount} · صافي فعلي: ${summary.actualNetTotalEgp?.money() ?: "غير متاح"} جنيه · موثقة بمنطقة: ${state.rideHistory.count { it.zoneId != null }}",
                color = OperationsMuted,
                fontSize = 9.sp,
            )
            if (expanded) {
            Text(
                "سجّل ما حدث فعلًا بعد انتهاء الرحلة. لا نخلط التقدير السابق بما استلمته أو أنفقته بالفعل.",
                color = OperationsMuted,
                fontSize = 9.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RideLogProvider.entries.forEach { option ->
                    TextButton(onClick = { provider = option }) {
                        Text(
                            if (provider == option) "✓ ${option.label()}" else option.label(),
                            color = if (provider == option) OperationsAccent else OperationsMuted,
                            fontSize = 9.sp,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("الأجرة المقدرة", estimatedFare, Modifier.weight(1f)) { estimatedFare = it }
                OperationsField("صافي متوقع", estimatedNet, Modifier.weight(1f)) { estimatedNet = it }
            }
            TextButton(
                enabled = loaded && availableSnapshots.isNotEmpty(),
                onClick = { snapshotPickerExpanded = true },
            ) {
                Text(
                    "اختيار العرض الأصلي من التوقعات المحفوظة (${availableSnapshots.size})",
                    color = OperationsAccent,
                    fontSize = 9.sp,
                )
            }
            DropdownMenu(
                expanded = snapshotPickerExpanded,
                onDismissRequest = { snapshotPickerExpanded = false },
            ) {
                availableSnapshots.take(20).forEach { snapshot ->
                    DropdownMenuItem(
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${snapshot.recommendation.name} · ${snapshot.estimatedNetEgp?.money() ?: "صافي غير متاح"} ج.م",
                                    color = OperationsText,
                                    fontSize = 10.sp,
                                )
                                Text(
                                    "عرض ${snapshot.offerId.take(18)} · ${snapshot.capturedAtEpochMillis}",
                                    color = OperationsMuted,
                                    fontSize = 8.sp,
                                )
                            }
                        },
                        onClick = {
                            sourceOfferId = snapshot.offerId
                            snapshot.estimatedNetEgp?.let { estimatedNet = it.money() }
                            snapshot.fareEgp?.let { estimatedFare = it.money() }
                            snapshot.zoneId?.let { zoneIdText = it }
                            snapshot.waitBeforeRideMinutes?.let { waitBeforeRideText = it.money() }
                            snapshotPickerExpanded = false
                        },
                    )
                }
            }
            OperationsField("معرّف العرض الأصلي (اختياري / إدخال يدوي)", sourceOfferId) { sourceOfferId = it }
            Text(
                "اختر عرضًا محفوظًا لتعبئة المعرّف والتقدير تلقائيًا. تُخفى العروض المرتبطة مسبقًا وتُطابق المنصة المختارة فقط.",
                color = OperationsMuted,
                fontSize = 8.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("رمز منطقة ثابت (مثال nasr-city)", zoneIdText, Modifier.weight(1f)) { zoneIdText = it }
                OperationsField("انتظار البحث قبل قبول الرحلة (دقيقة)", waitBeforeRideText, Modifier.weight(1f)) { waitBeforeRideText = it }
            }
            Text(
                "المنطقة اختيارية للتسجيل. لا تكتب عنوانًا أو إحداثيات؛ استخدم رمزًا ثابتًا بلا مسافات. يلزم إدخال وقت الانتظار معه حتى تدخل الرحلة في تعلم المناطق.",
                color = OperationsMuted,
                fontSize = 8.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("المبلغ المستلم فعليًا", actualPayout, Modifier.weight(1f)) { actualPayout = it }
                OperationsField("المسافة الكلية (كم)", actualDistance, Modifier.weight(1f)) { actualDistance = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("الوقت (دقيقة)", actualMinutes, Modifier.weight(1f)) { actualMinutes = it }
                OperationsField("تكلفة الوقود الفعلية", actualFuel, Modifier.weight(1f)) { actualFuel = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsField("صيانة/استهلاك فعلي", actualMaintenance, Modifier.weight(1f)) { actualMaintenance = it }
                OperationsField("تكاليف أخرى", actualOther, Modifier.weight(1f)) { actualOther = it }
            }
            Button(
                enabled = loaded,
                onClick = {
                    val recordResult = runCatching {
                        RideHistoryRecord(
                            id = UUID.randomUUID().toString(),
                            provider = provider,
                            status = RideLogStatus.COMPLETED,
                            recordedAtEpochMillis = System.currentTimeMillis(),
                            estimatedFareEgp = estimatedFare.toOptionalDouble(),
                            estimatedNetEgp = estimatedNet.toOptionalSignedDouble(),
                            actualDriverPayoutEgp = actualPayout.toOptionalDouble(),
                            actualTotalDistanceKm = actualDistance.toOptionalDouble(),
                            actualDurationMinutes = actualMinutes.toOptionalDouble(),
                            actualFuelCostEgp = actualFuel.toOptionalDouble(),
                            actualMaintenanceCostEgp = actualMaintenance.toOptionalDouble(),
                            actualOtherCostsEgp = actualOther.toOptionalDouble(),
                            sourceOfferId = sourceOfferId.trim().takeIf { it.isNotEmpty() },
                            zoneId = zoneIdText.trim().takeIf { it.isNotEmpty() },
                            waitBeforeRideMinutes = waitBeforeRideText.toOptionalDouble(),
                        ).also(DriverOperationsRules::validateRecord)
                    }
                    recordResult.onSuccess { record ->
                        scope.launch {
                            status = "جارٍ التحقق من البيانات وحفظ الرحلة…"
                            runCatching { withContext(Dispatchers.IO) { store.appendRide(record) } }
                                .onSuccess {
                                    state = withContext(Dispatchers.IO) { store.load() }
                                    estimatedFare = ""
                                    estimatedNet = ""
                                    sourceOfferId = ""
                                    zoneIdText = ""
                                    waitBeforeRideText = ""
                                    actualPayout = ""
                                    actualDistance = ""
                                    actualMinutes = ""
                                    actualFuel = ""
                                    actualMaintenance = ""
                                    actualOther = "0"
                                    status = "تم تسجيل الرحلة المكتملة وحفظها مشفرة."
                                }
                                .onFailure { error ->
                                    status = error.message ?: "لم تُحفظ الرحلة. راجع البيانات المطلوبة."
                                }
                        }
                    }.onFailure { error ->
                        status = error.message ?: "أدخل بيانات الرحلة الفعلية كاملة."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("تسجيل رحلة مكتملة", fontSize = 10.sp)
            }
            TextButton(
                enabled = loaded,
                onClick = {
                    val recordResult = runCatching {
                        RideHistoryRecord(
                            id = UUID.randomUUID().toString(),
                            provider = provider,
                            status = RideLogStatus.SKIPPED,
                            recordedAtEpochMillis = System.currentTimeMillis(),
                            estimatedFareEgp = estimatedFare.toOptionalDouble(),
                            estimatedNetEgp = estimatedNet.toOptionalSignedDouble(),
                            sourceOfferId = sourceOfferId.trim().takeIf { it.isNotEmpty() },
                        ).also(DriverOperationsRules::validateRecord)
                    }
                    recordResult.onSuccess { record ->
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { store.appendRide(record) } }
                                .onSuccess {
                                    state = withContext(Dispatchers.IO) { store.load() }
                                    estimatedFare = ""
                                    estimatedNet = ""
                                    sourceOfferId = ""
                                    zoneIdText = ""
                                    waitBeforeRideText = ""
                                    actualPayout = ""
                                    actualDistance = ""
                                    actualMinutes = ""
                                    actualFuel = ""
                                    actualMaintenance = ""
                                    actualOther = "0"
                                    status = "تم تسجيل العرض المتروك. لم تتم إضافة دخل فعلي."
                                }
                                .onFailure { error ->
                                    status = error.message ?: "تعذر تسجيل العرض المتروك."
                                }
                        }
                    }.onFailure { error ->
                        status = error.message ?: "تعذر تسجيل العرض المتروك."
                    }
                },
            ) {
                Text("تسجيل عرض تم تركه", color = OperationsWarning, fontSize = 10.sp)
            }

            Text("النتائج المسجلة", color = OperationsAccent, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            Text(
                "مكتملة: ${summary.completedCount} · متروكة: ${summary.skippedCount} · المسافة الفعلية: ${summary.actualDistanceTotalKm.oneDecimal()} كم · الزمن: ${summary.actualTimeTotalMinutes.oneDecimal()} دقيقة",
                color = OperationsText,
                fontSize = 9.sp,
            )
            Text(
                "صافي الدخل الفعلي: ${summary.actualNetTotalEgp?.money() ?: "غير متاح"} جنيه · متوسط صافي الساعة: ${summary.averageActualNetPerHourEgp?.money() ?: "غير متاح"}",
                color = OperationsText,
                fontSize = 9.sp,
            )
            Text(
                "متوسط فرق الفعلي عن المتوقع: ${summary.averageActualMinusEstimatedNetEgp?.money() ?: "غير متاح"} جنيه · سجلات مقارنة: ${summary.comparedEstimateCount}",
                color = OperationsMuted,
                fontSize = 9.sp,
            )
            state.rideHistory.takeLast(4).asReversed().forEach { record ->
                val label = when (record.status) {
                    RideLogStatus.COMPLETED -> "مكتملة"
                    RideLogStatus.ACCEPTED -> "مقبولة ولم تسجل كمكتملة"
                    RideLogStatus.SKIPPED -> "متروكة"
                    RideLogStatus.CANCELLED -> "ملغاة"
                    RideLogStatus.EXPIRED -> "انتهت صلاحية العرض"
                }
                Text(
                    "${record.provider.label()} · $label · ${record.actualNetEgpOrNull()?.money()?.plus(" جنيه") ?: "لا يوجد صافي فعلي"}",
                    color = OperationsMuted,
                    fontSize = 9.sp,
                )
            }
            Text(status, color = OperationsWarning, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun OperationsField(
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

private fun String.toOptionalDouble(): Double? {
    if (isBlank()) return null
    val parsed = LocalizedDecimalInput.parse(this)
        ?: throw IllegalArgumentException("قيمة رقمية غير صحيحة")
    require(parsed.isFinite()) { "القيمة يجب أن تكون رقمًا صالحًا" }
    return parsed
}

private fun String.toOptionalSignedDouble(): Double? = toOptionalDouble()

private fun Double.plain(): String = String.format(Locale.US, "%.2f", this)
private fun Double.money(): String = String.format(Locale.US, "%.2f", this)
private fun Double.oneDecimal(): String = String.format(Locale.US, "%.1f", this)

private fun RideLogProvider.label(): String = when (this) {
    RideLogProvider.UBER -> "Uber"
    RideLogProvider.DIDI -> "DiDi"
    RideLogProvider.INDRIVE -> "inDrive"
    RideLogProvider.OTHER -> "أخرى"
}
