package com.mosaabai.fleetcommander.ui

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.core.DriverCostProfile
import com.mosaabai.fleetcommander.core.FareAmountBasis
import com.mosaabai.fleetcommander.core.RideOfferDecision
import com.mosaabai.fleetcommander.core.RideOfferOutcomePolicy
import com.mosaabai.fleetcommander.core.RideOfferEvaluation
import com.mosaabai.fleetcommander.core.RideOfferOutcomeLedgerPolicy
import com.mosaabai.fleetcommander.core.RideOfferProfitabilityPolicy
import com.mosaabai.fleetcommander.data.DriverCostProfileStore
import com.mosaabai.fleetcommander.data.RideOfferOutcomeStore
import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferOutcome
import com.mosaabai.fleetcommander.notifications.RideOfferOutcomeStatus
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.notifications.RideOfferNotificationListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun RideOfferNotificationPanel(resetToken: Int = 0) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { RideOfferInboxStore(context.applicationContext) }
    val costProfileStore = remember(context) { DriverCostProfileStore(context.applicationContext) }
    val outcomeStore = remember(context) { RideOfferOutcomeStore(context.applicationContext) }
    var accessEnabled by remember { mutableStateOf(hasNotificationAccess(context)) }
    var events by remember { mutableStateOf<List<RideOfferEvent>>(emptyList()) }
    var outcomes by remember { mutableStateOf<List<RideOfferOutcome>>(emptyList()) }
    var selectedEventId by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("القراءة محلية ومحدودة بإشعارات تطبيقي السائق فقط.") }

    LaunchedEffect(events) {
        if (events.none { it.id == selectedEventId }) {
            selectedEventId = events.firstOrNull()?.id
        }
    }
    val selectedEvent = events.firstOrNull { it.id == selectedEventId } ?: events.firstOrNull()

    LaunchedEffect(store, outcomeStore, resetToken) {
        runCatching { withContext(Dispatchers.IO) { store.load() } }
            .onSuccess { events = it.sortedByDescending(RideOfferEvent::receivedAtEpochMillis).take(5) }
            .onFailure { status = "تعذر فتح سجل عروض الرحلات المشفر." }
        runCatching { withContext(Dispatchers.IO) { outcomeStore.load() } }
            .onSuccess { outcomes = it }
            .onFailure { status = "تعذر فتح سجل النتائج الفعلية المشفر." }
        RideOfferEventBus.events.collect { event ->
            events = (listOf(event) + events.filterNot { it.id == event.id })
                .sortedByDescending { it.receivedAtEpochMillis }
                .take(5)
            status = "تم رصد إشعار عرض جديد وحفظ بياناته المستخرجة محليًا."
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("التقاط عروض Uber / DiDi", color = Color(0xFFEAF4F7), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(
                    if (accessEnabled) "الوصول مفعّل" else "الوصول غير مفعّل",
                    color = if (accessEnabled) Color(0xFF8FE6C0) else Color(0xFFFFD38A),
                    fontSize = 10.sp,
                )
            }
            Text(
                "يقرأ التطبيق عنوان ونص إشعارات تطبيقي السائق فقط، ثم يحفظ السعر والمسافة ومسار الرحلة إن ظهرت. لا يتم التقاط إشعارات التطبيقات الأخرى.",
                color = Color(0xFFB7C8D1),
                fontSize = 10.sp,
                lineHeight = 15.sp,
            )
            if (outcomes.isNotEmpty()) {
                RideOfferOutcomeLedgerSummaryPanel(outcomes)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }.onFailure {
                            status = "تعذر فتح إعدادات الوصول للإشعارات على هذا الجهاز."
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (accessEnabled) "إعدادات الوصول" else "تفعيل الوصول", fontSize = 10.sp)
                }
                TextButton(
                    onClick = {
                        accessEnabled = hasNotificationAccess(context)
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { store.load() } }
                                .onSuccess {
                                    events = it.sortedByDescending(RideOfferEvent::receivedAtEpochMillis).take(5)
                                    outcomes = runCatching {
                                        withContext(Dispatchers.IO) { outcomeStore.load() }
                                    }.getOrElse { outcomes }
                                    status = if (accessEnabled) {
                                        "تم تحديث الحالة وسجل العروض."
                                    } else {
                                        "لم يتم تفعيل الوصول بعد. فعّله من إعدادات Android ثم ارجع واضغط تحديث."
                                    }
                                }
                                .onFailure { status = "تعذر قراءة سجل عروض الرحلات." }
                        }
                    },
                ) {
                    Text("تحديث", fontSize = 10.sp)
                }
            }
            if (events.size > 1) {
                Text(
                    "العروض الخمسة الأخيرة — اختر عرضًا لفتح تفاصيله وتسجيل نتيجته",
                    color = Color(0xFFB7C8D1),
                    fontSize = 9.sp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    events.forEach { candidate ->
                        val candidateOutcome = outcomes.firstOrNull { it.offerId == candidate.id }
                        val fareLabel = candidate.fareAmount?.let {
                            String.format(Locale.US, "%.0f", it) + " " + (candidate.currency ?: "")
                        } ?: "السعر غير ظاهر"
                        TextButton(
                            onClick = { selectedEventId = candidate.id },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                candidate.provider.displayName + " · " + fareLabel + " · " +
                                    (candidateOutcome?.status?.toArabicLabel() ?: "لم تسجل النتيجة"),
                                color = if (candidate.id == selectedEvent?.id) {
                                    Color(0xFF42E6D0)
                                } else {
                                    Color(0xFF9CB0BC)
                                },
                                fontSize = 9.sp,
                            )
                        }
                    }
                }
            }
            selectedEvent?.let { event ->
                LatestOffer(event)
                RideOfferProfitabilityPanel(
                    event = event,
                    profileStore = costProfileStore,
                    resetToken = resetToken,
                    outcomeStore = outcomeStore,
                    savedOutcome = outcomes.firstOrNull { it.offerId == event.id },
                    onOutcomeSaved = { saved ->
                        outcomes = (outcomes.filterNot { it.offerId == saved.offerId } + saved)
                            .sortedByDescending(RideOfferOutcome::recordedAtEpochMillis)
                            .take(200)
                    },
                )
            } ?: Text("لم تُرصد عروض بعد.", color = Color(0xFF9CB0BC), fontSize = 10.sp)
            Text(status, color = Color(0xFF9CB0BC), fontSize = 9.sp, lineHeight = 13.sp)
        }
    }
}

