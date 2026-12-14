package com.mosaabai.fleetcommander.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.ShiftSessionPolicy
import com.mosaabai.fleetcommander.driving.DrivingPhase
import com.mosaabai.fleetcommander.driving.DrivingShiftBudget
import com.mosaabai.fleetcommander.driving.DrivingTelemetryEventBus
import com.mosaabai.fleetcommander.driving.DrivingTelemetrySnapshot
import com.mosaabai.fleetcommander.driving.DrivingTelemetryStore
import com.mosaabai.fleetcommander.driving.LiveDrivingDecisionAdapter
import com.mosaabai.fleetcommander.driving.LiveShiftDecisionInputs
import com.mosaabai.fleetcommander.driving.LocationForegroundService
import com.mosaabai.fleetcommander.operations.DriverOperationsState
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.RideLogStatus
import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import com.mosaabai.fleetcommander.operations.ZoneOperatingSampleRules
import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import com.mosaabai.fleetcommander.shift.InMotionDecision
import com.mosaabai.fleetcommander.shift.InMotionVehicleCosts
import com.mosaabai.fleetcommander.shift.ZoneEvidenceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

private val DrivingPanelBackground = Color(0xFF10212D)
private val DrivingPanelText = Color(0xFFEAF4F7)
private val DrivingPanelMuted = Color(0xFF9CB0BC)
private val DrivingPanelAccent = Color(0xFF42E6D0)

/**
 * Live GPS and in-motion advice. Phase is always selected explicitly by the driver;
 * GPS speed is never used to infer whether a passenger is onboard.
 */
