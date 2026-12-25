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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import com.mosaabai.fleetcommander.driving.DrivingDecisionEventBus
import com.mosaabai.fleetcommander.driving.DrivingPhase
import com.mosaabai.fleetcommander.driving.DrivingTelemetryEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.RideDecisionSnapshot
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationEngine
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationStatus
import com.mosaabai.fleetcommander.shift.RideOfferShiftFactMapper
import com.mosaabai.fleetcommander.shift.ShiftDecisionSession
import com.mosaabai.fleetcommander.shift.ShiftDecisionCoordinator
import com.mosaabai.fleetcommander.shift.ShiftDecisionSessionState
import com.mosaabai.fleetcommander.shift.ShiftDataQualityAnalyzer
import com.mosaabai.fleetcommander.shift.ShiftDataQualityReport
import com.mosaabai.fleetcommander.shift.ShiftDataReadiness
import com.mosaabai.fleetcommander.shift.OfferFlowEvidenceStatus
import com.mosaabai.fleetcommander.shift.OfferFlowIntelligenceEngine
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

private const val LIVE_SIGNAL_WINDOW_MILLIS = 90_000L
private val DecisionPanelBackground = FleetDesignTokens.SurfaceSoft
private val DecisionText = FleetDesignTokens.TextPrimary
private val DecisionMuted = FleetDesignTokens.TextMuted
private val DecisionAccent = FleetDesignTokens.Accent

/**
 * Connects the encrypted notification inbox and event bus to the local decision
 * session and Compose UI. Restored events are history only; a live estimate is
 * shown only for a newly delivered event within the local freshness window.
 */
