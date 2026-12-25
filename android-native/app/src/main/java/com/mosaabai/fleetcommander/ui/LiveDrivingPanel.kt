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
import com.mosaabai.fleetcommander.intelligence.CaptainDecisionEvidenceAdapter
import com.mosaabai.fleetcommander.intelligence.CaptainDecisionEvidenceInput
import com.mosaabai.fleetcommander.intelligence.CaptainIntelligenceInput
import com.mosaabai.fleetcommander.intelligence.CaptainIntelligenceOrchestrator
import com.mosaabai.fleetcommander.intelligence.CaptainIntelligenceReport
import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.core.ShiftSessionPolicy
import com.mosaabai.fleetcommander.driving.DrivingPhase
import com.mosaabai.fleetcommander.driving.DrivingDecisionEventBus
import com.mosaabai.fleetcommander.driving.DrivingDecisionAnnouncementGate
import com.mosaabai.fleetcommander.driving.DrivingDecisionStabilityGate
import com.mosaabai.fleetcommander.driving.UnifiedDrivingDecision
import com.mosaabai.fleetcommander.driving.UnifiedDrivingDecisionFrame
import com.mosaabai.fleetcommander.driving.UnifiedDrivingDecisionLoop
import com.mosaabai.fleetcommander.driving.UnifiedDrivingAction
import com.mosaabai.fleetcommander.driving.UnifiedDrivingDecisionStatus
import com.mosaabai.fleetcommander.driving.ShiftDistanceBudgetPolicy
import com.mosaabai.fleetcommander.driving.ShiftDistanceBudgetStatus
import com.mosaabai.fleetcommander.driving.EmptySearchCostEngine
import com.mosaabai.fleetcommander.driving.EmptySearchCostStatus
import com.mosaabai.fleetcommander.driving.DrivingScreenInteractionGate
import com.mosaabai.fleetcommander.driving.DrivingShiftBudget
import com.mosaabai.fleetcommander.driving.DrivingTelemetryEventBus
import com.mosaabai.fleetcommander.driving.DrivingTelemetrySnapshot
import com.mosaabai.fleetcommander.driving.DrivingTelemetryStore
import com.mosaabai.fleetcommander.driving.GpsSignalFreshnessPolicy
import com.mosaabai.fleetcommander.driving.GpsSignalFreshnessStatus
import com.mosaabai.fleetcommander.driving.ZoneIdentifierPolicy
import com.mosaabai.fleetcommander.driving.LiveDrivingDecisionAdapter
import com.mosaabai.fleetcommander.driving.LiveShiftDecisionInputs
import com.mosaabai.fleetcommander.driving.LocationForegroundService
import com.mosaabai.fleetcommander.driving.LocationTrackingPermissionBlockReason
import com.mosaabai.fleetcommander.driving.LocationTrackingPermissionPolicy
import com.mosaabai.fleetcommander.operations.DriverOperationsState
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationEngine
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationStatus
import com.mosaabai.fleetcommander.operations.RideLogStatus
import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import com.mosaabai.fleetcommander.operations.ZoneOperatingSampleRules
import com.mosaabai.fleetcommander.shift.DriverInteractionMode
import com.mosaabai.fleetcommander.shift.InMotionDecision
import com.mosaabai.fleetcommander.shift.InMotionVehicleCosts
import com.mosaabai.fleetcommander.shift.InMotionShiftBudget
import com.mosaabai.fleetcommander.shift.ZonePerformanceEvidenceSource
import com.mosaabai.fleetcommander.shift.ZonePerformanceIntelligenceEngine
import com.mosaabai.fleetcommander.shift.OfferFlowIntelligenceEngine
import com.mosaabai.fleetcommander.shift.ZoneOfferFlowBriefingEngine
import com.mosaabai.fleetcommander.shift.ZoneOfferFlowBriefingStatus
import com.mosaabai.fleetcommander.shift.ZoneRepositionRankingEngine
import com.mosaabai.fleetcommander.shift.ZoneRepositionReport
import com.mosaabai.fleetcommander.shift.ZoneRepositionRouteInput
import com.mosaabai.fleetcommander.shift.ZoneRepositionRouteParser
import com.mosaabai.fleetcommander.shift.ZoneRepositionStatus
import com.mosaabai.fleetcommander.shift.ZoneRouteFreshnessPolicy
import com.mosaabai.fleetcommander.shift.ZoneRouteFreshnessStatus
import com.mosaabai.fleetcommander.shift.ZoneRecommendationStabilityGate
import com.mosaabai.fleetcommander.shift.ZoneRecommendationStabilityState
import com.mosaabai.fleetcommander.shift.ZoneRecommendationStabilityStatus
import com.mosaabai.fleetcommander.shift.ShiftGoalForecastEngine
import com.mosaabai.fleetcommander.shift.ShiftForecastStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