@Composable
private fun RideOfferOutcomeLedgerSummaryPanel(outcomes: List<RideOfferOutcome>) {
    val summary = remember(outcomes) {
        RideOfferOutcomeLedgerPolicy.summarize(outcomes)
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            "ملخص النتائج المسجلة",
            color = Color(0xFF42E6D0),
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
        )
        Text(
            "سجلات: ${summary.totalRecordedCount} · مكتملة: ${summary.completedCount} · متخطاة: ${summary.skippedCount} · ملغاة: ${summary.cancelledCount}",
            color = Color(0xFFB7C8D1),
            fontSize = 9.sp,
        )
        if (summary.calculatedCount > 0) {
            Text(
                "صافي التشغيل المجمع: ${money(summary.actualOperatingNetTotalEgp)} ج · المتوسط الساعي الموزون: ${money(summary.weightedNetPerHourEgp)} ج/ساعة",
                color = Color(0xFFEAF4F7),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (summary.incompleteCompletedCount > 0) {
            Text(
                "رحلات مكتملة لم يكتمل حسابها: ${summary.incompleteCompletedCount} — افتراضات التكلفة التاريخية ناقصة.",
                color = Color(0xFFFFD38A),
                fontSize = 8.sp,
            )
        }
        Text(
            "هذا مجموع العروض التي سجلت نتائجها فقط، وليس حسابًا كاملاً للوردية ولا يشمل الرحلات غير المسجلة.",
            color = Color(0xFF8197A3),
            fontSize = 8.sp,
            lineHeight = 12.sp,
        )
    }
}

@Composable
private fun LatestOffer(event: RideOfferEvent) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            "${event.provider.displayName} · ${if (event.parseStatus.name == "DETECTED_WITH_DETAILS") "عرض بتفاصيل جزئية" else "عرض يحتاج مراجعة"}",
            color = Color(0xFF42E6D0),
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
        )
        Text(
            "السعر: ${event.fareAmount?.let { String.format(Locale.US, "%.2f", it) + " " + (event.currency ?: "") } ?: "غير ظاهر في الإشعار"}",
            color = Color(0xFFEAF4F7),
            fontSize = 10.sp,
        )
        Text(
            "المسافة: ${event.distanceKm?.let { String.format(Locale.US, "%.1f كم", it) + distanceMeaningLabel(event.distanceMeaning) } ?: "غير ظاهرة"}",
            color = Color(0xFFEAF4F7),
            fontSize = 10.sp,
        )
        Text(
            "من: ${event.pickup ?: "غير ظاهر"}   ←   إلى: ${event.destination ?: "غير ظاهر"}",
            color = Color(0xFFEAF4F7),
            fontSize = 10.sp,
        )
        Text(
            "يجب مراجعة تفاصيل العرض داخل تطبيق السائق؛ هذه القراءة لا تنفذ أي إجراء.",
            color = Color(0xFFFFD38A),
            fontSize = 9.sp,
        )
    }
}