@Composable
fun LiveDrivingPanel(
    driverOperationsStore: DriverOperationsStore,
    vehicleProfileRevision: Int,
    activeShiftSession: ShiftSession?,
    voiceOutputEnabled: Boolean,
    onSpeak: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val telemetryStore = remember(context) { DrivingTelemetryStore(context.applicationContext) }
    val telemetry by DrivingTelemetryEventBus.snapshots.collectAsState()
    var operations by remember { mutableStateOf(DriverOperationsState()) }
    var storeStatus by remember { mutableStateOf("جارٍ تحميل بيانات السيارة والوردية…") }
    var expanded by remember { mutableStateOf(true) }
    var targetNetText by remember { mutableStateOf("") }
    var actualNetText by remember { mutableStateOf("") }
    var plannedMinutesText by remember { mutableStateOf("") }
    var shiftKilometersText by remember { mutableStateOf("") }
    var beforeTrackingKmText by remember { mutableStateOf("") }
    var timeValueText by remember { mutableStateOf("") }
    var pickupKmText by remember { mutableStateOf("") }
    var pickupMinutesText by remember { mutableStateOf("") }
    var currentZoneIdText by remember { mutableStateOf("") }
    var routeOriginZoneIdText by remember { mutableStateOf("") }
    var routeTargetZoneIdText by remember { mutableStateOf("") }
    var alternativeTravelKmText by remember { mutableStateOf("") }
    var alternativeTravelMinutesText by remember { mutableStateOf("") }
    var sampleZoneIdText by remember { mutableStateOf("") }
    var sampleActualNetText by remember { mutableStateOf("") }
    var sampleOperatingMinutesText by remember { mutableStateOf("") }
    var sampleOperatingKilometersText by remember { mutableStateOf("") }
    var nowEpochMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var lastSpokenKey by remember { mutableStateOf<String?>(null) }
    var lastSpokenAtEpochMillis by remember { mutableStateOf(0L) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            runCatching {
                val shiftId = activeShiftSession?.id
                    ?: throw IllegalStateException("No active shift")
                val intent = Intent(context, LocationForegroundService::class.java)
                    .setAction(LocationForegroundService.ACTION_START)
                    .putExtra(LocationForegroundService.EXTRA_SHIFT_ID, shiftId)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                else context.startService(intent)
            }.onSuccess {
                storeStatus = "بدأ طلب تتبع الموقع. اسمح بخدمات الموقع على الهاتف."
            }.onFailure {
                storeStatus = "تعذر بدء تتبع الموقع. افتح التطبيق وراجع صلاحيات الموقع وإعدادات النظام."
            }
        } else {
            storeStatus = "لم تُمنح صلاحية الموقع؛ لم يبدأ التتبع."
        }
    }

    LaunchedEffect(telemetryStore, activeShiftSession?.id) {
        val shiftId = activeShiftSession?.id
        runCatching {
            withContext(Dispatchers.IO) {
                if (shiftId != null) telemetryStore.startShift(shiftId) else telemetryStore.load()
            }
        }.onSuccess { DrivingTelemetryEventBus.publish(it) }
            .onFailure { storeStatus = "تعذر فك تشفير سجل الحركة؛ لم نستبدل البيانات المحفوظة." }
    }

    LaunchedEffect(telemetry.shiftId) {
        val budget = telemetry.shiftBudget
        targetNetText = budget.targetNetEgp?.let { it.toString() }.orEmpty()
        actualNetText = budget.actualNetOverrideEgp?.let { it.toString() }.orEmpty()
        plannedMinutesText = budget.plannedMinutes?.let { it.toString() }.orEmpty()
        shiftKilometersText = budget.maximumShiftKilometers?.let { it.toString() }.orEmpty()
        beforeTrackingKmText = budget.distanceBeforeTrackingKm?.let { it.toString() }.orEmpty()
        timeValueText = budget.timeValueEgpPerHour?.let { it.toString() }.orEmpty()
        pickupKmText = budget.pickupRemainingKm?.let { it.toString() }.orEmpty()
        pickupMinutesText = budget.pickupRemainingMinutes?.let { it.toString() }.orEmpty()
    }

    LaunchedEffect(driverOperationsStore, vehicleProfileRevision, activeShiftSession?.id) {
        runCatching { withContext(Dispatchers.IO) { driverOperationsStore.load() } }
            .onSuccess {
                operations = it
                storeStatus = "تم تحميل ملف السيارة وسجل الرحلات المحلي."
            }
            .onFailure {
                operations = DriverOperationsState()
                storeStatus = "تعذر قراءة سجل التشغيل؛ لن نفترض صافي دخل أو تكاليف."
            }
    }

    LaunchedEffect(activeShiftSession?.id, activeShiftSession?.pauseStartedAtEpochMillis, activeShiftSession?.endedAtEpochMillis) {
        if (activeShiftSession == null || activeShiftSession.endedAtEpochMillis != null ||
            activeShiftSession.pauseStartedAtEpochMillis != null
        ) {
            context.stopService(Intent(context, LocationForegroundService::class.java))
            if (activeShiftSession?.pauseStartedAtEpochMillis != null) {
                storeStatus = "الشيفت في استراحة؛ تم إيقاف تتبع المسافة حتى استئنافه."
            } else if (activeShiftSession == null) {
                storeStatus = "ابدأ شيفتًا نشطًا قبل تشغيل تتبع الحركة."
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowEpochMillis = System.currentTimeMillis()
            delay(5_000L)
        }
    }

    val recordedActualNetEgp: Double? = remember(operations, activeShiftSession?.startedAtEpochMillis) {
        val start = activeShiftSession?.startedAtEpochMillis ?: return@remember null
        val completed = operations.rideHistory.filter {
            it.status == RideLogStatus.COMPLETED && it.recordedAtEpochMillis >= start
        }
        when {
            completed.isEmpty() -> null
            completed.all { it.actualNetEgpOrNull() != null } ->
                completed.sumOf { it.actualNetEgpOrNull() ?: 0.0 }.takeIf { it.isFinite() }
            else -> null
        }
    }

    val manualActualNetEgp = actualNetText.toDoubleOrNull()?.takeIf { it.isFinite() }
    // Complete ride records become authoritative as soon as their net values are complete.
    val actualNetEgp = recordedActualNetEgp ?: manualActualNetEgp

    val targetNet = targetNetText.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    val plannedMinutes = plannedMinutesText.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val maximumShiftKm = shiftKilometersText.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val distanceBeforeTrackingKm = beforeTrackingKmText.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    val timeValue = timeValueText.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val elapsedMinutes = activeShiftSession?.let {
        ShiftSessionPolicy.activeElapsedMillis(it, nowEpochMillis) / 60_000.0
    }
    val remainingMinutes = if (plannedMinutes != null && elapsedMinutes != null) {
        (plannedMinutes - elapsedMinutes).coerceAtLeast(0.0)
    } else null
    val remainingKilometers = if (maximumShiftKm != null && distanceBeforeTrackingKm != null) {
        (maximumShiftKm - distanceBeforeTrackingKm - telemetry.accumulatedDistanceKm).coerceAtLeast(0.0)
    } else null

    val profile = operations.vehicleProfile
    val vehicleCosts = if (
        profile?.fuelConsumptionLitersPer100Km != null &&
        profile.fuelPriceEgpPerLiter != null &&
        profile.maintenanceCostEgpPerKm != null &&
        timeValue != null
    ) {
        InMotionVehicleCosts(
            fuelConsumptionLitersPer100Km = profile.fuelConsumptionLitersPer100Km,
            fuelPriceEgpPerLiter = profile.fuelPriceEgpPerLiter,
            maintenanceCostEgpPerKm = profile.maintenanceCostEgpPerKm,
            timeValueEgpPerHour = timeValue,
        )
    } else null

    val inputsReady = activeShiftSession != null &&
        activeShiftSession.pauseStartedAtEpochMillis == null &&
        targetNet != null && actualNetEgp != null &&
        remainingMinutes != null && remainingKilometers != null

    // Zone rates come only from explicit, driver-confirmed operating windows.
    val zoneEvidence = remember(
        operations.zoneOperatingSamples,
        currentZoneIdText,
        remainingMinutes,
        remainingKilometers,
        nowEpochMillis
    ) {
        ZoneEvidenceEngine().assess(
            samples = operations.zoneOperatingSamples,
            currentZoneId = currentZoneIdText,
            nowEpochMillis = nowEpochMillis,
            remainingMinutes = remainingMinutes,
            remainingKilometers = remainingKilometers,
        )
    }
    val alternativeZone = zoneEvidence.bestAlternativeZone
    val routeTargetsSelectedAlternative = alternativeZone != null &&
        routeOriginZoneIdText.trim().equals(currentZoneIdText.trim(), ignoreCase = true) &&
        routeTargetZoneIdText.trim().equals(alternativeZone.zoneId, ignoreCase = true)
    val alternativeTravelKm = if (routeTargetsSelectedAlternative) {
        alternativeTravelKmText.toDoubleOrNull()
    } else null
    val alternativeTravelMinutes = if (routeTargetsSelectedAlternative) {
        alternativeTravelMinutesText.toDoubleOrNull()
    } else null

    val decision: InMotionDecision? = remember(
        inputsReady, telemetry, targetNet, actualNetEgp, remainingMinutes,
        remainingKilometers, vehicleCosts, pickupKmText, pickupMinutesText,
        zoneEvidence, routeOriginZoneIdText, routeTargetZoneIdText,
        alternativeTravelKmText, alternativeTravelMinutesText, nowEpochMillis
    ) {
        if (!inputsReady) null else LiveDrivingDecisionAdapter().evaluate(
            telemetry = telemetry,
            inputs = LiveShiftDecisionInputs(
                targetNetEgp = targetNet!!,
                actualNetEgp = actualNetEgp!!,
                remainingMinutes = remainingMinutes!!,
                remainingKilometers = remainingKilometers!!,
                vehicleCosts = vehicleCosts,
                currentZone = zoneEvidence.currentZone,
                alternativeZone = zoneEvidence.bestAlternativeZone,
                alternativeTravelKm = alternativeTravelKm,
                alternativeTravelMinutes = alternativeTravelMinutes,
                pickupRemainingKm = pickupKmText.toDoubleOrNull(),
                pickupRemainingMinutes = pickupMinutesText.toDoubleOrNull()
            ),
            nowEpochMillis = nowEpochMillis
        )
    }

    LaunchedEffect(
        decision?.action,
        decision?.spokenMessageArabic,
        telemetry.speedKmh,
        voiceOutputEnabled,
        nowEpochMillis / 5_000L
    ) {
        val current = decision ?: return@LaunchedEffect
        val moving = telemetry.speedKmh?.let { it >= 5.0 } == true
        val key = "${current.phase.name}:${current.action.name}:${current.spokenMessageArabic}"
        if (
            voiceOutputEnabled &&
            moving &&
            current.interactionMode == DriverInteractionMode.VOICE_ONLY &&
            key != lastSpokenKey &&
            nowEpochMillis - lastSpokenAtEpochMillis >= 20_000L
        ) {
            onSpeak(current.spokenMessageArabic)
            lastSpokenKey = key
            lastSpokenAtEpochMillis = nowEpochMillis
        }
    }

    fun choosePhase(phase: DrivingPhase) {
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { telemetryStore.updatePhase(phase) } }
                .onSuccess {
                    DrivingTelemetryEventBus.publish(it)
                    storeStatus = "تم تسجيل حالة التشغيل يدويًا: ${phaseLabel(phase)}."
                }
                .onFailure { storeStatus = "تعذر حفظ حالة التشغيل؛ راجع الذاكرة المحلية." }
        }
    }

    fun saveZoneOperatingSample() {
        val sample = ZoneOperatingSample(
            id = UUID.randomUUID().toString(),
            zoneId = sampleZoneIdText.trim(),
            recordedAtEpochMillis = System.currentTimeMillis(),
            actualNetEgp = sampleActualNetText.toDoubleOrNull() ?: Double.NaN,
            operatingMinutes = sampleOperatingMinutesText.toDoubleOrNull() ?: Double.NaN,
            operatingKilometers = sampleOperatingKilometersText.toDoubleOrNull() ?: Double.NaN,
        )
        val validation = runCatching { ZoneOperatingSampleRules.validate(sample) }
        if (activeShiftSession == null || activeShiftSession.pauseStartedAtEpochMillis != null) {
            storeStatus = "سجل عينة المنطقة أثناء شيفت نشط فقط."
            return
        }
        if (validation.isFailure) {
            storeStatus = "أكمل المنطقة والصافي والوقت والكيلومترات بقيم صحيحة قبل الحفظ."
            return
        }
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    driverOperationsStore.appendZoneOperatingSample(sample)
                    driverOperationsStore.load()
                }
            }.onSuccess {
                operations = it
                storeStatus = "تم حفظ عينة أداء المنطقة محليًا ومشفرة. العينات القديمة لم تُحذف."
                sampleActualNetText = ""
                sampleOperatingMinutesText = ""
                sampleOperatingKilometersText = ""
            }.onFailure {
                storeStatus = it.message?.take(160)
                    ?: "تعذر حفظ عينة المنطقة؛ لم يتم استبدال السجل."
            }
        }
    }

    fun saveShiftBudget() {
        val target = targetNetText.toDoubleOrNull()
        val planned = plannedMinutesText.toDoubleOrNull()
        val maximumKm = shiftKilometersText.toDoubleOrNull()
        val beforeKm = beforeTrackingKmText.toDoubleOrNull()
        val timeValue = timeValueText.toDoubleOrNull()
        val budget = DrivingShiftBudget(
            targetNetEgp = target,
            actualNetOverrideEgp = actualNetText.toDoubleOrNull(),
            plannedMinutes = planned,
            maximumShiftKilometers = maximumKm,
            distanceBeforeTrackingKm = beforeKm,
            timeValueEgpPerHour = timeValue,
            pickupRemainingKm = pickupKmText.toDoubleOrNull(),
            pickupRemainingMinutes = pickupMinutesText.toDoubleOrNull()
        )
        if (target == null || planned == null || maximumKm == null || beforeKm == null ||
            !budget.isValid()
        ) {
            storeStatus = "أكمل هدف الدخل والمدة وحد الكيلومترات والمسافة السابقة بقيم صالحة قبل الحفظ."
            return
        }
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { telemetryStore.updateShiftBudget(budget) }
            }.onSuccess {
                DrivingTelemetryEventBus.publish(it)
                storeStatus = "تم حفظ ميزانية هذه الوردية مشفرة على الجهاز."
            }.onFailure {
                storeStatus = "تعذر حفظ الميزانية؛ لم نعتمد القيم الجديدة."
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = DrivingPanelBackground),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("ذكاء الحركة الحي", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "طي" else "فتح", color = DrivingPanelAccent)
                }
            }

            val locationFixAgeMillis = telemetry.lastFixEpochMillis?.let { nowEpochMillis - it }
            Text(
                text = when {
                    locationFixAgeMillis == null -> "لا توجد إشارة GPS حديثة"
                    locationFixAgeMillis > 30_000L -> "إشارة الموقع قديمة — لا تعتمد عليها"
                    else -> "إشارة GPS حديثة"
                },
                color = if (locationFixAgeMillis != null && locationFixAgeMillis <= 30_000L) {
                    DrivingPanelAccent
                } else Color(0xFFFFD38A),
                fontSize = 10.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "المسافة: ${String.format(Locale.US, "%.2f", telemetry.accumulatedDistanceKm)} كم",
                    color = DrivingPanelText, fontSize = 11.sp
                )
                Text(
                    "السرعة: ${telemetry.speedKmh?.let { String.format(Locale.US, "%.0f", it) + " كم/س" } ?: "غير متاحة"}",
                    color = DrivingPanelText, fontSize = 11.sp
                )
            }
            Text(
                "الحالة التشغيلية يحددها السائق، ولا يستنتجها النظام من السرعة.",
                color = DrivingPanelMuted, fontSize = 10.sp
            )

            if (expanded) {
                val moving = telemetry.speedKmh?.let { it >= 5.0 } == true
                val speedUnknownWithGps = telemetry.speedKmh == null &&
                    telemetry.lastFixEpochMillis != null
                val interactionLocked = moving || speedUnknownWithGps
                if (interactionLocked) {
                    Text(
                        if (moving) {
                            "أثناء الحركة: الشاشة للعرض فقط. التوصيات صوتية؛ لا تستخدم الأزرار أو الحقول حتى تتوقف بأمان."
                        } else {
                            "سرعة المركبة غير مؤكدة بعد؛ تم قفل أدوات الشاشة لحين وصول قياس GPS صالح."
                        },
                        color = Color(0xFFFFD38A), fontSize = 11.sp
                    )
                } else {
                    Text("حدد حالتك الحالية", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        PhaseButton("بحث", DrivingPhase.SEARCHING_EMPTY, telemetry.phase, ::choosePhase)
                        PhaseButton("إلى الراكب", DrivingPhase.APPROACHING_PICKUP_UNPAID, telemetry.phase, ::choosePhase)
                        PhaseButton("مع راكب", DrivingPhase.PASSENGER_ONBOARD, telemetry.phase, ::choosePhase)
                        PhaseButton("غير محدد", DrivingPhase.UNKNOWN, telemetry.phase, ::choosePhase)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val requested = buildList {
                                add(Manifest.permission.ACCESS_FINE_LOCATION)
                                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            locationPermissionLauncher.launch(requested.toTypedArray())
                        },
                        enabled = activeShiftSession != null &&
                            activeShiftSession.pauseStartedAtEpochMillis == null,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B746E)),
                    ) { Text("بدء GPS") }
                    Button(
                        onClick = {
                            context.stopService(Intent(context, LocationForegroundService::class.java))
                            storeStatus = "تم طلب إيقاف تتبع الموقع."
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26384C)),
                    ) { Text("إيقاف GPS") }
                }

                Text("ميزانية الشيفت — تُحفظ لكل وردية", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                NumberField("هدف صافي الدخل بالجنيه", targetNetText) { targetNetText = it }
                NumberField("صافي دخل الوردية حتى الآن (قيمة مؤكدة يدويًا)", actualNetText, allowNegative = true) { actualNetText = it }
                NumberField("مدة الشيفت المخططة بالدقائق", plannedMinutesText) { plannedMinutesText = it }
                NumberField("حد كيلومترات الشيفت بالكامل", shiftKilometersText) { shiftKilometersText = it }
                NumberField("المسافة قبل تشغيل GPS بالكيلومتر (اكتب 0 عند البدء من الصفر)", beforeTrackingKmText) { beforeTrackingKmText = it }
                NumberField("قيمة ساعة وقتك بالجنيه (اختياري)", timeValueText) { timeValueText = it }
                if (telemetry.phase == DrivingPhase.APPROACHING_PICKUP_UNPAID) {
                    NumberField("المسافة المتبقية للراكب بالكيلومتر", pickupKmText) { pickupKmText = it }
                    NumberField("الوقت المتبقي للوصول بالدقائق", pickupMinutesText) { pickupMinutesText = it }
                }
                Button(
                    onClick = ::saveShiftBudget,
                    enabled = activeShiftSession != null,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26384C)),
                ) { Text("حفظ ميزانية الوردية") }

                Text("طبقة تعلم المناطق — تسجيل نافذة تشغيل مكتملة", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(
                    "سجّل الصافي الفعلي والوقت وكل الكيلومترات للمنطقة نفسها، شاملًا الانتظار والدوران والوصول والرحلات. لا تسجل تقديرات.",
                    color = DrivingPanelMuted, fontSize = 10.sp
                )
                TextEntryField("اسم المنطقة المسجل للعينة", sampleZoneIdText) { sampleZoneIdText = it }
                NumberField("الصافي الفعلي للنافذة بالجنيه (يسمح بالخسارة)", sampleActualNetText, allowNegative = true) { sampleActualNetText = it }
                NumberField("وقت التشغيل الكلي بالدقائق", sampleOperatingMinutesText) { sampleOperatingMinutesText = it }
                NumberField("كل كيلومترات التشغيل للنافذة", sampleOperatingKilometersText) { sampleOperatingKilometersText = it }
                Button(
                    onClick = ::saveZoneOperatingSample,
                    enabled = activeShiftSession != null && activeShiftSession.pauseStartedAtEpochMillis == null,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B746E)),
                ) { Text("حفظ عينة أداء المنطقة") }

                Text("مقارنة المناطق", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                TextEntryField("اسم منطقتك الحالية", currentZoneIdText) { currentZoneIdText = it }
                Text(
                    "العينات المؤهلة: ${zoneEvidence.eligibleZoneCount} مناطق · الحالية ${zoneEvidence.currentSampleCount}/5 · البديلة ${zoneEvidence.bestAlternativeSampleCount}/5",
                    color = DrivingPanelMuted, fontSize = 10.sp
                )
                if (alternativeZone != null) {
                    Text(
                        "أفضل بديل حسب سعة الوقت والمسافة: ${alternativeZone.zoneId} · ${String.format(Locale.US, "%.0f", alternativeZone.realizedNetPerHourEgp)} ج/ساعة · ${String.format(Locale.US, "%.1f", alternativeZone.realizedNetPerKmEgp)} ج/كم",
                        color = DrivingPanelAccent, fontSize = 10.sp
                    )
                    TextEntryField("اسم نقطة انطلاق المسار (يجب أن يطابق منطقتك الحالية)", routeOriginZoneIdText) { routeOriginZoneIdText = it }
                    TextEntryField("اسم المنطقة البديلة للمسار", routeTargetZoneIdText) { routeTargetZoneIdText = it }
                    NumberField("مسافة الانتقال إلى هذا البديل بالكيلومتر", alternativeTravelKmText) { alternativeTravelKmText = it }
                    NumberField("زمن الانتقال إلى هذا البديل بالدقائق", alternativeTravelMinutesText) { alternativeTravelMinutesText = it }
                    if (!routeTargetsSelectedAlternative) {
                        Text(
                            "لن تدخل مسافة الانتقال في القرار حتى يطابق اسم نقطة الانطلاق والبديل المختار المسار الحالي.",
                            color = Color(0xFFFFD38A), fontSize = 10.sp
                        )
                    }
                } else {
                    Text(
                        "لا توجد منطقة بديلة مؤهلة بعد. يلزم خمس نوافذ تشغيل حديثة ومؤكدة لكل منطقة؛ البيانات القديمة أو الناقصة لا تُستخدم.",
                        color = Color(0xFFFFD38A), fontSize = 10.sp
                    )
                }

                Text(
                    "الصافي الفعلي من الرحلات المكتملة والمسجلة منذ بداية الشيفت: " +
                        (actualNetEgp?.let { String.format(Locale.US, "%.2f ج.م", it) } ?: "غير مكتمل — أكمل بيانات الرحلات"),
                    color = if (actualNetEgp == null) Color(0xFFFFD38A) else DrivingPanelAccent,
                    fontSize = 10.sp
                )
                Text(
                    "المتبقي: ${remainingMinutes?.let { String.format(Locale.US, "%.0f دقيقة", it) } ?: "أدخل مدة الشيفت"} · " +
                        "${remainingKilometers?.let { String.format(Locale.US, "%.1f كم", it) } ?: "أدخل ميزانية الكيلومترات"}",
                    color = DrivingPanelMuted, fontSize = 10.sp
                )

                if (decision != null) {
                    val actionColor = when (decision.action.name) {
                        "REPOSITION_TO_BETTER_ZONE", "ACCEPT_OFFER_TO_KEEP_GOAL_ON_TRACK" -> DrivingPanelAccent
                        "SKIP_UNPROFITABLE_OFFER", "STOP_MOVING_AND_WAIT_SAFELY" -> Color(0xFFFFD38A)
                        else -> DrivingPanelText
                    }
                    Text(decision.headlineArabic, color = actionColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(decision.spokenMessageArabic, color = DrivingPanelText, fontSize = 11.sp)
                    Text(decision.reasonArabic, color = DrivingPanelMuted, fontSize = 10.sp)
                    if (decision.interactionMode == DriverInteractionMode.VOICE_ONLY) {
                        Text("وضع القيادة: صوت فقط — لا تتفاعل مع الشاشة أثناء الحركة.", color = Color(0xFFFFD38A), fontSize = 10.sp)
                    }
                    if (telemetry.phase == DrivingPhase.SEARCHING_EMPTY) {
                        Text(
                            if (alternativeZone == null) {
                                "توصية المناطق غير مفعلة حتى يكتمل الحد الأدنى من العينات الحديثة."
                            } else if (!routeTargetsSelectedAlternative) {
                                "اختيار المنطقة البديلة لا يكفي؛ أدخل مسافة وزمن الوصول إليها لتقييم صافي فائدة الانتقال."
                            } else {
                                "مقارنة المناطق تشمل صافي العينة والوقت والكيلومترات وتكلفة الانتقال."
                            },
                            color = DrivingPanelMuted, fontSize = 10.sp
                        )
                    }
                } else {
                    Text(
                        "أكمل بيانات الهدف والوقت والكيلومترات، وسجل صافي الرحلات المكتملة. لا أفترض أن عدم وجود سجل يعني أن دخلك صفر.",
                        color = Color(0xFFFFD38A), fontSize = 10.sp
                    )
                }
                }
            }
            Text(storeStatus, color = DrivingPanelMuted, fontSize = 9.sp)
            Text(
                "الخصوصية: تُحفظ المسافة والسرعة والتوقيت فقط بتشفير محلي؛ إحداثيات GPS الخام لا تُحفظ ولا تُرسل.",
                color = DrivingPanelMuted, fontSize = 9.sp
            )
        }
    }
}

@Composable
private fun RowScope.PhaseButton(
    label: String,
    phase: DrivingPhase,
    selected: DrivingPhase,
    onSelect: (DrivingPhase) -> Unit,
) {
    TextButton(
        onClick = { onSelect(phase) },
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (phase == selected) DrivingPanelAccent else DrivingPanelMuted
        ),
        modifier = Modifier.weight(1f)
    ) {
        Text(label, fontSize = 9.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TextEntryField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(ZoneOperatingSampleRules.MAX_ZONE_ID_LENGTH)) },
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    allowNegative: Boolean = false,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { next ->
            val filtered = next.filterIndexed { index, char ->
                char.isDigit() || char == '.' || (allowNegative && char == '-' && index == 0)
            }
            onValueChange(filtered)
        },
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun phaseLabel(phase: DrivingPhase): String = when (phase) {
    DrivingPhase.UNKNOWN -> "غير محددة"
    DrivingPhase.SEARCHING_EMPTY -> "السيارة فارغة وتبحث عن رحلة"
    DrivingPhase.APPROACHING_PICKUP_UNPAID -> "في الطريق إلى الراكب"
    DrivingPhase.PASSENGER_ONBOARD -> "يوجد راكب والرحلة جارية"
}