private val DrivingPanelBackground = FleetDesignTokens.Surface
private val DrivingPanelText = FleetDesignTokens.TextPrimary
private val DrivingPanelMuted = FleetDesignTokens.TextMuted
private val DrivingPanelAccent = FleetDesignTokens.Accent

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
    var gpsGapDistanceCorrectionText by remember { mutableStateOf("") }
    var timeValueText by remember { mutableStateOf("") }
    var pickupKmText by remember { mutableStateOf("") }
    var pickupMinutesText by remember { mutableStateOf("") }
    var currentZoneIdText by remember { mutableStateOf("") }
    var alternativeZoneIdText by remember { mutableStateOf("") }
    var alternativeTravelKmText by remember { mutableStateOf("") }
    var alternativeTravelMinutesText by remember { mutableStateOf("") }
    var alternativeRouteConfirmedAtEpochMillis by remember { mutableStateOf<Long?>(null) }
    var alternativeRouteStatus by remember { mutableStateOf("أدخل المنطقة ومسافة وزمن الطريق ثم اعتمد المسار.") }
    var destinationRoutesText by remember { mutableStateOf("") }
    var confirmedDestinationRoutes by remember { mutableStateOf<List<ZoneRepositionRouteInput>>(emptyList()) }
    var destinationRouteStatus by remember { mutableStateOf("أدخل وجهات ومسارات ثم اعتمد تحديثها.") }
    var operatingSampleZoneIdText by remember { mutableStateOf("") }
    var operatingSampleNetText by remember { mutableStateOf("") }
    var operatingSampleMinutesText by remember { mutableStateOf("") }
    var operatingSampleKilometersText by remember { mutableStateOf("") }
    var operatingSampleAgeMinutesText by remember { mutableStateOf("") }
    var operatingSampleSaving by remember { mutableStateOf(false) }
    var operatingSampleStatus by remember { mutableStateOf("سجّل نافذة مكتملة فقط؛ لا تُدخل تقديرات أو نافذة ما زالت جارية.") }
    var nowEpochMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    val gpsFreshness = GpsSignalFreshnessPolicy.evaluate(
        telemetry.lastFixEpochMillis,
        nowEpochMillis,
    )
    val gpsFreshnessLabel = when (gpsFreshness.status) {
        GpsSignalFreshnessStatus.NO_FIX -> "لم تصل قراءة GPS بعد"
        GpsSignalFreshnessStatus.INVALID_TIME -> "وقت قراءة GPS غير صالح"
        GpsSignalFreshnessStatus.FRESH -> "إشارة GPS حديثة · ${gpsFreshness.ageMillis!! / 1_000L} ث"
        GpsSignalFreshnessStatus.AGING -> "إشارة GPS تتأخر · ${gpsFreshness.ageMillis!! / 1_000L} ث"
        GpsSignalFreshnessStatus.STALE ->
            "إشارة GPS قديمة · ${gpsFreshness.ageMillis!! / 1_000L} ث — لا تعتمد عليها للتحرك"
    }
    val gpsFreshnessColor = when (gpsFreshness.status) {
        GpsSignalFreshnessStatus.FRESH -> DrivingPanelAccent
        GpsSignalFreshnessStatus.AGING,
        GpsSignalFreshnessStatus.STALE,
        GpsSignalFreshnessStatus.INVALID_TIME -> Color(0xFFFFD38A)
        GpsSignalFreshnessStatus.NO_FIX -> DrivingPanelMuted
    }
    val liveOfferDecisionSnapshot by DrivingDecisionEventBus.current.collectAsState()
    val latestRideOffer = liveOfferDecisionSnapshot?.offer
    val latestRideOfferDecision = liveOfferDecisionSnapshot?.decision
    val drivingDecisionStabilityGate = remember { DrivingDecisionStabilityGate() }
    val drivingDecisionAnnouncementGate = remember { DrivingDecisionAnnouncementGate() }
    var unifiedDrivingDecision by remember { mutableStateOf<UnifiedDrivingDecision?>(null) }
    var captainIntelligenceReport by remember { mutableStateOf<CaptainIntelligenceReport?>(null) }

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

    LaunchedEffect(
        telemetry.shiftId,
        telemetry.unobservedGapCount,
        telemetry.shiftBudget.gpsGapDistanceCorrectionKm,
    ) {
        val budget = telemetry.shiftBudget
        targetNetText = budget.targetNetEgp?.let { it.toString() }.orEmpty()
        actualNetText = budget.actualNetOverrideEgp?.let { it.toString() }.orEmpty()
        plannedMinutesText = budget.plannedMinutes?.let { it.toString() }.orEmpty()
        shiftKilometersText = budget.maximumShiftKilometers?.let { it.toString() }.orEmpty()
        beforeTrackingKmText = budget.distanceBeforeTrackingKm?.let { it.toString() }.orEmpty()
        gpsGapDistanceCorrectionText = budget.gpsGapDistanceCorrectionKm?.let { it.toString() }.orEmpty()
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
    val shiftDistanceBudget = ShiftDistanceBudgetPolicy.evaluate(
        maximumShiftKilometers = maximumShiftKm,
        distanceBeforeTrackingKm = distanceBeforeTrackingKm,
        observedDistanceKm = telemetry.accumulatedDistanceKm,
        unobservedGapCount = telemetry.unobservedGapCount,
        gpsGapDistanceCorrectionKm = gpsGapDistanceCorrectionText.toLocalizedDoubleOrNull(),
    )
    val remainingKilometers = shiftDistanceBudget.remainingKilometers

    val profile = operations.vehicleProfile
    val emptySearchCostEstimate = EmptySearchCostEngine.evaluate(
        observedEmptySearchDistanceKm = telemetry.emptySearchDistanceKm,
        fuelConsumptionLitersPer100Km = profile?.fuelConsumptionLitersPer100Km,
        fuelPriceEgpPerLiter = profile?.fuelPriceEgpPerLiter,
        maintenanceCostEgpPerKm = profile?.maintenanceCostEgpPerKm,
        blendedFuelCostEgpPerKm = profile?.blendedFuelCostEgpPerKm,
        unobservedGapCount = telemetry.unobservedGapCount,
    )
    val vehicleProfileForCosts = profile?.takeIf { saved ->
        (saved.blendedFuelCostEgpPerKm != null ||
            (saved.fuelConsumptionLitersPer100Km != null && saved.fuelPriceEgpPerLiter != null)) &&
            saved.maintenanceCostEgpPerKm != null
    }
    val rentalRate = VehicleRentalAllocationEngine.rate(vehicleProfileForCosts)
    val rentalCostPerMinute = when (rentalRate.status) {
        VehicleRentalAllocationStatus.NO_RENT_CONFIRMED -> 0.0
        VehicleRentalAllocationStatus.READY -> rentalRate.rateEgpPerMinute
        VehicleRentalAllocationStatus.NEEDS_DATA,
        VehicleRentalAllocationStatus.INVALID_INPUT -> null
    }
    val vehicleCosts = if (
        vehicleProfileForCosts != null && timeValue != null && rentalCostPerMinute != null
    ) {
        InMotionVehicleCosts(
            fuelConsumptionLitersPer100Km = vehicleProfileForCosts.fuelConsumptionLitersPer100Km,
            fuelPriceEgpPerLiter = vehicleProfileForCosts.fuelPriceEgpPerLiter,
            maintenanceCostEgpPerKm = vehicleProfileForCosts.maintenanceCostEgpPerKm!!,
            timeValueEgpPerHour = timeValue,
            blendedFuelCostEgpPerKm = vehicleProfileForCosts.blendedFuelCostEgpPerKm,
            rentalCostEgpPerMinute = rentalCostPerMinute,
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
    val currentZoneKey = ZoneIdentifierPolicy.resolve(currentZoneIdText, telemetry.zoneCellId)
    val currentZoneEstimate = ZonePerformanceIntelligenceEngine.toLiveEstimate(
        zoneReport.zones.firstOrNull { it.zoneId == currentZoneKey },
        nowEpochMillis,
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
        )
    } else {
        ZonePerformanceIntelligenceEngine.toLiveEstimate(
            zoneReport.zones.firstOrNull { it.zoneId == alternativeZoneIdText.trim() },
            nowEpochMillis,
        )
    }
    val manualAlternativeTravelKm = alternativeTravelKmText.toLocalizedDoubleOrNull()
    val manualAlternativeTravelMinutes = alternativeTravelMinutesText.toLocalizedDoubleOrNull()
    val manualRouteFreshness = ZoneRouteFreshnessPolicy.evaluate(
        distanceKm = manualAlternativeTravelKm,
        durationMinutes = manualAlternativeTravelMinutes,
        confirmedAtEpochMillis = alternativeRouteConfirmedAtEpochMillis,
        nowEpochMillis = nowEpochMillis,
    )
    val manualRouteUsable = manualRouteFreshness.isUsable &&
        alternativeZoneIdText.trim().isNotEmpty()

    val inputsReady = activeShiftSession != null &&
        activeShiftSession.pauseStartedAtEpochMillis == null &&
        targetNet != null && actualNetEgp != null &&
        remainingMinutes != null && remainingKilometers != null

    val shiftGoalForecast = if (
        inputsReady && targetNet != null && actualNetEgp != null &&
        remainingMinutes != null && remainingKilometers != null
    ) {
        ShiftGoalForecastEngine.evaluate(
            shift = InMotionShiftBudget(
                targetNetEgp = targetNet,
                actualNetEgp = actualNetEgp,
                remainingMinutes = remainingMinutes,
                remainingKilometers = remainingKilometers,
            ),
            currentZone = currentZoneEstimate,
            nowEpochMillis = nowEpochMillis,
        )
    } else null

    val movementSignalUsable = gpsFreshness.canAuthorizeMovementRecommendation
    val zoneRepositionReport: ZoneRepositionReport? = remember(
        zoneReport, currentZoneKey, confirmedDestinationRoutes, targetNet, actualNetEgp,
        remainingMinutes, remainingKilometers, vehicleCosts, nowEpochMillis, telemetry.phase,
        gpsFreshness.status
    ) {
        if (!movementSignalUsable || telemetry.phase != DrivingPhase.SEARCHING_EMPTY ||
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
        )
    }
    // Read-only evidence synthesis; it informs the decision but does not perform movement.
    val evidenceRouteInputs = remember(
        confirmedDestinationRoutes,
        manualRouteUsable,
        alternativeZoneIdText,
        manualAlternativeTravelKm,
        manualAlternativeTravelMinutes,
        alternativeRouteConfirmedAtEpochMillis,
    ) {
        buildList {
            addAll(confirmedDestinationRoutes)
            if (manualRouteUsable) {
                add(
                    ZoneRepositionRouteInput(
                        zoneId = alternativeZoneIdText.trim(),
                        travelDistanceKm = manualAlternativeTravelKm,
                        travelDurationMinutes = manualAlternativeTravelMinutes,
                        observedAtEpochMillis = alternativeRouteConfirmedAtEpochMillis,
                    ),
                )
            }
        }
    }
    val decisionEvidenceReport = remember(
        nowEpochMillis,
        telemetry,
        activeShiftSession,
        targetNet,
        actualNetEgp,
        remainingMinutes,
        remainingKilometers,
        profile,
        timeValue,
        currentZoneEstimate,
        latestRideOffer,
        evidenceRouteInputs,
    ) {
        CaptainDecisionEvidenceAdapter.evaluate(
            CaptainDecisionEvidenceInput(
                nowEpochMillis = nowEpochMillis,
                telemetry = telemetry,
                activeShift = activeShiftSession,
                targetNetEgp = targetNet,
                actualNetEgp = actualNetEgp,
                remainingMinutes = remainingMinutes,
                remainingKilometers = remainingKilometers,
                vehicleProfile = profile,
                timeValueEgpPerHour = timeValue,
                currentZone = currentZoneEstimate,
                latestOffer = latestRideOffer,
                confirmedRoutes = evidenceRouteInputs,
            ),
        )
    }

    val rawMovementCandidateZoneId = when {
        confirmedDestinationRoutes.isNotEmpty() -> zoneRepositionReport?.recommendedZoneId
        manualRouteUsable -> alternativeZoneEstimate?.zoneId
        else -> null
    }
    val zoneRecommendationGate = remember { ZoneRecommendationStabilityGate() }
    var zoneRecommendationStability by remember {
        mutableStateOf(ZoneRecommendationStabilityState.EMPTY)
    }
    LaunchedEffect(
        rawMovementCandidateZoneId,
        movementSignalUsable,
        telemetry.phase,
        nowEpochMillis / 5_000L,
    ) {
        zoneRecommendationStability = if (
            movementSignalUsable && telemetry.phase == DrivingPhase.SEARCHING_EMPTY
        ) {
            zoneRecommendationGate.observe(rawMovementCandidateZoneId, nowEpochMillis)
        } else {
            zoneRecommendationGate.reset()
        }
    }
    val stableMovementZoneId = zoneRecommendationStability.confirmedZoneId
    val rankedDecisionZone = stableMovementZoneId?.let { zoneId ->
        ZonePerformanceIntelligenceEngine.toLiveEstimate(
            zoneReport.zones.firstOrNull { it.zoneId == zoneId },
            nowEpochMillis,
        )
    }
    val rankedDecisionRoute = stableMovementZoneId?.let { zoneId ->
        confirmedDestinationRoutes.firstOrNull { it.zoneId == zoneId }
    }
    val decisionAlternativeZone = when {
        confirmedDestinationRoutes.isNotEmpty() -> rankedDecisionZone
        manualRouteUsable && stableMovementZoneId == alternativeZoneEstimate?.zoneId -> alternativeZoneEstimate
        else -> null
    }
    val decisionAlternativeTravelKm = when {
        confirmedDestinationRoutes.isNotEmpty() -> rankedDecisionRoute?.travelDistanceKm
        manualRouteUsable && stableMovementZoneId == alternativeZoneEstimate?.zoneId -> manualAlternativeTravelKm
        else -> null
    }
    val decisionAlternativeTravelMinutes = when {
        confirmedDestinationRoutes.isNotEmpty() -> rankedDecisionRoute?.travelDurationMinutes
        manualRouteUsable && stableMovementZoneId == alternativeZoneEstimate?.zoneId -> manualAlternativeTravelMinutes
        else -> null
    }

    val decision: InMotionDecision? = remember(
        inputsReady, telemetry, targetNet, actualNetEgp, remainingMinutes,
        remainingKilometers, vehicleCosts, pickupKmText, pickupMinutesText,
        currentZoneEstimate, decisionAlternativeZone, decisionAlternativeTravelKm,
        decisionAlternativeTravelMinutes, zoneRepositionReport, confirmedDestinationRoutes,
        manualRouteFreshness.status, alternativeRouteConfirmedAtEpochMillis,
        stableMovementZoneId, nowEpochMillis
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
        latestRideOffer,
        latestRideOfferDecision,
        decision,
        telemetry.phase,
        telemetry.speedKmh,
        gpsFreshness.status,
        stableMovementZoneId,
        decisionEvidenceReport,
        shiftGoalForecast,
        currentZoneOfferFlowBriefing,
        zoneRepositionReport,
        evidenceRouteInputs,
        manualRouteUsable,
        alternativeZoneIdText,
        nowEpochMillis / 5_000L,
    ) {
        val rawUnifiedDecision = UnifiedDrivingDecisionLoop.evaluate(
            UnifiedDrivingDecisionFrame(
                phase = telemetry.phase,
                speedKmh = telemetry.speedKmh,
                gpsFreshness = gpsFreshness.status,
                latestOffer = latestRideOffer,
                // This card is published only for the same current live offer ID.
                offerDecision = latestRideOfferDecision,
                motionDecision = decision,
                confirmedMovementZoneId = stableMovementZoneId,
                nowEpochMillis = nowEpochMillis,
            ),
        )
        val stableDecision = drivingDecisionStabilityGate.apply(rawUnifiedDecision, nowEpochMillis)
        val synthesis = CaptainIntelligenceOrchestrator.reconcile(
            CaptainIntelligenceInput(
                nowEpochMillis = nowEpochMillis,
                phase = telemetry.phase,
                decision = stableDecision,
                evidence = decisionEvidenceReport,
                shiftForecast = shiftGoalForecast,
                zoneOfferFlow = currentZoneOfferFlowBriefing,
                zoneReposition = zoneRepositionReport,
                stableMovementZoneId = stableMovementZoneId,
                confirmedRouteZoneIds = evidenceRouteInputs.mapTo(linkedSetOf()) { it.zoneId },
                manualConfirmedRouteZoneId = alternativeZoneIdText.trim()
                    .takeIf { manualRouteUsable },
                latestOfferId = latestRideOffer?.id,
            ),
        )
        captainIntelligenceReport = synthesis
        unifiedDrivingDecision = synthesis.finalDecision
    }

    LaunchedEffect(unifiedDrivingDecision, voiceOutputEnabled, nowEpochMillis / 5_000L) {
        val message = drivingDecisionAnnouncementGate.nextMessage(
            unifiedDrivingDecision,
            voiceOutputEnabled,
            nowEpochMillis,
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
        if (operatingSampleSaving) return
        val zoneId = ZoneIdentifierPolicy.resolve(operatingSampleZoneIdText, telemetry.zoneCellId)
        val net = operatingSampleNetText.toLocalizedDoubleOrNull()
        val minutes = operatingSampleMinutesText.toLocalizedDoubleOrNull()
        val kilometers = operatingSampleKilometersText.toLocalizedDoubleOrNull()
        val ageMinutes = operatingSampleAgeMinutesText.toLocalizedDoubleOrNull()
        if (activeShiftSession == null || activeShiftSession.pauseStartedAtEpochMillis != null) {
            operatingSampleStatus = "يلزم شيفت نشط وغير متوقف لتسجيل نافذة التشغيل."
            return
        }
        if (zoneId == null || net == null || minutes == null || kilometers == null ||
            ageMinutes == null || !ageMinutes.isFinite() || ageMinutes !in 0.0..360.0 ||
            ageMinutes % 1.0 != 0.0
        ) {
            operatingSampleStatus = "أدخل رمز منطقة صالحًا أو اتركه فارغًا لاستخدام خلية GPS الحالية، مع صافي فعلي ووقت ومسافة وعمر نافذة صالح."
            return
        }
        val recordedAt = System.currentTimeMillis()
        val observedAt = recordedAt - ageMinutes.toLong() * 60_000L
        val sample = ZoneOperatingSample(
            id = UUID.randomUUID().toString(),
            zoneId = zoneId,
            observedAtEpochMillis = observedAt,
            recordedAtEpochMillis = recordedAt,
            actualNetEgp = net,
            operatingMinutes = minutes,
            operatingKilometers = kilometers,
        )
        val validation = runCatching {
            ZoneOperatingSampleRules.validate(sample, recordedAt)
        }.exceptionOrNull()
        if (validation != null) {
            operatingSampleStatus = validation.message ?: "بيانات نافذة التشغيل غير صالحة."
            return
        }
        operatingSampleSaving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    driverOperationsStore.appendZoneOperatingSample(sample)
                }
                operations = withContext(Dispatchers.IO) { driverOperationsStore.load() }
                nowEpochMillis = System.currentTimeMillis()
                operatingSampleNetText = ""
                operatingSampleMinutesText = ""
                operatingSampleKilometersText = ""
                operatingSampleAgeMinutesText = ""
                operatingSampleStatus = "تم حفظ نافذة التشغيل كاملة لمنطقة $zoneId. وقت انتهائها منفصل عن وقت إدخالها."
                storeStatus = "تم حفظ دليل نافذة تشغيل مشفر على الجهاز."
            } catch (error: Exception) {
                operatingSampleStatus = error.message ?: "تعذر حفظ نافذة التشغيل؛ لم نغيّر السجل."
            } finally {
                operatingSampleSaving = false
            }
        }
    }

    fun saveShiftBudget() {
        val target = targetNetText.toLocalizedDoubleOrNull()
        val planned = plannedMinutesText.toLocalizedDoubleOrNull()
        val maximumKm = shiftKilometersText.toLocalizedDoubleOrNull()
        val beforeKm = beforeTrackingKmText.toLocalizedDoubleOrNull()
        val gpsGapCorrection = gpsGapDistanceCorrectionText.toLocalizedDoubleOrNull()
        val timeValue = timeValueText.toLocalizedDoubleOrNull()
        val budget = DrivingShiftBudget(
            targetNetEgp = target,
            actualNetOverrideEgp = actualNetText.toLocalizedDoubleOrNull(),
            plannedMinutes = planned,
            maximumShiftKilometers = maximumKm,
            distanceBeforeTrackingKm = beforeKm,
            gpsGapDistanceCorrectionKm = gpsGapCorrection,
            timeValueEgpPerHour = timeValue,
            pickupRemainingKm = pickupKmText.toLocalizedDoubleOrNull(),
            pickupRemainingMinutes = pickupMinutesText.toLocalizedDoubleOrNull()
        )
        if (target == null || planned == null || maximumKm == null || beforeKm == null ||
            (gpsGapDistanceCorrectionText.isNotBlank() && gpsGapCorrection == null) ||
            !budget.isValid()
        ) {
            storeStatus = "أكمل هدف الدخل والمدة وحد الكيلومترات والمسافة السابقة، وتأكد أن تصحيح انقطاع GPS رقم صالح غير سالب."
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
        shape = FleetDesignTokens.CardShape,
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

            Text(
                text = gpsFreshnessLabel,
                color = gpsFreshnessColor,
                fontSize = 10.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "المسافة الكلية: ${String.format(Locale.US, "%.2f", telemetry.accumulatedDistanceKm)} كم",
                    color = DrivingPanelText, fontSize = 11.sp
                )
                Text(
                    "السرعة: ${telemetry.speedKmh?.let { String.format(Locale.US, "%.0f", it) + " كم/س" } ?: "غير متاحة"}",
                    color = DrivingPanelText, fontSize = 11.sp
                )
            }
            Text(
                "بحث فارغ: ${String.format(Locale.US, "%.2f", telemetry.emptySearchDistanceKm)} كم · وصول غير مدفوع: ${String.format(Locale.US, "%.2f", telemetry.unpaidPickupDistanceKm)} كم · مع راكب: ${String.format(Locale.US, "%.2f", telemetry.passengerTripDistanceKm)} كم",
                color = DrivingPanelMuted,
                fontSize = 9.sp,
            )
            if (telemetry.unobservedGapCount > 0) {
                Text(
                    "انقطاعات GPS غير مسوّاة: ${telemetry.unobservedGapCount} — ميزانية المسافة لا تُستخدم حتى مراجعة عداد السيارة.",
                    color = Color(0xFFFFD38A),
                    fontSize = 9.sp,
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
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        PhaseButton("رجوع فارغ", DrivingPhase.EMPTY_RETURNING, telemetry.phase, ::choosePhase)
                        PhaseButton("انتقال منطقة", DrivingPhase.REPOSITIONING, telemetry.phase, ::choosePhase)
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
                if (telemetry.unobservedGapCount > 0) {
                    Text(
                        "تم رصد ${telemetry.unobservedGapCount} انقطاع/إعادة تهيئة GPS. لا نعرف المسافة المقطوعة أثناءها؛ راجع عداد الرحلة وأدخل مجموع الكيلومترات التي قطعتها خلالها. لا تكتب صفرًا إلا إذا لم تتحرك.",
                        color = Color(0xFFFFD38A),
                        fontSize = 10.sp,
                    )
                    NumberField(
                        "مجموع كيلومترات القيادة أثناء انقطاعات GPS (من عداد السيارة)",
                        gpsGapDistanceCorrectionText,
                    ) { gpsGapDistanceCorrectionText = it }
                }
                NumberField("قيمة ساعة وقتك بالجنيه (اختياري)", timeValueText) { timeValueText = it }
                if (telemetry.phase == DrivingPhase.SEARCHING_EMPTY) {
                    val emptyCostColor = when (emptySearchCostEstimate.status) {
                        EmptySearchCostStatus.READY -> DrivingPanelAccent
                        EmptySearchCostStatus.PARTIAL_DUE_TO_GPS_GAPS,
                        EmptySearchCostStatus.NEEDS_VEHICLE_PROFILE,
                        EmptySearchCostStatus.INVALID -> Color(0xFFFFD38A)
                    }
                    Text(
                        "تكلفة حركة البحث الفارغ المرصودة",
                        color = DrivingPanelText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    )
                    Text(
                        emptySearchCostEstimate.knownCostSubtotalEgp?.let {
                            "وقود وصيانة تقديريًا: ${String.format(Locale.US, "%.2f", it)} ج.م"
                        } ?: emptySearchCostEstimate.reasonArabic,
                        color = emptyCostColor,
                        fontSize = 10.sp,
                    )
                    Text(
                        emptySearchCostEstimate.reasonArabic,
                        color = DrivingPanelMuted,
                        fontSize = 9.sp,
                    )
                    Text("ذكاء المناطق — من نتائج رحلاتك المكتملة", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(
                        "الرحلات المؤهلة: ${zoneReport.taggedCompletedRideCount} · بدون منطقة: ${zoneReport.untaggedCompletedRideCount} · مناطق متعلمة: ${zoneReport.zones.size}",
                        color = DrivingPanelMuted, fontSize = 9.sp
                    )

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
                        "قراءات GPS المرفوضة: ${telemetry.rejectedFixCount}",
                        color = DrivingPanelMuted,
                        fontSize = 9.sp
                    )
                    Text(
                        "خلية GPS الحالية: ${telemetry.zoneCellId ?: "غير متاحة"} · الدقة R${telemetry.zoneResolution}",
                        color = DrivingPanelMuted, fontSize = 9.sp
                    )
                    H3LocalZoneGridPanel(
                        currentCellId = telemetry.zoneCellId,
                        resolution = telemetry.zoneResolution,
                        samples = operations.zoneOperatingSamples,
                    )
                    Text("تسجيل نافذة تشغيل مكتملة", color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text(
                        "سجّل منطقة واحدة وفترة مكتملة، تشمل الانتظار والدوران والوصول والرحلات وكل التكاليف الفعلية. لا تستخدم التقديرات.",
                        color = DrivingPanelMuted, fontSize = 9.sp
                    )
                    OutlinedTextField(
                        value = operatingSampleZoneIdText,
                        onValueChange = { operatingSampleZoneIdText = it.take(ZoneOperatingSampleRules.MAX_ZONE_ID_LENGTH) },
                        label = { Text("رمز المنطقة (اتركه فارغًا لاستخدام خلية GPS الحالية)", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "خلية GPS التي ستُستخدم تلقائيًا: ${telemetry.zoneCellId ?: "غير متاحة"}",
                        color = DrivingPanelMuted,
                        fontSize = 9.sp
                    )
                    NumberField("الصافي الفعلي للنافذة بالجنيه (السالب مسموح)", operatingSampleNetText, allowNegative = true) { operatingSampleNetText = it }
                    NumberField("المدة الكاملة بالدقائق", operatingSampleMinutesText) { operatingSampleMinutesText = it }
                    NumberField("إجمالي كيلومترات التشغيل", operatingSampleKilometersText) { operatingSampleKilometersText = it }
                    NumberField("منذ كم دقيقة انتهت النافذة؟ (0–360)", operatingSampleAgeMinutesText) { operatingSampleAgeMinutesText = it }
                    Button(
                        onClick = ::saveZoneOperatingSample,
                        enabled = !operatingSampleSaving && activeShiftSession != null && activeShiftSession.pauseStartedAtEpochMillis == null,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B746E)),
                    ) { Text(if (operatingSampleSaving) "جارٍ الحفظ…" else "حفظ نافذة التشغيل المكتملة") }
                    Text(
                        "${operatingSampleStatus} · المحفوظ: ${operations.zoneOperatingSamples.size}/500",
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
                        onValueChange = {
                            alternativeZoneIdText = it.take(64)
                            alternativeRouteConfirmedAtEpochMillis = null
                            alternativeRouteStatus = "تغيرت المنطقة البديلة؛ أعد اعتماد مسارها."
                        },
                        label = { Text("رمز المنطقة البديلة (فارغ = أفضل بديل مؤهل)", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    NumberField("مسافة الانتقال للبديل (كم)", alternativeTravelKmText) {
                        alternativeTravelKmText = it
                        alternativeRouteConfirmedAtEpochMillis = null
                        alternativeRouteStatus = "تغيرت المسافة؛ أعد اعتماد المسار قبل استخدامه."
                    }
                    NumberField("زمن الانتقال (دقيقة)", alternativeTravelMinutesText) {
                        alternativeTravelMinutesText = it
                        alternativeRouteConfirmedAtEpochMillis = null
                        alternativeRouteStatus = "تغير الزمن؛ أعد اعتماد المسار قبل استخدامه."
                    }
                    Button(
                        onClick = {
                            val confirmedAt = System.currentTimeMillis()
                            val checked = ZoneRouteFreshnessPolicy.evaluate(
                                distanceKm = manualAlternativeTravelKm,
                                durationMinutes = manualAlternativeTravelMinutes,
                                confirmedAtEpochMillis = confirmedAt,
                                nowEpochMillis = confirmedAt,
                            )
                            if (alternativeZoneIdText.trim().isEmpty() || !checked.isUsable) {
                                alternativeRouteConfirmedAtEpochMillis = null
                                alternativeRouteStatus = "أدخل رمز المنطقة البديلة ومسافة وزمنًا صالحين ثم أعد المحاولة."
                            } else {
                                alternativeRouteConfirmedAtEpochMillis = confirmedAt
                                nowEpochMillis = confirmedAt
                                alternativeRouteStatus = "تم اعتماد المسار يدويًا؛ صلاحيته دقيقتان. أي تعديل يتطلب إعادة الاعتماد."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26384C)),
                    ) { Text("اعتماد المسار اليدوي لمدة دقيقتين") }
                    Text(
                        alternativeRouteStatus + when (manualRouteFreshness.status) {
                            com.mosaabai.fleetcommander.shift.ZoneRouteFreshnessStatus.STALE -> " · انتهت الصلاحية؛ حدّث الطريق."
                            com.mosaabai.fleetcommander.shift.ZoneRouteFreshnessStatus.FUTURE -> " · وقت الاعتماد غير صالح."
                            else -> ""
                        },
                        color = if (manualRouteUsable) DrivingPanelAccent else Color(0xFFFFD38A),
                        fontSize = 9.sp,
                    )
                    Text(
                        "مصادر الدليل منفصلة: 5 نوافذ تشغيل مؤهلة تفضّل على الرحلات؛ وإلا يُستخدم سجل الرحلات المكتملة إذا استوفى الحد الأدنى.",
                        color = DrivingPanelMuted, fontSize = 9.sp
                    )
                    zoneReport.zones.take(4).forEach { zone ->
                        val rideRate = zone.medianNetPerHourEgp?.let {
                            String.format(Locale.US, "%.0f ج/س", it)
                        } ?: "غير متاح"
                        val windowRate = zone.medianOperatingWindowNetPerHourEgp?.let {
                            String.format(Locale.US, "%.0f ج/س", it)
                        } ?: "غير متاح"
                        Text(
                            "${zone.zoneId} · رحلات: ${zone.completedSampleCount} ($rideRate) · نوافذ: ${zone.operatingWindowSampleCount} ($windowRate)",
                            color = DrivingPanelMuted, fontSize = 9.sp
                        )
                    }
                    Text(
                        "أساس تقدير المنطقة الحالية: " + when (currentZoneEstimate?.evidenceSource) {
                            ZonePerformanceEvidenceSource.OPERATING_WINDOWS -> "نوافذ تشغيل كاملة"
                            ZonePerformanceEvidenceSource.COMPLETED_RIDES -> "رحلات مكتملة"
                            null -> "لا توجد عينة حديثة كافية"
                        },
                        color = DrivingPanelAccent, fontSize = 9.sp
                    )
                    DecisionEvidenceFusionPanel(report = decisionEvidenceReport)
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
                        if (stableMovementZoneId != null) {
                            Text(
                                "أفضل انتقال مؤكد بعد ثبات التوصية: $stableMovementZoneId",
                                color = DrivingPanelAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            )
                        } else if (
                            rawMovementCandidateZoneId != null &&
                            zoneRecommendationStability.status == ZoneRecommendationStabilityStatus.PENDING
                        ) {
                            Text(
                                "جارٍ التحقق من ثبات توصية المنطقة ${zoneRecommendationStability.candidateZoneId}؛ لا تتحرك اعتمادًا على توصية غير مستقرة.",
                                color = Color(0xFFFFD38A),
                                fontSize = 10.sp,
                            )
                        } else if (report.blockingReason == null) {
                            Text(
                                "لا توجد وجهة تتجاوز حد التفوق المطلوب بعد خصم التكلفة.",
                                color = DrivingPanelMuted,
                                fontSize = 10.sp,
                            )
                        }
                        report.assessments.forEach { assessment ->
                            val statusLabel = when {
                                assessment.zoneId == rawMovementCandidateZoneId &&
                                    stableMovementZoneId == null -> "مرشح؛ جارٍ تثبيت التوصية"
                                assessment.status == ZoneRepositionStatus.RECOMMEND_MOVE -> "مناسب للتحرك"
                                assessment.status == ZoneRepositionStatus.BELOW_REQUIRED_ADVANTAGE -> "ابقَ في مكانك"
                                assessment.status == ZoneRepositionStatus.NEEDS_ROUTE -> "بيانات الطريق ناقصة"
                                assessment.status == ZoneRepositionStatus.STALE_ROUTE -> "حدّث الطريق"
                                assessment.status == ZoneRepositionStatus.INFEASIBLE -> "غير ممكن ضمن الوردية"
                                assessment.status == ZoneRepositionStatus.UNUSABLE_ZONE_EVIDENCE -> "عينة المنطقة غير كافية"
                                else -> "غير موصى بها"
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
                        "القرار الحي يحتاج 5 رحلات مكتملة حديثة على الأقل لكل منطقة، وقياسًا صالحًا لمسافة وزمن الانتقال. ترك المنطقة البديلة فارغًا يجعل النظام يختار أعلى بديل مؤهل من سجلّك.",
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
                    "المتبقي زمنيًا: ${remainingMinutes?.let { String.format(Locale.US, "%.0f دقيقة", it) } ?: "أدخل مدة الشيفت"} · " +
                        "${remainingKilometers?.let { String.format(Locale.US, "%.1f كم", it) } ?: "ميزانية المسافة محجوبة مؤقتًا"}",
                    color = if (shiftDistanceBudget.status == ShiftDistanceBudgetStatus.NEEDS_GAP_RECONCILIATION) Color(0xFFFFD38A) else DrivingPanelMuted,
                    fontSize = 10.sp
                )
                if (shiftDistanceBudget.status != ShiftDistanceBudgetStatus.READY) {
                    Text(shiftDistanceBudget.reasonArabic, color = Color(0xFFFFD38A), fontSize = 9.sp)
                }

                shiftGoalForecast?.let { forecast ->
                    val forecastColor = when (forecast.status) {
                        ShiftForecastStatus.ON_TRACK,
                        ShiftForecastStatus.GOAL_REACHED -> DrivingPanelAccent
                        ShiftForecastStatus.AT_RISK,
                        ShiftForecastStatus.NO_CAPACITY,
                        ShiftForecastStatus.INVALID_INPUT -> Color(0xFFFFD38A)
                        ShiftForecastStatus.NEEDS_EVIDENCE -> DrivingPanelMuted
                    }
                    val forecastLabel = when (forecast.status) {
                        ShiftForecastStatus.GOAL_REACHED -> "تم بلوغ هدف الوردية"
                        ShiftForecastStatus.NO_CAPACITY -> "لا توجد سعة زمنية/مسافية متبقية"
                        ShiftForecastStatus.ON_TRACK -> "الأداء الحالي يغطي فجوة الهدف حسابيًا"
                        ShiftForecastStatus.AT_RISK -> "الأداء الحالي لا يكفي لهدف الوردية"
                        ShiftForecastStatus.NEEDS_EVIDENCE -> "لا توجد عينة حديثة كافية للتوقع"
                        ShiftForecastStatus.INVALID_INPUT -> "بيانات التوقع غير صالحة"
                    }
                    Text(
                        "توقع هدف الوردية — $forecastLabel",
                        color = forecastColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                    )
                    forecast.goalGapEgp?.let { gap ->
                        Text(
                            "فجوة الهدف: ${String.format(Locale.US, "%.2f", gap)} ج.م" +
                                (forecast.projectedAdditionalNetEgp?.let {
                                    " · المتوقع من الأداء الحالي: ${String.format(Locale.US, "%.2f", it)} ج.م"
                                } ?: ""),
                            color = DrivingPanelText,
                            fontSize = 9.sp,
                        )
                    }
                    if (forecast.requiredNetPerHourEgp != null && forecast.requiredNetPerKmEgp != null) {
                        Text(
                            "المطلوب للوصول للهدف: ${String.format(Locale.US, "%.2f", forecast.requiredNetPerHourEgp)} ج/ساعة · ${String.format(Locale.US, "%.2f", forecast.requiredNetPerKmEgp)} ج/كم",
                            color = DrivingPanelMuted,
                            fontSize = 9.sp,
                        )
                    }
                    if (forecast.status == ShiftForecastStatus.AT_RISK ||
                        forecast.status == ShiftForecastStatus.ON_TRACK
                    ) {
                        val constraintLabel = when (forecast.limitingConstraint) {
                            com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.TIME -> "الوقت"
                            com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.DISTANCE -> "الكيلومترات"
                            com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.BOTH -> "الوقت والكيلومترات"
                            com.mosaabai.fleetcommander.shift.ShiftForecastConstraint.NONE -> "لا يوجد قيد يمنع بلوغ الهدف"
                        }
                        Text(
                            "القيد المحدد للتوقع: $constraintLabel · العينة: ${forecast.sampleCount} · المصدر: " +
                                when (forecast.evidenceSource) {
                                    ZonePerformanceEvidenceSource.OPERATING_WINDOWS -> "نوافذ تشغيل"
                                    ZonePerformanceEvidenceSource.COMPLETED_RIDES -> "رحلات مكتملة"
                                    null -> "غير متاح"
                                },
                            color = DrivingPanelMuted,
                            fontSize = 9.sp,
                        )
                    }
                    Text(forecast.reasonArabic, color = DrivingPanelMuted, fontSize = 9.sp)
                }

                unifiedDrivingDecision?.let { unified ->
                    val actionColor = when (unified.action) {
                        UnifiedDrivingAction.ACCEPT_OFFER, UnifiedDrivingAction.MOVE_TO_ZONE -> DrivingPanelAccent
                        UnifiedDrivingAction.SKIP_OFFER, UnifiedDrivingAction.STOP_AND_WAIT,
                        UnifiedDrivingAction.HOLD_POSITION -> Color(0xFFFFD38A)
                        else -> DrivingPanelText
                    }
                    Text(unified.headlineArabic, color = actionColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(unified.spokenMessageArabic, color = DrivingPanelText, fontSize = 11.sp)
                    Text(unified.reasonArabic, color = DrivingPanelMuted, fontSize = 10.sp)
                    CaptainIntelligenceSynthesisPanel(report = captainIntelligenceReport)
                    if (unified.status == UnifiedDrivingDecisionStatus.PENDING_STABILITY) {
                        Text(
                            "لم يتم تثبيت أمر التحرك بعد؛ لا تبدأ إعادة التموضع الآن.",
                            color = Color(0xFFFFD38A), fontSize = 10.sp,
                        )
                    }
                    if (unified.interactionMode == DriverInteractionMode.VOICE_ONLY) {
                        Text(
                            "وضع القيادة: صوت فقط — لا تتفاعل مع الشاشة أثناء الحركة.",
                            color = Color(0xFFFFD38A), fontSize = 10.sp,
                        )
                    }
                    if (unified.action == UnifiedDrivingAction.OFFER_NEEDS_EVALUATION) {
                        Text(
                            "العرض ملتقط من إشعار " + (latestRideOffer?.provider?.displayName ?: "تطبيق السائق") +
                                " فقط. لا توجد بطاقة اقتصادية مرتبطة بنفس معرّف العرض؛ أكمل حساب الوصول والرحلة والعودة قبل إصدار قبول أو ترك.",
                            color = Color(0xFFFFD38A), fontSize = 10.sp,
                        )
                    }
                    unified.estimatedNetEgp?.let { net ->
                        Text(
                            "الصافي المتوقع للعرض: " + String.format(Locale.US, "%.2f", net) + " ج.م",
                            color = DrivingPanelAccent, fontSize = 10.sp,
                        )
                    }
                    if (telemetry.phase == DrivingPhase.SEARCHING_EMPTY && currentZoneEstimate == null &&
                        unified.action !in setOf(
                            UnifiedDrivingAction.OFFER_NEEDS_EVALUATION, UnifiedDrivingAction.ACCEPT_OFFER,
                            UnifiedDrivingAction.WAIT_FOR_OFFER, UnifiedDrivingAction.SKIP_OFFER,
                        )
                    ) {
                        Text(
                            "لا توجد منطقة حالية مؤهلة: أدخل رمزًا مرتبطًا بخمس رحلات مكتملة حديثة على الأقل، مع صافي وتكاليف ووقت انتظار موثق.",
                            color = DrivingPanelMuted, fontSize = 10.sp,
                        )
                    }
                } ?: if (decision == null) {
                    Text(
                        "أكمل بيانات الهدف والوقت والكيلومترات، وسجل صافي الرحلات المكتملة. لا أفترض أن عدم وجود سجل يعني أن دخلك صفر.",
                        color = Color(0xFFFFD38A), fontSize = 10.sp,
                    )
                } else {
                    Text(decision.headlineArabic, color = DrivingPanelText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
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
    DrivingPhase.EMPTY_RETURNING -> "رجوع فارغ بعد إنزال الراكب"
    DrivingPhase.REPOSITIONING -> "انتقال فارغ إلى منطقة أخرى"
}


private fun String.toLocalizedDoubleOrNull(): Double? = LocalizedDecimalInput.parse(this)