@Composable
private fun RideOfferProfitabilityPanel(
    event: RideOfferEvent,
    profileStore: DriverCostProfileStore,
    resetToken: Int,
    outcomeStore: RideOfferOutcomeStore,
    savedOutcome: RideOfferOutcome?,
    onOutcomeSaved: (RideOfferOutcome) -> Unit,
) {
    var profile by remember(profileStore, resetToken) { mutableStateOf(profileStore.load()) }
    var showProfileDialog by remember(event.id, resetToken) { mutableStateOf(false) }
    var pickupDistance by remember(event.id, resetToken) {
        mutableStateOf(
            if (event.distanceMeaning == RideDistanceMeaning.TO_PICKUP) {
                event.distanceKm?.toString().orEmpty()
            } else "",
        )
    }
    var tripDistance by remember(event.id, resetToken) {
        mutableStateOf(
            if (event.distanceMeaning == RideDistanceMeaning.TRIP) {
                event.distanceKm?.toString().orEmpty()
            } else "",
        )
    }
    var repositionDistance by remember(event.id, resetToken) { mutableStateOf("") }
    var fareAmountBasis by remember(event.id, resetToken) {
        mutableStateOf(FareAmountBasis.UNCONFIRMED)
    }

    val evaluation = remember(
        event.id, profile, pickupDistance, tripDistance, repositionDistance, fareAmountBasis,
    ) {
        RideOfferProfitabilityPolicy.evaluate(
            event = event,
            profile = profile,
            pickupDistanceKm = parseDecimalInput(pickupDistance),
            tripDistanceKm = parseDecimalInput(tripDistance),
            fareAmountBasis = fareAmountBasis,
            emptyRepositionDistanceKm = parseDecimalInput(repositionDistance),
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("تقييم الجدوى الأولي", color = Color(0xFFEAF4F7), fontWeight = FontWeight.Bold, fontSize = 11.sp)
            TextButton(onClick = { showProfileDialog = true }) {
                Text("إعداد التكاليف", fontSize = 9.sp)
            }
        }

        Text(
            if (profile.isReadyForCalculation(fareAmountBasis)) "افتراضات التكلفة المطلوبة محفوظة محليًا." else "أكمل افتراضات التكلفة وحدد طبيعة مبلغ العرض لإظهار الصافي.",
            color = Color(0xFFB7C8D1),
            fontSize = 9.sp,
        )

        Text(
            "أدخل مسافتي الوصول للراكب والرحلة نفسها. لن نعتبر المسافة غير المعرّفة أنها إحدى المسافتين.",
            color = Color(0xFFFFD38A),
            fontSize = 9.sp,
            lineHeight = 14.sp,
        )
        Text(
            "ما طبيعة مبلغ الإشعار؟ لا نستطيع معرفة إن كان قبل خصم المنصة أو مستحق السائق بعد الخصم.",
            color = Color(0xFFFFD38A),
            fontSize = 9.sp,
            lineHeight = 14.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { fareAmountBasis = FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE },
                modifier = Modifier.weight(1f),
                enabled = fareAmountBasis != FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE,
            ) {
                Text("إجمالي قبل الخصم", fontSize = 8.sp)
            }
            Button(
                onClick = { fareAmountBasis = FareAmountBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE },
                modifier = Modifier.weight(1f),
                enabled = fareAmountBasis != FareAmountBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
            ) {
                Text("مستحق السائق بعد الخصم", fontSize = 8.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DecimalField("إلى الراكب كم", pickupDistance, Modifier.weight(1f)) {
                pickupDistance = it
            }
            DecimalField("مع الراكب كم", tripDistance, Modifier.weight(1f)) {
                tripDistance = it
            }
        }
        DecimalField(
            "تحرك فارغ بعد التوصيل كم (اكتب 0 صراحةً إن لم تحتسبه)",
            repositionDistance,
            Modifier.fillMaxWidth(),
        ) { repositionDistance = it }
        EvaluationSummary(evaluation)
        RideOfferOutcomePanel(
            event = event,
            profile = profile,
            evaluation = evaluation,
            outcomeStore = outcomeStore,
            savedOutcome = savedOutcome,
            onOutcomeSaved = onOutcomeSaved,
        )
        Text(
            "تقدير وليس قرار قبول: اخترت أنت أساس الأجرة، ويشمل حساب المسافة التحرك الفارغ الذي أدخلته. يفترض متوسط السرعة ووقت الانتظار المدخلين، ولا يعرف الزحام أو الإلغاءات أو أي مصروف لم تُدخله. راجع تفاصيل العرض والقرار النهائي لك.",
            color = Color(0xFF9CB0BC),
            fontSize = 8.sp,
            lineHeight = 12.sp,
        )
    }
    if (showProfileDialog) {
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            title = { Text("إعداد تكاليف السيارة والمنصة") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        "اكتب القيم التي تعرفها. أدخل صفرًا صراحةً للبنود التي لا تنطبق؛ لا يضع المحرك افتراضات مالية من عنده.",
                        color = Color(0xFFB7C8D1),
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DecimalField("الوقود جنيه/لتر", profile.fuelPriceEgpPerLiter, Modifier.weight(1f)) {
                            updateProfile(profileStore, profile.copy(fuelPriceEgpPerLiter = it)) { profile = it }
                        }
                        DecimalField("كم لكل لتر", profile.fuelEfficiencyKmPerLiter, Modifier.weight(1f)) {
                            updateProfile(profileStore, profile.copy(fuelEfficiencyKmPerLiter = it)) { profile = it }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DecimalField("عمولة/خصم %", profile.platformFeePercent, Modifier.weight(1f)) {
                            updateProfile(profileStore, profile.copy(platformFeePercent = it)) { profile = it }
                        }
                        DecimalField("استهلاك وصيانة ج/كم", profile.vehicleReserveEgpPerKm, Modifier.weight(1f)) {
                            updateProfile(profileStore, profile.copy(vehicleReserveEgpPerKm = it)) { profile = it }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DecimalField("متوسط السرعة كم/س", profile.averageSpeedKmh, Modifier.weight(1f)) {
                            updateProfile(profileStore, profile.copy(averageSpeedKmh = it)) { profile = it }
                        }
                        DecimalField("وصول وانتظار بالدقائق", profile.pickupAndWaitBufferMinutes, Modifier.weight(1f)) {
                            updateProfile(profileStore, profile.copy(pickupAndWaitBufferMinutes = it)) { profile = it }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DecimalField("مصاريف أخرى للرحلة ج", profile.otherTripCostEgp, Modifier.weight(1f)) {
                            updateProfile(profileStore, profile.copy(otherTripCostEgp = it)) { profile = it }
                        }
                        DecimalField("هدف الصافي ج/ساعة", profile.targetNetEgpPerHour, Modifier.weight(1f)) {
                            updateProfile(profileStore, profile.copy(targetNetEgpPerHour = it)) { profile = it }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProfileDialog = false }) {
                    Text("تم")
                }
            },
        )
    }

}

@Composable
private fun RideOfferOutcomePanel(
    event: RideOfferEvent,
    profile: DriverCostProfile,
    evaluation: RideOfferEvaluation,
    outcomeStore: RideOfferOutcomeStore,
    savedOutcome: RideOfferOutcome?,
    onOutcomeSaved: (RideOfferOutcome) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var showCompletedDialog by remember(event.id, savedOutcome?.recordedAtEpochMillis) {
        mutableStateOf(false)
    }
    var payoutText by remember(event.id, savedOutcome?.recordedAtEpochMillis) {
        mutableStateOf(savedOutcome?.actualDriverPayoutEgp?.toString().orEmpty())
    }
    var distanceText by remember(event.id, savedOutcome?.recordedAtEpochMillis) {
        mutableStateOf(savedOutcome?.actualTotalDistanceKm?.toString().orEmpty())
    }
    var durationText by remember(event.id, savedOutcome?.recordedAtEpochMillis) {
        mutableStateOf(savedOutcome?.actualDurationMinutes?.toString().orEmpty())
    }
    var otherCostsText by remember(event.id, savedOutcome?.recordedAtEpochMillis) {
        mutableStateOf(savedOutcome?.actualOtherCostsEgp?.toString().orEmpty())
    }
    var statusMessage by remember(event.id, savedOutcome?.recordedAtEpochMillis) {
        mutableStateOf("")
    }

    val actualEvaluation = remember(savedOutcome) {
        savedOutcome?.let(RideOfferOutcomePolicy::calculate)
    }

    fun saveStatus(status: RideOfferOutcomeStatus) {
        val outcome = RideOfferOutcome(
            offerId = event.id,
            provider = event.provider,
            offerReceivedAtEpochMillis = event.receivedAtEpochMillis,
            status = status,
            recordedAtEpochMillis = System.currentTimeMillis(),
            estimatedNetEgp = evaluation.estimatedNetEgp.takeIf { evaluation.isCalculated },
            estimatedNetPerHourEgp = evaluation.estimatedNetPerHourEgp.takeIf { evaluation.isCalculated },
        )
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { outcomeStore.save(outcome) } }
                .onSuccess {
                    onOutcomeSaved(outcome)
                    statusMessage = "تم حفظ النتيجة محليًا بصورة مشفرة."
                }
                .onFailure { statusMessage = "تعذر حفظ النتيجة. راجع البيانات ثم حاول مرة أخرى." }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            "ماذا حدث لهذا العرض؟",
            color = Color(0xFFEAF4F7),
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
        )
        savedOutcome?.let { outcome ->
            Text(
                "النتيجة المسجلة: " + outcome.status.toArabicLabel(),
                color = Color(0xFF42E6D0),
                fontSize = 9.sp,
            )
            if (outcome.status == RideOfferOutcomeStatus.COMPLETED) {
                if (actualEvaluation?.isCalculated == true) {
                    Text(
                        "صافي التشغيل المحسوب: " + money(actualEvaluation.actualOperatingNetEgp) +
                            " ج · " + money(actualEvaluation.actualNetPerHourEgp) + " ج/ساعة",
                        color = Color(0xFFEAF4F7),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    actualEvaluation.netVarianceEgp?.let { variance ->
                        Text(
                            "الفارق عن صافي التقدير: " +
                                (if (variance > 0.0) "+" else "") + money(variance) + " ج",
                            color = if (variance >= 0.0) Color(0xFF8FE6C0) else Color(0xFFFFC078),
                            fontSize = 9.sp,
                        )
                    }
                    actualEvaluation.hourlyVarianceEgp?.let { variance ->
                        Text(
                            "الفارق عن التقدير الساعي: " +
                                (if (variance > 0.0) "+" else "") + money(variance) + " ج/ساعة",
                            color = if (variance >= 0.0) Color(0xFF8FE6C0) else Color(0xFFFFC078),
                            fontSize = 9.sp,
                        )
                    }
                } else {
                    Text(
                        "لا يمكن حساب صافي التشغيل بعد. المطلوب: " +
                            (actualEvaluation?.missingInputs?.joinToString("، ") ?: "مدخلات التكلفة"),
                        color = Color(0xFFFFD38A),
                        fontSize = 9.sp,
                        lineHeight = 13.sp,
                    )
                }
            }
        } ?: Text(
            "سجّل النتيجة بعد اتخاذ قرارك داخل تطبيق السائق. لا ينفذ هذا السجل أي قبول أو تخطٍ.",
            color = Color(0xFFB7C8D1),
            fontSize = 9.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Button(
                onClick = { showCompletedDialog = true },
                modifier = Modifier.weight(1f),
            ) {
                Text("تمت الرحلة", fontSize = 8.sp)
            }
            TextButton(
                onClick = { saveStatus(RideOfferOutcomeStatus.SKIPPED) },
                modifier = Modifier.weight(1f),
            ) {
                Text("تخطيته", fontSize = 8.sp)
            }
            TextButton(
                onClick = { saveStatus(RideOfferOutcomeStatus.CANCELLED) },
                modifier = Modifier.weight(1f),
            ) {
                Text("أُلغي", fontSize = 8.sp)
            }
        }
        if (statusMessage.isNotBlank()) {
            Text(statusMessage, color = Color(0xFF9CB0BC), fontSize = 8.sp)
        }
        Text(
            "النتيجة التشغيلية تُحسب من مستحق السائق بعد خصم المنصة مطروحًا منه الوقود واحتياطي السيارة والمصاريف الفعلية، باستخدام افتراضات التكلفة المحلية.",
            color = Color(0xFF8197A3),
            fontSize = 8.sp,
            lineHeight = 12.sp,
        )
    }

    if (showCompletedDialog) {
        AlertDialog(
            onDismissRequest = { showCompletedDialog = false },
            title = { Text("تسجيل الرحلة المكتملة") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        "اكتب الأرقام الفعلية بعد انتهاء الرحلة. مبلغ السائق هنا بعد خصم المنصة؛ لن نخصم العمولة مرة أخرى. أدخل صفرًا صراحةً للمصاريف الإضافية إذا لم توجد.",
                        color = Color(0xFFB7C8D1),
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                    DecimalField(
                        "المبلغ الذي وصلك بعد خصم المنصة — جنيه",
                        payoutText,
                        Modifier.fillMaxWidth(),
                    ) { payoutText = it }
                    DecimalField(
                        "إجمالي المسافة الفعلية — كم",
                        distanceText,
                        Modifier.fillMaxWidth(),
                    ) { distanceText = it }
                    DecimalField(
                        "المدة من قبول الرحلة حتى انتهائها — دقيقة",
                        durationText,
                        Modifier.fillMaxWidth(),
                    ) { durationText = it }
                    DecimalField(
                        "مصاريف أخرى فعلية — جنيه",
                        otherCostsText,
                        Modifier.fillMaxWidth(),
                    ) { otherCostsText = it }
                    Text(
                        "تتضمن المسافة الفعلية طريق الوصول للراكب والرحلة وأي تحرك فارغ تريد احتسابه. وتتضمن المدة الانتظار والزحام الفعليين.",
                        color = Color(0xFFFFD38A),
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                    if (statusMessage.isNotBlank()) {
                        Text(statusMessage, color = Color(0xFFFFC078), fontSize = 9.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val outcome = RideOfferOutcome(
                            offerId = event.id,
                            provider = event.provider,
                            offerReceivedAtEpochMillis = event.receivedAtEpochMillis,
                            status = RideOfferOutcomeStatus.COMPLETED,
                            recordedAtEpochMillis = System.currentTimeMillis(),
                            actualDriverPayoutEgp = parseDecimalInput(payoutText),
                            actualTotalDistanceKm = parseDecimalInput(distanceText),
                            actualDurationMinutes = parseDecimalInput(durationText),
                            actualOtherCostsEgp = parseDecimalInput(otherCostsText),
                            fuelPriceEgpPerLiterSnapshot = profile.fuelPriceEgpPerLiter,
                            fuelEfficiencyKmPerLiterSnapshot = profile.fuelEfficiencyKmPerLiter,
                            vehicleReserveEgpPerKmSnapshot = profile.vehicleReserveEgpPerKm,
                            estimatedNetEgp = evaluation.estimatedNetEgp.takeIf { evaluation.isCalculated },
                            estimatedNetPerHourEgp = evaluation.estimatedNetPerHourEgp.takeIf { evaluation.isCalculated },
                        )
                        val validation = runCatching { RideOfferOutcomePolicy.validate(outcome) }
                        if (validation.isFailure) {
                            statusMessage = "أكمل الأرقام الأربعة بقيم صحيحة؛ استخدم صفرًا صراحةً للمصاريف غير الموجودة."
                        } else {
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { outcomeStore.save(outcome) } }
                                    .onSuccess {
                                        onOutcomeSaved(outcome)
                                        statusMessage = "تم تسجيل الرحلة وحفظها مشفرة محليًا."
                                        showCompletedDialog = false
                                    }
                                    .onFailure {
                                        statusMessage = "تعذر حفظ الرحلة؛ لم يتغير السجل المحفوظ."
                                    }
                            }
                        }
                    },
                ) {
                    Text("حفظ النتيجة")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCompletedDialog = false }) {
                    Text("إلغاء")
                }
            },
        )
    }
}

