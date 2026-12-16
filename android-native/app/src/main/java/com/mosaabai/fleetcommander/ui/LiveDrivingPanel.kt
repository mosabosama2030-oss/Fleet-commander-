package com.mosaabai.fleetcommander.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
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
import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.ShiftSessionPolicy
import com.mosaabai.fleetcommander.driving.DrivingPhase
import com.mosaabai.fleetcommander.driving.DrivingScreenInteractionGate
import com.mosaabai.fleetcommander.driving.DrivingShiftBudget
import com.mosaabai.fleetcommander.driving.DrivingTelemetryEventBus
import com.mosaabai.fleetcommander.driving.DrivingTelemetrySnapshot
import com.mosaabai.fleetcommander.driving.DrivingTelemetryStore
import com.mosaabai.fleetcommander.driving.LiveDrivingDecisionAdapter
import com.mosaabai.fleetcommander.driving.InMotionVoiceAnnouncementGate
import com.mosaabai.fleetcommander.driving.InMotionVoiceAnnouncementInput
import com.mosaabai.fleetcommander.driving.LiveShiftDecisionInputs
import com.mosaabai.fleetcommander.driving.LocationForegroundService
import com.mosaabai.fleetcommander.driving.LocationTrackingPermissionBlockReason
import com.mosaabai.fleetcommander.driving.LocationTrackingPermissionPolicy
import com.mosaabai.fleetcommander.operations.DriverOperationsState
import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import com.mosaabai.fleetcommander.operations.ZoneOperatingSampleRules
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.RideLogStatus
import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import com.mosaabai.fleetcommander.shift.InMotionDecision
import com.mosaabai.fleetcommander.shift.InMotionVehicleCosts
import com.mosaabai.fleetcommander.shift.InMotionShiftBudget
import com.mosaabai.fleetcommander.shift.ZonePerformanceIntelligenceEngine
import com.mosaabai.fleetcommander.shift.ZonePerformanceEvidenceSource
import com.mosaabai.fleetcommander.shift.OfferFlowIntelligenceEngine
import com.mosaabai.fleetcommander.shift.ZoneOfferFlowBriefingEngine
import com.mosaabai.fleetcommander.shift.ZoneOfferFlowBriefingStatus
import com.mosaabai.fleetcommander.shift.ZoneRepositionRankingEngine
import com.mosaabai.fleetcommander.shift.ZoneRepositionReport
import com.mosaabai.fleetcommander.shift.ZoneRepositionRouteInput
import com.mosaabai.fleetcommander.shift.ZoneRepositionRouteParser
import com.mosaabai.fleetcommander.shift.ZoneRepositionStatus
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
    var notificationPermissionMissing by remember { mutableStateOf(false) }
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
    var alternativeZoneIdText by remember { mutableStateOf("") }
    var alternativeTravelKmText by remember { mutableStateOf("") }
    var alternativeTravelMinutesText by remember { mutableStateOf("") }
    var destinationRoutesText by remember { mutableStateOf("") }
    var confirmedDestinationRoutes by remember { mutableStateOf<List<ZoneRepositionRouteInput>>(emptyList()) }
    var destinationRouteStatus by remember { mutableStateOf("أدخل وجهات ومسارات ثم اعتمد تحديثها.") }
    var zoneSampleIdText by remember { mutableStateOf("") }
    var zoneSampleEndTimeText by remember { mutableStateOf("") }
    var zoneSampleNetText by remember { mutableStateOf("") }
    var zoneSampleMinutesText by remember { mutableStateOf("") }
    var zoneSampleKilometersText by remember { mutableStateOf("") }
    var nowEpochMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    val inMotionVoiceAnnouncementGate = remember { InMotionVoiceAnnouncementGate() }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val fineLocationGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseLocationGranted = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val notificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            grants[Manifest.permission.POST_NOTIFICATIONS] == true ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        when (
            LocationTrackingPermissionPolicy.evaluate(
                apiLevel = Build.VERSION.SDK_INT,
                fineLocationGranted = fineLocationGranted,
                coarseLocationGranted = coarseLocationGranted,
                notificationsGranted = notificationGranted,
            )
        ) {
            LocationTrackingPermissionBlockReason.ALLOWED -> {
                notificationPermissionMissing = false
                runCatching {
                    val shiftId = activeShiftSession?.id
                        ?: throw IllegalStateException("No active shift")
                    val intent = Intent(context, LocationForegroundService::class.java)
                        .setAction(LocationForegroundService.ACTION_START)
                        .putExtra(LocationForegroundService.EXTRA_SHIFT_ID, shiftId)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                    else context.startService(intent)
                }.onSuccess {
                    storeStatus = "بدأ طلب تتبع الموقع. إشعار التتبع وزر الإيقاف متاحان."
                }.onFailure {
                    storeStatus = "تعذر بدء تتبع الموقع. افتح التطبيق وراجع صلاحيات الموقع وإعدادات النظام."
                }
            }

            LocationTrackingPermissionBlockReason.LOCATION_PERMISSION_REQUIRED -> {
                notificationPermissionMissing = false
                storeStatus = "لم تُمنح صلاحية الموقع؛ لم يبدأ التتبع."
            }

            LocationTrackingPermissionBlockReason.NOTIFICATION_PERMISSION_REQUIRED -> {
                notificationPermissionMissing = true
                storeStatus = "إذن الإشعارات غير مفعّل. لم يبدأ GPS حتى يظهر إشعار التتبع وزر الإيقاف في درج الإشعارات."
            }

            LocationTrackingPermissionBlockReason.INVALID_API_LEVEL -> {
                notificationPermissionMissing = false
                storeStatus = "تعذر التحقق من إصدار Android؛ لم يبدأ التتبع."
            }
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

    val manualActualNetEgp = actualNetText.toLocalizedDoubleOrNull()?.takeIf { it.isFinite() }
    // Complete ride records become authoritative as soon as their net values are complete.
    val actualNetEgp = recordedActualNetEgp ?: manualActualNetEgp

    val targetNet = targetNetText.toLocalizedDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    val plannedMinutes = plannedMinutesText.toLocalizedDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val maximumShiftKm = shiftKilometersText.toLocalizedDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val distanceBeforeTrackingKm = beforeTrackingKmText.toLocalizedDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    val timeValue = timeValueText.toLocalizedDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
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

    val zoneReport = remember(
        operations.rideHistory,
        operations.decisionSnapshots,
        operations.zoneOperatingSamples,
    ) {
        ZonePerformanceIntelligenceEngine.analyze(
            records = operations.rideHistory,
            decisionSnapshots = operations.decisionSnapshots,
            operatingSamples = operations.zoneOperatingSamples,
        )
    }
    val currentZoneKey = currentZoneIdText.trim().takeIf { it.isNotEmpty() }
        ?: telemetry.zoneCellId
    val currentZoneMetrics = zoneReport.zones.firstOrNull { it.zoneId == currentZoneKey }
    val zoneEvidenceSource = ZonePerformanceIntelligenceEngine.preferredLiveEvidenceSource(
        metrics = currentZoneMetrics,
        nowEpochMillis = nowEpochMillis,
    )
    val currentZoneEstimate = ZonePerformanceIntelligenceEngine.toLiveEstimate(
        currentZoneMetrics,
        nowEpochMillis,
        evidenceSource = zoneEvidenceSource,
    )

    val currentZoneOfferFlow = remember(operations.decisionSnapshots, currentZoneKey, nowEpochMillis) {
        OfferFlowIntelligenceEngine.analyze(
            snapshots = operations.decisionSnapshots,
            currentZoneId = currentZoneKey,
            nowEpochMillis = nowEpochMillis,
        )
    }
    val currentZoneOfferFlowBriefing = ZoneOfferFlowBriefingEngine.build(
        currentZoneId = currentZoneKey,
        metrics = currentZoneOfferFlow,
    )
    val alternativeZoneEstimate = if (alternativeZoneIdText.isBlank()) {
        ZonePerformanceIntelligenceEngine.bestAlternative(
            report = zoneReport,
            currentZoneId = currentZoneEstimate?.zoneId ?: currentZoneKey,
            nowEpochMillis = nowEpochMillis,
            evidenceSource = zoneEvidenceSource,
        )
    } else {
        ZonePerformanceIntelligenceEngine.toLiveEstimate(
            zoneReport.zones.firstOrNull { it.zoneId == alternativeZoneIdText.trim() },
            nowEpochMillis,
            evidenceSource = zoneEvidenceSource,
        )
    }

    val inputsReady = activeShiftSession != null &&
        activeShiftSession.pauseStartedAtEpochMillis == null &&
        targetNet != null && actualNetEgp != null &&
        remainingMinutes != null && remainingKilometers != null

    val zoneRepositionReport: ZoneRepositionReport? = remember(
        zoneReport, currentZoneKey, confirmedDestinationRoutes, targetNet, actualNetEgp,
        remainingMinutes, remainingKilometers, vehicleCosts, nowEpochMillis, telemetry.phase, zoneEvidenceSource
    ) {
        if (telemetry.phase != DrivingPhase.SEARCHING_EMPTY ||
            targetNet == null || actualNetEgp == null ||
            remainingMinutes == null || remainingKilometers == null ||
            confirmedDestinationRoutes.isEmpty()
        ) null else ZoneRepositionRankingEngine().rank(
            zoneReport = zoneReport,
            currentZoneId = currentZoneKey,
            destinations = confirmedDestinationRoutes,
            shift = InMotionShiftBudget(
                targetNetEgp = targetNet,
                actualNetEgp = actualNetEgp,
                remainingMinutes = remainingMinutes,
                remainingKilometers = remainingKilometers,
            ),
            vehicle = vehicleCosts,
            nowEpochMillis = nowEpochMillis,
            evidenceSource = zoneEvidenceSource,
        )
    }
    val rankedDecisionZone = zoneRepositionReport?.recommendedZoneId?.let { zoneId ->
        ZonePerformanceIntelligenceEngine.toLiveEstimate(
            zoneReport.zones.firstOrNull { it.zoneId == zoneId },
            nowEpochMillis,
            evidenceSource = zoneEvidenceSource,
        )
    }
    val rankedDecisionRoute = zoneRepositionReport?.recommendedZoneId?.let { zoneId ->
        confirmedDestinationRoutes.firstOrNull { it.zoneId == zoneId }
    }
    val decisionAlternativeZone = if (confirmedDestinationRoutes.isNotEmpty()) {
        rankedDecisionZone
    } else alternativeZoneEstimate
    val decisionAlternativeTravelKm = if (confirmedDestinationRoutes.isNotEmpty()) {
        rankedDecisionRoute?.travelDistanceKm
    } else alternativeTravelKmText.toLocalizedDoubleOrNull()
    val decisionAlternativeTravelMinutes = if (confirmedDestinationRoutes.isNotEmpty()) {
        rankedDecisionRoute?.travelDurationMinutes
    } else alternativeTravelMinutesText.toLocalizedDoubleOrNull()

    val decision: InMotionDecision? = remember(
        inputsReady, telemetry, targetNet, actualNetEgp, remainingMinutes,
        remainingKilometers, vehicleCosts, pickupKmText, pickupMinutesText,
        currentZoneEstimate, decisionAlternativeZone, decisionAlternativeTravelKm,
        decisionAlternativeTravelMinutes, zoneRepositionReport, confirmedDestinationRoutes,
        nowEpochMillis
    ) {
        if (!inputsReady) null else LiveDrivingDecisionAdapter().evaluate(
            telemetry = telemetry,
            inputs = LiveShiftDecisionInputs(
                targetNetEgp = targetNet!!,
                actualNetEgp = actualNetEgp!!,
                remainingMinutes = remainingMinutes!!,
                remainingKilometers = remainingKilometers!!,
                vehicleCosts = vehicleCosts,
                currentZone = currentZoneEstimate,
                alternativeZone = decisionAlternativeZone,
                alternativeTravelKm = decisionAlternativeTravelKm,
                alternativeTravelMinutes = decisionAlternativeTravelMinutes,
                pickupRemainingKm = pickupKmText.toLocalizedDoubleOrNull(),
                pickupRemainingMinutes = pickupMinutesText.toLocalizedDoubleOrNull()
            ),
            nowEpochMillis = nowEpochMillis
        )
    }

    LaunchedEffect(
        decision?.phase,
        decision?.action,
        decision?.headlineArabic,
        telemetry.phase,
        telemetry.speedKmh,
        telemetry.lastFixEpochMillis,
        voiceOutputEnabled,
        nowEpochMillis / 5_000L
    ) {
        val message = inMotionVoiceAnnouncementGate.nextMessage(
            InMotionVoiceAnnouncementInput(
                phase = telemetry.phase,
                speedKmh = telemetry.speedKmh,
                lastLocationFixEpochMillis = telemetry.lastFixEpochMillis,
                nowEpochMillis = nowEpochMillis,
                voiceEnabled = voiceOutputEnabled,
                decision = decision,
            )
        )
        if (message != null) onSpeak(message)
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
        val zoneId = zoneSampleIdText.trim()
        val observedAt = ZoneOperatingSampleRules.parseObservedAtEpochMillis(zoneSampleEndTimeText)
        val net = zoneSampleNetText.toLocalizedDoubleOrNull()
        val minutes = zoneSampleMinutesText.toLocalizedDoubleOrNull()
        val kilometers = zoneSampleKilometersText.toLocalizedDoubleOrNull()
        val recordedAt = System.currentTimeMillis()

        if (activeShiftSession == null || activeShiftSession.pauseStartedAtEpochMillis != null) {
            storeStatus = "سجّل نافذة التشغيل أثناء شيفت نشط فقط."
            return
        }
        if (zoneId.isBlank() || observedAt == null || net == null || minutes == null || kilometers == null) {
            storeStatus = "أدخل المنطقة ووقت نهاية النافذة بصيغة YYYY-MM-DD HH:mm وصافيها ووقتها وكيلومترات تشغيلها."
            return
        }
        if (observedAt > recordedAt) {
            storeStatus = "وقت نهاية نافذة التشغيل لا يمكن أن يكون في المستقبل."
            return
        }
        if (recordedAt - observedAt > ZoneOperatingSampleRules.MAX_LOOKBACK_MILLIS) {
            storeStatus = "العينة أقدم من نافذة التسجيل المسموحة (6 ساعات)؛ لا تُسجّلها كدليل حديث."
            return
        }

        val sample = ZoneOperatingSample(
            id = UUID.randomUUID().toString(),
            zoneId = zoneId,
            recordedAtEpochMillis = recordedAt,
            observedAtEpochMillis = observedAt,
            actualNetEgp = net,
            operatingMinutes = minutes,
            operatingKilometers = kilometers,
        )
        val validation = runCatching { ZoneOperatingSampleRules.validate(sample) }
        if (validation.isFailure) {
            storeStatus = validation.exceptionOrNull()?.message ?: "بيانات نافذة التشغيل غير صالحة."
            return
        }

        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    driverOperationsStore.appendZoneOperatingSample(sample)
                    driverOperationsStore.load()
                }
            }.onSuccess { loaded ->
                operations = loaded
                zoneSampleEndTimeText = ""
                zoneSampleNetText = ""
                zoneSampleMinutesText = ""
                zoneSampleKilometersText = ""
                storeStatus = "تم حفظ نافذة التشغيل المشفّرة. حداثة الدليل تُحسب من وقت نهاية النافذة لا من وقت الإدخال."
            }.onFailure { error ->
                storeStatus = error.message ?: "تعذر حفظ نافذة التشغيل؛ لم نحذف أو نستبدل بيانات سابقة."
            }
        }
    }

    fun saveShiftBudget() {
        val target = targetNetText.toLocalizedDoubleOrNull()
        val planned = plannedMinutesText.toLocalizedDoubleOrNull()
        val maximumKm = shiftKilometersText.toLocalizedDoubleOrNull()
        val beforeKm = beforeTrackingKmText.toLocalizedDoubleOrNull()
        val timeValue = timeValueText.toLocalizedDoubleOrNull()
        val budget = DrivingShiftBudget(
            targetNetEgp = target,
            actualNetOverrideEgp = actualNetText.toLocalizedDoubleOrNull(),
            plannedMinutes = planned,
            maximumShiftKilometers = maximumKm,
            distanceBeforeTrackingKm = beforeKm,
            timeValueEgpPerHour = timeValue,
            pickupRemainingKm = pickupKmText.toLocalizedDoubleOrNull(),
            pickupRemainingMinutes = pickupMinutesText.toLocalizedDoubleOrNull()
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

    val screenInteractionAllowed = remember(telemetry, nowEpochMillis) {
        DrivingScreenInteractionGate.canInteract(telemetry, nowEpochMillis)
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
                TextButton(
                    onClick = { expanded = !expanded },
                    enabled = screenInteractionAllowed,
                ) {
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
                val moving = telemetry.speedKmh?.let { it.isFinite() && it >= 5.0 } == true
                val interactionLocked = !screenInteractionAllowed
                if (interactionLocked) {
                    Text(
                        if (moving) {
                            "أثناء الحركة: الشاشة للعرض فقط. التوصيات صوتية؛ لا تستخدم الأزرار أو الحقول حتى تتوقف بأمان."
                        } else {
                            "تم قفل أدوات الشاشة: يلزم GPS حديث وسرعة معروفة أقل من 5 كم/س، أو تجهيز أولي قبل بدء التتبع."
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
                if (telemetry.phase == DrivingPhase.SEARCHING_EMPTY) {
                    Text("ذكاء المناطق — من نتائج رحلاتك المكتملة", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(
                        "الرحلات المكتملة ذات المنطقة: ${zoneReport.taggedCompletedRideCount} · بلا منطقة: ${zoneReport.untaggedCompletedRideCount} · نوافذ التشغيل الكاملة: ${zoneReport.operatingWindowSampleCount} · مناطق متعلمة: ${zoneReport.zones.size}",
                        color = DrivingPanelMuted, fontSize = 9.sp
                    )
                    Text(
                        if (zoneEvidenceSource == ZonePerformanceEvidenceSource.OPERATING_WINDOW) {
                            "مصدر قرار المناطق الحالي: نوافذ تشغيل كاملة مؤكدة، من آخر 6 ساعات مع نافذة حديثة خلال 15 دقيقة."
                        } else {
                            "مصدر قرار المناطق الحالي: نتائج رحلات مكتملة مع وقت البحث المسجل. لا تُخلط نوافذ التشغيل والرحلات في مقارنة واحدة."
                        },
                        color = DrivingPanelMuted,
                        fontSize = 9.sp,
                    )
                    Text("تسجيل نافذة تشغيل مكتملة — أدخل وقت انتهائها الفعلي بتوقيت القاهرة", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    TextEntryField("اسم/رمز المنطقة", zoneSampleIdText) { zoneSampleIdText = it }
                    TextEntryField("نهاية النافذة: YYYY-MM-DD HH:mm", zoneSampleEndTimeText) { zoneSampleEndTimeText = it.take(16) }
                    NumberField("صافي النافذة الفعلي بالجنيه (يسمح بالخسارة)", zoneSampleNetText, allowNegative = true) { zoneSampleNetText = it }
                    NumberField("إجمالي وقت التشغيل بالدقائق", zoneSampleMinutesText) { zoneSampleMinutesText = it }
                    NumberField("إجمالي كيلومترات التشغيل", zoneSampleKilometersText) { zoneSampleKilometersText = it }
                    Button(
                        onClick = ::saveZoneOperatingSample,
                        enabled = activeShiftSession != null && activeShiftSession.pauseStartedAtEpochMillis == null,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B746E)),
                    ) { Text("حفظ نافذة التشغيل المكتملة") }

                    val offerFlowColor = when (currentZoneOfferFlowBriefing.status) {
                        ZoneOfferFlowBriefingStatus.LOW_QUALITY,
                        ZoneOfferFlowBriefingStatus.INVALID_EVIDENCE -> Color(0xFFFFD38A)
                        ZoneOfferFlowBriefingStatus.PROMISING -> DrivingPanelAccent
                        else -> DrivingPanelMuted
                    }
                    Text(
                        "إشارة العروض التي قيّمها التطبيق — آخر 30 دقيقة",
                        color = DrivingPanelText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    )
                    Text(
                        currentZoneOfferFlowBriefing.headlineArabic,
                        color = offerFlowColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    )
                    Text(
                        currentZoneOfferFlowBriefing.detailArabic,
                        color = DrivingPanelMuted,
                        fontSize = 9.sp,
                    )
                    currentZoneOfferFlowBriefing.observedDecisionCount?.let { count ->
                        Text(
                            "العينة: $count · قبول ${currentZoneOfferFlowBriefing.acceptCount} · انتظار ${currentZoneOfferFlowBriefing.waitCount} · ترك ${currentZoneOfferFlowBriefing.skipCount}" +
                                (currentZoneOfferFlowBriefing.belowConfiguredFloorsPercent?.let { " · انتظار/ترك ${it}٪" } ?: ""),
                            color = DrivingPanelText,
                            fontSize = 9.sp,
                        )
                    }
                    currentZoneOfferFlowBriefing.medianEstimatedNetEgp?.let { medianNet ->
                        Text(
                            "وسيط صافي العروض المقدّر في العينة: ${String.format(Locale.US, "%.2f", medianNet)} ج.م",
                            color = DrivingPanelMuted,
                            fontSize = 9.sp,
                        )
                    }
                    currentZoneOfferFlowBriefing.medianInterDecisionGapMinutes?.let { medianGap ->
                        Text(
                            "الفاصل الوسيط بين التقييمات المسجلة: ${String.format(Locale.US, "%.1f", medianGap)} دقيقة",
                            color = DrivingPanelMuted,
                            fontSize = 9.sp,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        (7..9).forEach { resolution ->
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                telemetryStore.updateZoneResolution(resolution)
                                            }
                                        }.onSuccess {
                                            DrivingTelemetryEventBus.publish(it)
                                            storeStatus = "تم ضبط دقة خلايا H3 إلى R$resolution؛ يُحدّث GPS الخلية التالية."
                                        }.onFailure {
                                            storeStatus = "تعذر تغيير دقة H3؛ لم نعتمد الإعداد."
                                        }
                                    }
                                },
                            ) {
                                Text(
                                    if (telemetry.zoneResolution == resolution) "✓ R$resolution" else "R$resolution",
                                    color = if (telemetry.zoneResolution == resolution) DrivingPanelAccent else DrivingPanelMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    Text(
                        "خلية GPS الحالية: ${telemetry.zoneCellId ?: "غير متاحة"} · الدقة R${telemetry.zoneResolution}",
                        color = DrivingPanelMuted, fontSize = 9.sp
                    )
                    OutlinedTextField(
                        value = currentZoneIdText,
                        onValueChange = { currentZoneIdText = it.take(64) },
                        label = { Text("تجاوز رمز GPS الحالي يدويًا (اختياري)", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = alternativeZoneIdText,
                        onValueChange = { alternativeZoneIdText = it.take(64) },
                        label = { Text("رمز المنطقة البديلة (فارغ = أفضل بديل مؤهل)", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    NumberField("مسافة الانتقال للبديل (كم)", alternativeTravelKmText) { alternativeTravelKmText = it }
                    NumberField("زمن الانتقال (دقيقة)", alternativeTravelMinutesText) { alternativeTravelMinutesText = it }
                    zoneReport.zones.take(4).forEach { zone ->
                        Text(
                            "${zone.zoneId} · ${zone.completedSampleCount} عينة · ${String.format(Locale.US, "%.0f", zone.medianNetPerHourEgp)} ج.م/س · ${String.format(Locale.US, "%.1f", zone.medianNetPerKmEgp)} ج.م/كم · انتظار ${String.format(Locale.US, "%.0f", zone.medianWaitBeforeRideMinutes)} د",
                            color = DrivingPanelMuted, fontSize = 9.sp
                        )
                    }
                    Text(
                        "ترتيب عدة وجهات — سطر لكل منطقة: zoneId|المسافة_كم|الوقت_دقيقة",
                        color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 11.sp
                    )
                    OutlinedTextField(
                        value = destinationRoutesText,
                        onValueChange = {
                            destinationRoutesText = it.take(2_500)
                            confirmedDestinationRoutes = emptyList()
                            destinationRouteStatus = "تغيرت البيانات؛ اضغط اعتماد تحديث المسارات لإعادة التحقق."
                        },
                        label = { Text("مثال: 881...|3.2|11", fontSize = 10.sp) },
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            val confirmedAt = System.currentTimeMillis()
                            nowEpochMillis = confirmedAt
                            val parsed = ZoneRepositionRouteParser.parse(
                                input = destinationRoutesText,
                                observedAtEpochMillis = confirmedAt,
                            )
                            if (parsed.error == null) {
                                confirmedDestinationRoutes = parsed.routes
                                destinationRouteStatus = "تم اعتماد ${parsed.routes.size} مسارات. صلاحيتها دقيقتان فقط؛ حدّثها بعد ذلك."
                            } else {
                                confirmedDestinationRoutes = emptyList()
                                destinationRouteStatus = parsed.error
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B746E)),
                    ) { Text("اعتماد تحديث المسارات") }
                    Text(destinationRouteStatus, color = DrivingPanelMuted, fontSize = 9.sp)
                    zoneRepositionReport?.let { report ->
                        report.blockingReason?.let {
                            Text("لا توجد توصية انتقال: $it", color = Color(0xFFFFD38A), fontSize = 10.sp)
                        }
                        if (report.recommendedZoneId != null) {
                            Text(
                                "أفضل انتقال محسوب: ${report.recommendedZoneId}",
                                color = DrivingPanelAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            )
                        } else if (report.blockingReason == null) {
                            Text(
                                "لا توجد وجهة تتجاوز حد التفوق المطلوب بعد خصم التكلفة.",
                                color = DrivingPanelMuted,
                                fontSize = 10.sp,
                            )
                        }
                        report.assessments.forEach { assessment ->
                            val statusLabel = when (assessment.status) {
                                ZoneRepositionStatus.RECOMMEND_MOVE -> "مناسب للتحرك"
                                ZoneRepositionStatus.BELOW_REQUIRED_ADVANTAGE -> "ابقَ في مكانك"
                                ZoneRepositionStatus.NEEDS_ROUTE -> "بيانات الطريق ناقصة"
                                ZoneRepositionStatus.STALE_ROUTE -> "حدّث الطريق"
                                ZoneRepositionStatus.INFEASIBLE -> "غير ممكن ضمن الوردية"
                                ZoneRepositionStatus.UNUSABLE_ZONE_EVIDENCE -> "عينة المنطقة غير كافية"
                            }
                            Text(
                                "${assessment.rank}. ${assessment.zoneId} — $statusLabel",
                                color = if (assessment.status == ZoneRepositionStatus.RECOMMEND_MOVE) DrivingPanelAccent else DrivingPanelText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                            )
                            assessment.expectedAdvantageEgp?.let { advantage ->
                                Text(
                                    "الميزة المتوقعة: ${String.format(Locale.US, "%.2f", advantage)} ج.م · تكلفة الانتقال: ${String.format(Locale.US, "%.2f", assessment.repositionCostEgp ?: 0.0)} ج.م",
                                    color = DrivingPanelMuted,
                                    fontSize = 9.sp,
                                )
                            }
                            Text(assessment.reason, color = DrivingPanelMuted, fontSize = 9.sp)
                        }
                    }
                    Text(
                        "محرك الترتيب لا يجلب الطرق تلقائيًا. أدخل المسافة والزمن من مصدر ملاحة موثوق، ثم حدّثهما خلال دقيقتين. أثناء الحركة لا تستخدم الحقول؛ لا ينفذ التطبيق انتقالًا تلقائيًا.",
                        color = Color(0xFFFFD38A),
                        fontSize = 9.sp
                    )
                    Text(
                        "القرار الحي يحتاج خمس عينات حديثة من نفس مصدر الدليل لكل منطقة، وقياسًا صالحًا لمسافة وزمن الانتقال. ترك المنطقة البديلة فارغًا يجعل النظام يختار أعلى بديل مؤهل من سجلّك.",
                        color = DrivingPanelMuted, fontSize = 9.sp
                    )
                }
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
                    if (telemetry.phase == DrivingPhase.SEARCHING_EMPTY && currentZoneEstimate == null) {
                        Text(
                            "لا توجد منطقة حالية مؤهلة: يلزم خمس عينات حديثة من مصدر واحد فقط؛ إما رحلات مكتملة موثقة أو نوافذ تشغيل مكتملة.",
                            color = DrivingPanelMuted, fontSize = 10.sp
                        )
                    } else if (telemetry.phase == DrivingPhase.SEARCHING_EMPTY && alternativeZoneEstimate == null) {
                        Text(
                            "لا يوجد بديل مؤهل حاليًا. لن أخمّن الطلب أو أوصي بانتقال دون أدلة كافية.",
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
            if (notificationPermissionMissing) {
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                            )
                        }.onFailure {
                            storeStatus = "تعذر فتح إعدادات الإشعارات؛ افتح إعدادات التطبيق يدويًا."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("فتح إعدادات إشعارات التطبيق")
                }
            }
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


private fun String.toLocalizedDoubleOrNull(): Double? = LocalizedDecimalInput.parse(this)