@Composable
fun LiveShiftDecisionPanel(
    driverOperationsStore: DriverOperationsStore,
    vehicleProfileRevision: Int,
    voiceOutputEnabled: Boolean,
    onSpeak: (String) -> Unit,
) {
    val context = LocalContext.current
    val telemetry by DrivingTelemetryEventBus.snapshots.collectAsState()
    var nowEpochMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    val inboxStore = remember(context) { RideOfferInboxStore(context.applicationContext) }

    var currentOffer by remember { mutableStateOf<RideOfferEvent?>(null) }
    var isLiveSignal by remember { mutableStateOf(false) }
    var panelStatus by remember { mutableStateOf("بانتظار إشعار عرض جديد من تطبيق السائق.") }
    var vehicleProfile by remember { mutableStateOf<VehicleOperatingProfile?>(null) }
    var decisionSnapshots by remember { mutableStateOf<List<RideDecisionSnapshot>>(emptyList()) }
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
    var pickupApproachDuration by remember { mutableStateOf("") }
    var emptyReturnDuration by remember { mutableStateOf("") }
    var durationMinutes by remember { mutableStateOf("") }
    var otherCosts by remember { mutableStateOf("") }

    LaunchedEffect(driverOperationsStore, vehicleProfileRevision) {
        runCatching {
            withContext(Dispatchers.IO) { driverOperationsStore.load() }
        }.onSuccess {
            vehicleProfile = it.vehicleProfile
            decisionSnapshots = it.decisionSnapshots
        }.onFailure {
            vehicleProfile = null
            decisionSnapshots = emptyList()
            panelStatus = "تعذر تحميل ملف السيارة وسجل قرارات العروض؛ لن نفترض بيانات بديلة."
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
                pickupApproachDuration = ""
                emptyReturnDuration = ""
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

    LaunchedEffect(Unit) {
        while (true) {
            nowEpochMillis = System.currentTimeMillis()
            delay(5_000L)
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
        pickupApproachDuration, emptyReturnDuration, durationMinutes, otherCosts, telemetry.phase, telemetry.lastFixEpochMillis,
        telemetry.zoneCellId, telemetry.zoneEnteredAtEpochMillis, telemetry.zoneResolution,
    ) {
        val offer = currentOffer ?: return@LaunchedEffect
        if (!telemetry.phase.canEvaluateNewOffer()) {
            decisionState = decisionSession.clear()
            processedOfferId = null
            isLiveSignal = false
            panelStatus = when (telemetry.phase) {
                DrivingPhase.APPROACHING_PICKUP_UNPAID -> "أنت في طريقك إلى الراكب؛ تم إيقاف تقييم العروض الجديدة."
                DrivingPhase.PASSENGER_ONBOARD -> "أنت في رحلة فعلية؛ لا تصدر توصيات قبول رحلات أخرى."
                DrivingPhase.UNKNOWN -> "حدد حالة التشغيل قبل تقييم عرض جديد."
                DrivingPhase.SEARCHING_EMPTY -> panelStatus
                DrivingPhase.EMPTY_RETURNING -> panelStatus
                DrivingPhase.REPOSITIONING -> panelStatus
            }
            return@LaunchedEffect
        }
        if (!isLiveSignal) return@LaunchedEffect

        val notificationFacts = RideOfferShiftFactMapper.map(offer)
        val pickupDurationForRent = pickupApproachDuration.toFiniteOrNull()
        val rideDurationForRent = durationMinutes.toFiniteOrNull()
            ?: notificationFacts.estimatedDurationMinutes.value
        val returnDurationForRent = emptyReturnDuration.toFiniteOrNull()
        val cycleDurationForRent = if (
            pickupDurationForRent != null && rideDurationForRent != null && returnDurationForRent != null
        ) pickupDurationForRent + rideDurationForRent + returnDurationForRent else null
        val rentalAllocation = vehicleProfile.rentalAllocationFor(cycleDurationForRent)

        val operations = ShiftOperationalFacts(
            fareManualOverrideEgp = manualNumber(fareOverride),
            fareBasis = fareBasis?.let { SourcedValue(it, ShiftInputSource.MANUAL_ENTRY) }
                ?: SourcedValue(null, null),
            commissionPercent = manualNumber(commissionPercent),
            pickupDistanceManualKm = manualNumber(pickupDistance),
            tripDistanceManualKm = manualNumber(tripDistance),
            emptyReturnDistanceKm = manualNumber(emptyReturnDistance),
            emptyReturnDurationMinutes = manualNumber(emptyReturnDuration),
            durationManualMinutes = manualNumber(durationMinutes),
            fuelConsumptionLitersPer100Km = profileNumber(vehicleProfile?.fuelConsumptionLitersPer100Km),
            fuelPriceEgpPerLiter = profileNumber(vehicleProfile?.fuelPriceEgpPerLiter),
            maintenanceCostEgpPerKm = profileNumber(vehicleProfile?.maintenanceCostEgpPerKm),
            blendedFuelCostEgpPerKm = profileNumber(vehicleProfile?.blendedFuelCostEgpPerKm),
            allocatedRentalCostEgp = rentalAllocation,
            pickupApproachDurationMinutes = manualNumber(pickupApproachDuration),
            otherCostEgp = manualNumber(otherCosts),
            minimumNetPerHourEgp = profileNumber(vehicleProfile?.minimumNetPerHourEgp),
            minimumNetPerKmEgp = profileNumber(vehicleProfile?.minimumNetPerKmEgp),
        )

        decisionState = if (processedOfferId != offer.id) {
            processedOfferId = offer.id
            decisionSession.onOfferReceived(
                notificationFacts,
                operations,
                offer.receivedAtEpochMillis.coerceAtLeast(0L),
            )
        } else {
            decisionSession.onOperatingFactsChanged(operations)
        }

        qualityReport = decisionState.decisionCard?.let { card ->
            ShiftDataQualityAnalyzer.analyze(notificationFacts, operations, card)
        }

        val offerFixAgeMillis = telemetry.lastFixEpochMillis?.let {
            offer.receivedAtEpochMillis - it
        }
        val zoneEnteredBeforeOffer = telemetry.zoneEnteredAtEpochMillis
            ?.takeIf { it <= offer.receivedAtEpochMillis }
        val dwellMinutes = zoneEnteredBeforeOffer?.let {
            (offer.receivedAtEpochMillis - it) / 60_000.0
        }?.takeIf { it.isFinite() && it in 0.0..1_440.0 }
        val zoneIsFresh = telemetry.phase == DrivingPhase.SEARCHING_EMPTY &&
            offerFixAgeMillis != null && offerFixAgeMillis in 0L..30_000L &&
            telemetry.zoneCellId != null && dwellMinutes != null
        val zoneId = telemetry.zoneCellId.takeIf { zoneIsFresh }
        val zoneWait = dwellMinutes.takeIf { zoneId != null }

        val snapshot = ShiftDecisionCoordinator().captureSnapshot(
            notification = notificationFacts,
            operations = operations,
            provider = offer.provider.name,
            capturedAtEpochMillis = offer.receivedAtEpochMillis.coerceAtLeast(0L),
            zoneId = zoneId,
            waitBeforeRideMinutes = zoneWait,
        )
        if (snapshot != null) {
            runCatching {
                withContext(Dispatchers.IO) {
                    driverOperationsStore.appendSnapshot(snapshot)
                    driverOperationsStore.load().decisionSnapshots
                }
            }.onSuccess {
                decisionSnapshots = it
            }.onFailure {
                panelStatus = "تعذر حفظ أو تحديث سجل قرارات العروض محليًا؛ لا يؤثر ذلك على توصية العرض الحالية."
            }
        }
    }

    LaunchedEffect(decisionState.decisionCard, currentOffer, isLiveSignal, telemetry.phase) {
        val liveOffer = currentOffer?.takeIf {
            isLiveSignal && telemetry.phase.canEvaluateNewOffer()
        }
        DrivingDecisionEventBus.publish(liveOffer, decisionState.decisionCard)
    }
    val offer = currentOffer
    val currentZoneIdForFlow = telemetry.zoneCellId?.takeIf {
        telemetry.phase == DrivingPhase.SEARCHING_EMPTY &&
            telemetry.lastFixEpochMillis?.let { fixAt ->
                nowEpochMillis - fixAt in 0L..30_000L
            } == true
    }
    val offerFlow = remember(decisionSnapshots, currentZoneIdForFlow, nowEpochMillis) {
        OfferFlowIntelligenceEngine.analyze(
            snapshots = decisionSnapshots,
            currentZoneId = currentZoneIdForFlow,
            nowEpochMillis = nowEpochMillis,
        )
    }
    val speedUnknownWithGps = telemetry.speedKmh == null && telemetry.lastFixEpochMillis != null
    val interactionLocked = (telemetry.speedKmh?.let { it >= 5.0 } == true) || speedUnknownWithGps
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.PanelShape,
        border = BorderStroke(1.dp, FleetDesignTokens.Border),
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
                    color = if (isLiveSignal) DecisionAccent else FleetDesignTokens.Warning,
                    fontSize = 10.sp,
                )
            }

            if (interactionLocked) {
                Text(
                    if (telemetry.speedKmh?.let { it >= 5.0 } == true) {
                        "أثناء الحركة: التوصيات صوتية فقط. الحقول والأزرار مقفولة حتى تتوقف بأمان."
                    } else {
                        "سرعة المركبة غير مؤكدة؛ أدوات الشاشة مقفولة حتى يصل قياس صالح."
                    },
                    color = FleetDesignTokens.Warning,
                    fontSize = 10.sp,
                )
            }
            if (telemetry.phase == DrivingPhase.APPROACHING_PICKUP_UNPAID ||
                telemetry.phase == DrivingPhase.PASSENGER_ONBOARD ||
                telemetry.phase == DrivingPhase.UNKNOWN
            ) {
                Text(
                    when (telemetry.phase) {
                        DrivingPhase.APPROACHING_PICKUP_UNPAID -> "وضع الوصول إلى الراكب: لن أقيّم أو أذيع توصية قبول عرض جديد."
                        DrivingPhase.PASSENGER_ONBOARD -> "وضع الرحلة الفعلية: استمر في الرحلة الحالية؛ لا أقيّم عروضًا جديدة."
                        DrivingPhase.UNKNOWN -> "حدد حالة التشغيل يدويًا قبل إصدار توصيات عروض."
                        DrivingPhase.SEARCHING_EMPTY -> ""
                        DrivingPhase.EMPTY_RETURNING -> ""
                        DrivingPhase.REPOSITIONING -> ""
                    },
                    color = DecisionMuted,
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
                Text("معرّف العرض للربط بسجل النتيجة: ${offer.id}", color = DecisionMuted, fontSize = 8.sp)
            }

            if (isLiveSignal && decisionState.decisionCard != null) {
                val result = decisionState.decisionCard!!
                val resultColor = when (result.recommendation) {
                    ShiftRecommendation.ACCEPT -> FleetDesignTokens.Success
                    ShiftRecommendation.WAIT -> FleetDesignTokens.Warning
                    ShiftRecommendation.SKIP -> FleetDesignTokens.Danger
                    ShiftRecommendation.NEEDS_DATA, ShiftRecommendation.INVALID_INPUT -> FleetDesignTokens.Warning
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
                        color = if (ready) FleetDesignTokens.Success else FleetDesignTokens.Warning,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (ready) "البيانات مكتملة حسابيًا؛ المراجعة البشرية ما زالت مطلوبة."
                        else "التقييم محجوب حتى استكمال المدخلات وتصحيح القيم.",
                        color = if (ready) DecisionMuted else FleetDesignTokens.Warning,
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
                    Text(
                        "تكلفة الوقود: ${money(result.fuelCostEgp)} ج.م · حصة الإيجار المخصصة للعرض: ${money(result.rentalCostEgp)} ج.م",
                        color = DecisionMuted,
                        fontSize = 9.sp,
                    )
                }
                if (result.missingFields.isNotEmpty()) {
                    Text(
                        "بيانات مطلوبة: " + result.missingFields.joinToString("، ") { fieldArabicName(it) },
                        color = FleetDesignTokens.Warning,
                        fontSize = 10.sp,
                    )
                }
                if (result.invalidFields.isNotEmpty()) {
                    Text(
                        "راجع القيم: " + result.invalidFields.joinToString("، ") { fieldArabicName(it) },
                        color = FleetDesignTokens.Danger,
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
                    color = FleetDesignTokens.Warning,
                    fontSize = 9.sp,
                )
            } else if (offer != null && !isLiveSignal) {
                Text(
                    "آخر إشعار محفوظ للرجوع إليه فقط؛ لا نصدر توصية قبول أو رفض من سجل قديم.",
                    color = FleetDesignTokens.Warning,
                    fontSize = 10.sp,
                )
            }

            if (telemetry.phase == DrivingPhase.SEARCHING_EMPTY) {
                Text(
                    "نبض العروض المسجلة في المنطقة الحالية · آخر 30 دقيقة",
                    color = DecisionText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                )
                when {
                    currentZoneIdForFlow == null -> Text(
                        "لا يوجد موقع حديث موثوق لربط العروض بخلية المنطقة.",
                        color = DecisionMuted,
                        fontSize = 9.sp,
                    )
                    offerFlow == null -> Text(
                        "لا توجد قرارات عروض مكتملة ومسجلة في هذه الخلية خلال نافذة القياس.",
                        color = DecisionMuted,
                        fontSize = 9.sp,
                    )
                    else -> {
                        val qualityLabel = when (offerFlow.evidenceStatus) {
                            OfferFlowEvidenceStatus.INSUFFICIENT -> "العينة محدودة؛ لا يصدر حكم على جودة المنطقة."
                            OfferFlowEvidenceStatus.LOW_QUALITY -> "معظم العروض المسجلة لم تحقق حدود الربحية المضبوطة."
                            OfferFlowEvidenceStatus.MIXED -> "جودة العروض المسجلة متباينة."
                            OfferFlowEvidenceStatus.PROMISING -> "نسبة جيدة من العروض المسجلة حققت حدود الربحية."
                        }
                        Text(
                            "قرارات مكتملة: ${offerFlow.observedDecisionCount} · اقبل: ${offerFlow.acceptCount} · انتظر: ${offerFlow.waitCount} · سيب: ${offerFlow.skipCount}",
                            color = DecisionAccent,
                            fontSize = 9.sp,
                        )
                        Text(
                            "عروض دون حدودك: ${String.format(Locale.US, "%.0f", offerFlow.belowConfiguredFloorsShare * 100.0)}٪ · وسيط صافي العرض: ${money(offerFlow.medianEstimatedNetEgp)} ج.م",
                            color = DecisionMuted,
                            fontSize = 9.sp,
                        )
                        Text(
                            "معدل قرارات العروض المكتملة المرصودة: ${String.format(Locale.US, "%.1f", offerFlow.observedDecisionRatePerHour)} / ساعة",
                            color = DecisionMuted,
                            fontSize = 9.sp,
                        )
                        Text(
                            "من آخر قرار مكتمل مسجل: ${String.format(Locale.US, "%.1f", (nowEpochMillis - offerFlow.mostRecentObservedAtEpochMillis).coerceAtLeast(0L) / 60_000.0)} دقيقة",
                            color = DecisionMuted,
                            fontSize = 9.sp,
                        )
                        offerFlow.medianEstimatedNetPerHourEgp?.let {
                            Text("وسيط صافي الساعة للعروض المسجلة: ${money(it)} ج.م", color = DecisionMuted, fontSize = 9.sp)
                        }
                        offerFlow.medianInterDecisionGapMinutes?.let {
                            Text("الفاصل الوسيط بين القرارات المسجلة: ${String.format(Locale.US, "%.1f", it)} دقيقة", color = DecisionMuted, fontSize = 9.sp)
                        }
                        Text(qualityLabel, color = if (
                            offerFlow.evidenceStatus == OfferFlowEvidenceStatus.LOW_QUALITY
                        ) FleetDesignTokens.Warning else DecisionText, fontSize = 9.sp)
                    }
                }
                Text(
                    "هذا القياس يخص العروض التي استقبلها التطبيق واكتملت بيانات تقييمها فقط؛ لا يمثل الطلب الكلي ولا يوصي بالتحرك وحده.",
                    color = DecisionMuted,
                    fontSize = 8.sp,
                )
            }

            Text(panelStatus, color = DecisionMuted, fontSize = 9.sp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = { expanded = !expanded }, enabled = !interactionLocked) {
                    Text(if (expanded) "إخفاء مدخلات التقييم" else "إعداد بيانات التقييم", color = DecisionAccent, fontSize = 10.sp)
                }
                if (isLiveSignal && offer != null && !interactionLocked && telemetry.phase.canEvaluateNewOffer()) {
                    TextButton(
                        onClick = {
                            decisionState = decisionSession.dismissCurrentOffer(offer.id)
                            isLiveSignal = false
                            panelStatus = "تم إخفاء بطاقة التقييم فقط؛ لم يحدث أي إجراء على الرحلة."
                        },
                    ) {
                        Text("إخفاء العرض", color = FleetDesignTokens.Warning, fontSize = 10.sp)
                    }
                }
            }

            if (expanded && interactionLocked) {
                Text(
                    "تم تعطيل إدخال البيانات والتفاعل مع العرض أثناء الحركة. ستسمع القرار الصوتي عند اكتمال البيانات وحداثتها.",
                    color = FleetDesignTokens.Warning,
                    fontSize = 10.sp,
                )
            }
            if (expanded && !interactionLocked && telemetry.phase.canEvaluateNewOffer()) {
                Text("أساس السعر", color = DecisionText, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Button(
                        onClick = { fareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (fareBasis == ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) DecisionAccent else FleetDesignTokens.Border,
                            contentColor = if (fareBasis == ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) FleetDesignTokens.Canvas else DecisionText,
                        ),
                    ) { Text("صافي السائق بعد العمولة", fontSize = 9.sp) }
                    Button(
                        onClick = { fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) DecisionAccent else FleetDesignTokens.Border,
                            contentColor = if (fareBasis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) FleetDesignTokens.Canvas else DecisionText,
                        ),
                    ) { Text("السعر قبل العمولة", fontSize = 9.sp) }
                }
                Text(
                    "أدخل زمن الوصول للاستلام وزمن الرحلة وزمن الرجوع الفارغ كلًا على حدة. لا تترك أي زمن مجهولًا ولا تكتب 0 إلا إذا لم توجد هذه المرحلة.",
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
                    DecisionNumberField("زمن الرجوع دقيقة", emptyReturnDuration, { emptyReturnDuration = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    DecisionNumberField(
                        "زمن الوصول دقيقة",
                        pickupApproachDuration,
                        { pickupApproachDuration = it },
                        Modifier.weight(1f),
                    )
                    DecisionNumberField(
                        "زمن الرحلة دقيقة",
                        durationMinutes,
                        { durationMinutes = it },
                        Modifier.weight(1f),
                    )
                }
                DecisionNumberField(
                    "زمن الرجوع الفارغ دقيقة",
                    emptyReturnDuration,
                    { emptyReturnDuration = it },
                    Modifier.fillMaxWidth(),
                )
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
    val parsed = LocalizedDecimalInput.parse(text) ?: Double.NaN
    return SourcedValue(parsed, ShiftInputSource.MANUAL_ENTRY)
}


private fun VehicleOperatingProfile?.rentalAllocationFor(cycleDurationMinutes: Double?): SourcedValue<Double> {
    val allocation = VehicleRentalAllocationEngine.allocate(this, cycleDurationMinutes)
    return when (allocation.status) {
        VehicleRentalAllocationStatus.NO_RENT_CONFIRMED ->
            SourcedValue(0.0, ShiftInputSource.VEHICLE_PROFILE)
        VehicleRentalAllocationStatus.READY ->
            SourcedValue(allocation.allocatedCostEgp, ShiftInputSource.VEHICLE_PROFILE)
        VehicleRentalAllocationStatus.NEEDS_DATA ->
            SourcedValue(null, null)
        VehicleRentalAllocationStatus.INVALID_INPUT ->
            SourcedValue(Double.NaN, ShiftInputSource.VEHICLE_PROFILE)
    }
}

private fun String.toFiniteOrNull(): Double? =
    LocalizedDecimalInput.parse(this)?.takeIf { it.isFinite() }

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
    "emptyReturnDistanceKm" -> "مسافة الرجوع الفارغ"
    "pickupApproachDurationMinutes" -> "زمن الوصول للاستلام"
    "emptyReturnDurationMinutes" -> "زمن الرجوع الفارغ"
    "rideDurationMinutes" -> "زمن الرحلة بالراكب"
    "totalDurationMinutes" -> "زمن دورة التشغيل"
    "fuelConsumptionLitersPer100Km" -> "استهلاك الوقود"
    "fuelPriceEgpPerLiter" -> "سعر الوقود"
    "blendedFuelCostEgpPerKm" -> "تكلفة الوقود المجمعة لكل كم"
    "allocatedRentalCostEgp" -> "حصة إيجار الوردية/اليوم"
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


private fun DrivingPhase.canEvaluateNewOffer(): Boolean = when (this) {
    DrivingPhase.SEARCHING_EMPTY,
    DrivingPhase.EMPTY_RETURNING,
    DrivingPhase.REPOSITIONING -> true
    DrivingPhase.UNKNOWN,
    DrivingPhase.APPROACHING_PICKUP_UNPAID,
    DrivingPhase.PASSENGER_ONBOARD -> false
}