private fun RideOfferOutcomeStatus.toArabicLabel(): String = when (this) {
    RideOfferOutcomeStatus.COMPLETED -> "اكتملت الرحلة"
    RideOfferOutcomeStatus.SKIPPED -> "تم تخطي العرض"
    RideOfferOutcomeStatus.CANCELLED -> "أُلغي الطلب"
    RideOfferOutcomeStatus.EXPIRED -> "انتهت صلاحية العرض"
}

@Composable
private fun DecimalField(
    label: String,
    value: Double?,
    modifier: Modifier = Modifier,
    onValueChange: (Double?) -> Unit,
) {
    DecimalField(label, value?.toString().orEmpty(), modifier) { text ->
        onValueChange(parseDecimalInput(text))
    }
}

@Composable
private fun DecimalField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label, fontSize = 8.sp, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = TextStyle(color = Color(0xFFEAF4F7), fontSize = 11.sp),
        shape = RoundedCornerShape(11.dp),
    )
}

@Composable
private fun EvaluationSummary(evaluation: RideOfferEvaluation) {
    val decisionColor = when (evaluation.decision) {
        RideOfferDecision.INSUFFICIENT_DATA -> Color(0xFFFFD38A)
        RideOfferDecision.NEGATIVE_NET -> Color(0xFFFF8B8B)
        RideOfferDecision.BELOW_TARGET -> Color(0xFFFFC078)
        RideOfferDecision.MEETS_TARGET_FOR_REVIEW -> Color(0xFF8FE6C0)
    }
    val heading = when (evaluation.decision) {
        RideOfferDecision.INSUFFICIENT_DATA -> "الحساب متوقف — بيانات ناقصة"
        RideOfferDecision.NEGATIVE_NET -> "صافي التقدير سالب"
        RideOfferDecision.BELOW_TARGET -> "أقل من هدفك الساعي"
        RideOfferDecision.MEETS_TARGET_FOR_REVIEW -> "حقق هدفك الحسابي — يحتاج مراجعتك"
    }
    val platformFeeLabel = when (evaluation.fareAmountBasis) {
        FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE -> "خصم المنصة"
        FareAmountBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE -> "المنصة مخصومة مسبقًا"
        FareAmountBasis.UNCONFIRMED -> "خصم المنصة غير محدد"
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(heading, color = decisionColor, fontWeight = FontWeight.Bold, fontSize = 10.sp)
        if (!evaluation.isCalculated) {
            Text(
                "المطلوب: ${evaluation.missingInputs.joinToString("، ").ifBlank { "أجرة مؤكدة ومسافتان واضحتان" }}",
                color = Color(0xFFEAF4F7),
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
        } else {
            Text(
                "الأجرة ${money(evaluation.grossFareEgp)} − $platformFeeLabel ${money(evaluation.platformFeeEgp)} − الوقود ${money(evaluation.fuelCostEgp)} − الصيانة/الاستهلاك ${money(evaluation.vehicleReserveEgp)} − الإضافي ${money(evaluation.otherTripCostEgp)}",
                color = Color(0xFFB7C8D1),
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
            Text(
                "صافي تقديري: ${money(evaluation.estimatedNetEgp)} ج · ${money(evaluation.estimatedNetPerHourEgp)} ج/ساعة",
                color = Color(0xFFEAF4F7),
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
            )
            Text(
                "المسافة ${number(evaluation.totalDistanceKm)} كم (منها ${number(evaluation.repositionDistanceKm)} كم تحرك فارغ) · الوقت ${number(evaluation.estimatedDurationMinutes)} دقيقة · هدفك ${money(evaluation.targetNetEgpPerHour)} ج/ساعة",
                color = Color(0xFFB7C8D1),
                fontSize = 9.sp,
            )
        }
    }
}

private fun updateProfile(
    store: DriverCostProfileStore,
    profile: DriverCostProfile,
    onUpdated: (DriverCostProfile) -> Unit,
) {
    store.save(profile)
    onUpdated(profile)
}

private fun DriverCostProfile.isReadyForCalculation(fareBasis: FareAmountBasis): Boolean =
    fareBasis != FareAmountBasis.UNCONFIRMED &&
        fuelPriceEgpPerLiter != null &&
        fuelEfficiencyKmPerLiter != null &&
        (fareBasis != FareAmountBasis.GROSS_BEFORE_PLATFORM_FEE || platformFeePercent != null) &&
        vehicleReserveEgpPerKm != null &&
        averageSpeedKmh != null &&
        pickupAndWaitBufferMinutes != null &&
        otherTripCostEgp != null &&
        targetNetEgpPerHour != null

private fun parseDecimalInput(value: String): Double? {
    val normalized = buildString(value.length) {
        value.trim().forEach { char ->
            when (char) {
                in '٠'..'٩' -> append('0' + (char - '٠'))
                in '۰'..'۹' -> append('0' + (char - '۰'))
                '٫', ',' -> append('.')
                '٬', ' ' -> Unit
                else -> append(char)
            }
        }
    }
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun money(value: Double?): String =
    value?.let { String.format(Locale.US, "%.2f", it) } ?: "—"

private fun number(value: Double?): String =
    value?.let { String.format(Locale.US, "%.1f", it) } ?: "—"

private fun distanceMeaningLabel(meaning: RideDistanceMeaning): String = when (meaning) {
    RideDistanceMeaning.UNKNOWN -> " · معنى المسافة غير محدد"
    RideDistanceMeaning.TO_PICKUP -> " · إلى الاستلام"
    RideDistanceMeaning.TRIP -> " · مسافة الرحلة"
}

private fun hasNotificationAccess(context: android.content.Context): Boolean {
    val enabledListeners = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners",
    ).orEmpty()
    val expected = ComponentName(context, RideOfferNotificationListenerService::class.java)
    return enabledListeners.split(':')
        .mapNotNull { ComponentName.unflattenFromString(it) }
        .any { it == expected }
}
