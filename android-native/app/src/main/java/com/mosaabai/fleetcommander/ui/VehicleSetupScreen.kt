package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.settings.FuelMode
import com.mosaabai.fleetcommander.settings.VehicleSetup
import com.mosaabai.fleetcommander.settings.VehicleSetupAssessment
import com.mosaabai.fleetcommander.settings.VehicleSetupCalculator
import com.mosaabai.fleetcommander.settings.VehicleSetupDocument
import com.mosaabai.fleetcommander.settings.VehicleSetupField
import com.mosaabai.fleetcommander.settings.VehicleSetupFormat
import com.mosaabai.fleetcommander.settings.VehicleSetupIssue
import com.mosaabai.fleetcommander.settings.VehicleSetupIssueKind
import com.mosaabai.fleetcommander.settings.VehicleSetupStore
import com.mosaabai.fleetcommander.settings.toOperatingProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SetupText = Color(0xFFEAF4F7)
private val SetupMuted = Color(0xFF9CB0BC)
private val SetupAccent = Color(0xFF42E6D0)
private val SetupWarning = Color(0xFFFFD38A)
private val SetupError = Color(0xFFFF8A8A)
private val SetupCardColor = Color(0xFF10212D)

/**
 * One screen the captain fills once: fuel, prices, burn rate, shift target, rent,
 * hours and allowed kilometres. Every cost figure below it is derived live from
 * what he types; nothing is a remembered constant.
 *
 * Saving writes the setup to its own encrypted file and, when [operationsStore] is
 * supplied, hands the same numbers to the operating profile the engines read.
 */
@Composable
fun VehicleSetupScreen(
    store: VehicleSetupStore,
    operationsStore: DriverOperationsStore? = null,
    onSaved: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val defaults = VehicleSetup.DEFAULTS
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("بنحمّل إعدادات السيارة المحفوظة…") }
    var savedAtEpochMillis by remember { mutableStateOf<Long?>(null) }

    var fuelMode by remember { mutableStateOf(defaults.fuelMode) }
    var gasPrice by remember { mutableStateOf(VehicleSetupFormat.input(defaults.gasPriceEgpPerCubicMeter)) }
    var gasKm by remember { mutableStateOf(VehicleSetupFormat.input(defaults.gasKmPerCubicMeter)) }
    var petrolPrice by remember { mutableStateOf(VehicleSetupFormat.input(defaults.petrolPriceEgpPerLitre)) }
    var petrolKm by remember { mutableStateOf(VehicleSetupFormat.input(defaults.petrolKmPerLitre)) }
    var gasShare by remember { mutableStateOf(VehicleSetupFormat.input(defaults.gasSharePercent)) }
    var idlePetrol by remember { mutableStateOf(VehicleSetupFormat.input(defaults.idlePetrolEgpPerShift)) }
    var netTarget by remember { mutableStateOf(VehicleSetupFormat.input(defaults.netTargetEgpPerShift)) }
    var rent by remember { mutableStateOf(VehicleSetupFormat.input(defaults.rentEgpPerShift)) }
    var shiftHours by remember { mutableStateOf(VehicleSetupFormat.input(defaults.shiftHours)) }
    var allowedKm by remember { mutableStateOf(VehicleSetupFormat.input(defaults.allowedKmPerShift)) }

    fun applySetup(setup: VehicleSetup) {
        fuelMode = setup.fuelMode
        gasPrice = VehicleSetupFormat.input(setup.gasPriceEgpPerCubicMeter)
        gasKm = VehicleSetupFormat.input(setup.gasKmPerCubicMeter)
        petrolPrice = VehicleSetupFormat.input(setup.petrolPriceEgpPerLitre)
        petrolKm = VehicleSetupFormat.input(setup.petrolKmPerLitre)
        gasShare = VehicleSetupFormat.input(setup.gasSharePercent)
        idlePetrol = VehicleSetupFormat.input(setup.idlePetrolEgpPerShift)
        netTarget = VehicleSetupFormat.input(setup.netTargetEgpPerShift)
        rent = VehicleSetupFormat.input(setup.rentEgpPerShift)
        shiftHours = VehicleSetupFormat.input(setup.shiftHours)
        allowedKm = VehicleSetupFormat.input(setup.allowedKmPerShift)
    }

    LaunchedEffect(store) {
        runCatching { withContext(Dispatchers.IO) { store.load() } }
            .onSuccess { document ->
                if (document == null) {
                    status = "مفيش إعدادات محفوظة على الجهاز. دي القيم الافتراضية، راجعها واحفظ."
                } else {
                    applySetup(document.setup)
                    savedAtEpochMillis = document.savedAtEpochMillis
                    status = "تم تحميل الإعدادات المحفوظة."
                }
            }
            .onFailure { status = "تعذر قراءة ملف الإعدادات المشفّر. القيم المعروضة افتراضية ولم تُستبدل بياناتك." }
    }

    val setup = VehicleSetup(
        fuelMode = fuelMode,
        gasPriceEgpPerCubicMeter = LocalizedDecimalInput.parse(gasPrice),
        gasKmPerCubicMeter = LocalizedDecimalInput.parse(gasKm),
        petrolPriceEgpPerLitre = LocalizedDecimalInput.parse(petrolPrice),
        petrolKmPerLitre = LocalizedDecimalInput.parse(petrolKm),
        gasSharePercent = LocalizedDecimalInput.parse(gasShare),
        idlePetrolEgpPerShift = LocalizedDecimalInput.parse(idlePetrol),
        netTargetEgpPerShift = LocalizedDecimalInput.parse(netTarget),
        rentEgpPerShift = LocalizedDecimalInput.parse(rent),
        shiftHours = LocalizedDecimalInput.parse(shiftHours),
        allowedKmPerShift = LocalizedDecimalInput.parse(allowedKm),
    )
    val assessment = VehicleSetupCalculator.assess(setup)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "ملف السيارة والإعدادات",
                color = SetupText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "تظبطها مرة واحدة. كل أرقام التشغيل تحت بتتحسب من اللي بتدخله هنا، مش أرقام مكتوبة بالإيد.",
                color = SetupMuted,
                fontSize = 10.sp,
                lineHeight = 15.sp,
            )

            SetupCard(title = "نوع الوقود") {
                FuelModeSelector(selected = fuelMode, onSelect = { fuelMode = it })
                if (fuelMode == FuelMode.GAS || fuelMode == FuelMode.BOTH) {
                    SetupNumberField(
                        label = "سعر المتر المكعب غاز (جنيه)",
                        value = gasPrice,
                        isError = assessment.hasIssue(VehicleSetupField.GAS_PRICE_PER_CUBIC_METER),
                        onValueChange = { gasPrice = it },
                    )
                    SetupNumberField(
                        label = "كم لكل متر مكعب",
                        value = gasKm,
                        isError = assessment.hasIssue(VehicleSetupField.GAS_KM_PER_CUBIC_METER),
                        onValueChange = { gasKm = it },
                    )
                }
                if (fuelMode == FuelMode.PETROL || fuelMode == FuelMode.BOTH) {
                    SetupNumberField(
                        label = "سعر لتر بنزين 92 (جنيه)",
                        value = petrolPrice,
                        isError = assessment.hasIssue(VehicleSetupField.PETROL_PRICE_PER_LITRE),
                        onValueChange = { petrolPrice = it },
                    )
                    SetupNumberField(
                        label = "كم لكل لتر بنزين",
                        value = petrolKm,
                        isError = assessment.hasIssue(VehicleSetupField.PETROL_KM_PER_LITRE),
                        onValueChange = { petrolKm = it },
                    )
                }
                if (fuelMode == FuelMode.BOTH) {
                    SetupNumberField(
                        label = "٪ الكيلومترات اللي بتشتغل غاز",
                        value = gasShare,
                        isError = assessment.hasIssue(VehicleSetupField.GAS_SHARE_PERCENT),
                        onValueChange = { gasShare = it },
                    )
                }
                SetupNumberField(
                    label = "بنزين الدوارة لكل شيفت (جنيه) — اختياري",
                    value = idlePetrol,
                    isError = assessment.hasIssue(VehicleSetupField.IDLE_PETROL_PER_SHIFT),
                    onValueChange = { idlePetrol = it },
                )
                Text(
                    "بنزين التسخين والدوارة بيتسحب فعلًا حتى لو العربية غاز. سيبه فاضي لو مش عارفه، وبعدها الرقم بيتحسب صفر وهتلاقيه مكتوب تحت.",
                    color = SetupMuted,
                    fontSize = 9.sp,
                    lineHeight = 13.sp,
                )
            }

            SetupCard(title = "الشيفت والهدف") {
                SetupNumberField(
                    label = "هدف الصافي للشيفت (جنيه)",
                    value = netTarget,
                    isError = assessment.hasIssue(VehicleSetupField.NET_TARGET_PER_SHIFT),
                    onValueChange = { netTarget = it },
                )
                SetupNumberField(
                    label = "الإيجار للشيفت (جنيه)",
                    value = rent,
                    isError = assessment.hasIssue(VehicleSetupField.RENT_PER_SHIFT),
                    onValueChange = { rent = it },
                )
                SetupNumberField(
                    label = "ساعات الشيفت",
                    value = shiftHours,
                    isError = assessment.hasIssue(VehicleSetupField.SHIFT_HOURS),
                    onValueChange = { shiftHours = it },
                )
                SetupNumberField(
                    label = "مسموح الكيلومترات للشيفت",
                    value = allowedKm,
                    isError = assessment.hasIssue(VehicleSetupField.ALLOWED_KM_PER_SHIFT),
                    onValueChange = { allowedKm = it },
                )
            }

            SetupCard(title = "الأرقام المحسوبة") {
                if (assessment.numbers == null) {
                    Text(
                        "لسه فيه مدخلات ناقصة أو خارج المدى، فمفيش أرقام محسوبة.",
                        color = SetupWarning,
                        fontSize = 10.sp,
                    )
                    assessment.issues.forEach { issue ->
                        Text(issue.describe(), color = SetupError, fontSize = 9.sp, lineHeight = 13.sp)
                    }
                } else {
                    val numbers = assessment.numbers
                    DerivedRow(
                        "وقود التشغيل لكل كم",
                        "${VehicleSetupFormat.money(numbers.operatingFuelCostPerKmEgp)} جنيه",
                    )
                    fuelFormula(setup)?.let { FormulaLine(it) }
                    DerivedRow(
                        "بنزين الدوارة للشيفت",
                        if (numbers.idlePetrolEntered) {
                            "${VehicleSetupFormat.money(numbers.idlePetrolEgpPerShift)} جنيه"
                        } else {
                            "مش محدد — اتحسب صفر"
                        },
                    )
                    DerivedRow(
                        "بنزين الدوارة لكل كم",
                        "${VehicleSetupFormat.money(numbers.idlePetrolCostPerKmEgp)} جنيه",
                    )
                    FormulaLine(
                        "${VehicleSetupFormat.money(numbers.idlePetrolEgpPerShift)} ÷ " +
                            "${VehicleSetupFormat.input(setup.allowedKmPerShift)} = " +
                            VehicleSetupFormat.money(numbers.idlePetrolCostPerKmEgp),
                    )
                    DerivedRow(
                        "إجمالي الوقود لكل كم",
                        "${VehicleSetupFormat.money(numbers.fuelCostPerKmEgp)} جنيه",
                        emphasis = true,
                    )
                    FormulaLine(
                        "${VehicleSetupFormat.rate(numbers.operatingFuelCostPerKmEgp)} + " +
                            "${VehicleSetupFormat.rate(numbers.idlePetrolCostPerKmEgp)} = " +
                            VehicleSetupFormat.rate(numbers.fuelCostPerKmEgp),
                    )
                    if (!numbers.idlePetrolEntered) {
                        Text(
                            "بنزين الدوارة مش محدد، فالمطلوب تحت ناقص بمقداره. دخّله عشان الرقم يطلع مضبوط.",
                            color = SetupWarning,
                            fontSize = 9.sp,
                            lineHeight = 13.sp,
                        )
                    }
                    DerivedRow(
                        "وقود الشيفت (${VehicleSetupFormat.input(setup.allowedKmPerShift)} كم)",
                        "${VehicleSetupFormat.money(numbers.fuelCostPerShiftEgp)} جنيه",
                    )
                    FormulaLine(
                        "${VehicleSetupFormat.rate(numbers.fuelCostPerKmEgp)} × " +
                            "${VehicleSetupFormat.input(setup.allowedKmPerShift)} = " +
                            VehicleSetupFormat.money(numbers.fuelCostPerShiftEgp),
                    )
                    DerivedRow(
                        "هدف + إيجار",
                        "${VehicleSetupFormat.money(numbers.grossNeededPerShiftEgp - numbers.fuelCostPerShiftEgp)} جنيه",
                    )
                    DerivedRow(
                        "المطلوب إجمالًا للشيفت",
                        "${VehicleSetupFormat.money(numbers.grossNeededPerShiftEgp)} جنيه",
                        emphasis = true,
                    )
                    FormulaLine(
                        "هدف ${VehicleSetupFormat.input(setup.netTargetEgpPerShift)} + إيجار " +
                            "${VehicleSetupFormat.input(setup.rentEgpPerShift)} + وقود " +
                            VehicleSetupFormat.money(numbers.fuelCostPerShiftEgp) +
                            " = " + VehicleSetupFormat.money(numbers.grossNeededPerShiftEgp),
                    )
                    DerivedRow(
                        "المطلوب لكل كم (إجمالي)",
                        "${VehicleSetupFormat.money(numbers.requiredGrossPerKmEgp)} جنيه",
                        emphasis = true,
                    )
                    FormulaLine(
                        "${VehicleSetupFormat.money(numbers.grossNeededPerShiftEgp)} ÷ " +
                            "${VehicleSetupFormat.input(setup.allowedKmPerShift)} = " +
                            VehicleSetupFormat.money(numbers.requiredGrossPerKmEgp),
                    )
                    DerivedRow(
                        "المطلوب لكل ساعة (إجمالي)",
                        "${VehicleSetupFormat.money(numbers.requiredGrossPerHourEgp)} جنيه",
                        emphasis = true,
                    )
                    FormulaLine(
                        "${VehicleSetupFormat.money(numbers.grossNeededPerShiftEgp)} ÷ " +
                            "${VehicleSetupFormat.input(setup.shiftHours)} = " +
                            VehicleSetupFormat.money(numbers.requiredGrossPerHourEgp),
                    )
                    DerivedRow("صافي لكل كم", "${VehicleSetupFormat.money(numbers.netPerKmEgp)} جنيه")
                    DerivedRow("صافي لكل ساعة", "${VehicleSetupFormat.money(numbers.netPerHourEgp)} جنيه")
                    Text(
                        "الجنيه/كم والجنيه/ساعة هنا إجمالي قبل عمولة المنصة، لأنها بتتحسب على السعر اللي بتشوفه. العمولة بتتخصم في حكم العرض نفسه.",
                        color = SetupMuted,
                        fontSize = 9.sp,
                        lineHeight = 13.sp,
                    )
                }
            }

            Button(
                onClick = {
                    if (!assessment.ready) {
                        status = "راجع الحقول المعلّمة قبل الحفظ."
                    } else {
                        busy = true
                        scope.launch {
                            status = "بنحفظ على الجهاز…"
                            val now = System.currentTimeMillis()
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    store.save(VehicleSetupDocument(setup, now))
                                    if (operationsStore != null) {
                                        val profile = setup.toOperatingProfile(
                                            updatedAtEpochMillis = now,
                                            existing = operationsStore.load().vehicleProfile,
                                        )
                                        if (profile != null) operationsStore.saveVehicleProfile(profile)
                                    }
                                }
                            }.onSuccess {
                                savedAtEpochMillis = now
                                status = "اتحفظت الإعدادات على الجهاز، وأرقام التشغيل اتحدّثت من نفس المدخلات."
                                onSaved()
                            }.onFailure { error ->
                                status = error.message ?: "تعذر حفظ الإعدادات."
                            }
                            busy = false
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "جارٍ الحفظ…" else "حفظ إعدادات السيارة", fontSize = 12.sp)
            }
            TextButton(
                onClick = {
                    applySetup(VehicleSetup.DEFAULTS)
                    status = "رجعت القيم الافتراضية. لسه محتاج تحفظ."
                },
                enabled = !busy,
            ) {
                Text("استعادة القيم الافتراضية", color = SetupAccent, fontSize = 10.sp)
            }
            Text(status, color = SetupWarning, fontSize = 9.sp, lineHeight = 13.sp)
            savedAtEpochMillis?.let { savedAt ->
                Text(
                    "آخر حفظ: ${formatTimestamp(savedAt)}",
                    color = SetupMuted,
                    fontSize = 9.sp,
                )
            }
        }
    }
}

@Composable
private fun SetupCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SetupCardColor),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, color = SetupText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            content()
        }
    }
}

@Composable
private fun SetupNumberField(
    label: String,
    value: String,
    isError: Boolean,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(12)) },
        label = { Text(label, fontSize = 10.sp) },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FuelModeSelector(selected: FuelMode, onSelect: (FuelMode) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FuelMode.entries.forEach { mode ->
            val isSelected = mode == selected
            TextButton(
                onClick = { onSelect(mode) },
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = mode.label() },
            ) {
                Text(
                    text = if (isSelected) "✓ ${mode.label()}" else mode.label(),
                    color = if (isSelected) SetupAccent else SetupMuted,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun DerivedRow(label: String, value: String, emphasis: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            color = if (emphasis) SetupText else SetupMuted,
            fontSize = 10.sp,
            fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f).padding(end = 6.dp),
        )
        Text(
            text = value,
            color = if (emphasis) SetupAccent else SetupText,
            fontSize = if (emphasis) 12.sp else 11.sp,
            fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun FormulaLine(text: String) {
    Text(text, color = SetupMuted, fontSize = 9.sp, lineHeight = 13.sp)
}

private fun fuelFormula(setup: VehicleSetup): String? {
    val gasPrice = VehicleSetupFormat.money(setup.gasPriceEgpPerCubicMeter)
    val gasKm = VehicleSetupFormat.money(setup.gasKmPerCubicMeter)
    val petrolPrice = VehicleSetupFormat.money(setup.petrolPriceEgpPerLitre)
    val petrolKm = VehicleSetupFormat.money(setup.petrolKmPerLitre)
    return when (setup.fuelMode) {
        FuelMode.GAS -> "$gasPrice ÷ $gasKm كم/م³"
        FuelMode.PETROL -> "$petrolPrice ÷ $petrolKm كم/لتر"
        FuelMode.BOTH -> {
            val share = setup.gasSharePercent ?: return null
            val gasPart = VehicleSetupFormat.rate(
                (setup.gasPriceEgpPerCubicMeter ?: return null) / (setup.gasKmPerCubicMeter ?: return null),
            )
            val petrolPart = VehicleSetupFormat.rate(
                (setup.petrolPriceEgpPerLitre ?: return null) / (setup.petrolKmPerLitre ?: return null),
            )
            "خليط: ${VehicleSetupFormat.input(share)}% غاز ($gasPart) + " +
                "${VehicleSetupFormat.input(100.0 - share)}% بنزين ($petrolPart)"
        }
    }
}

private fun FuelMode.label(): String = when (this) {
    FuelMode.GAS -> "غاز"
    FuelMode.PETROL -> "بنزين"
    FuelMode.BOTH -> "الاتنين"
}

private fun VehicleSetupField.label(): String = when (this) {
    VehicleSetupField.GAS_PRICE_PER_CUBIC_METER -> "سعر المتر المكعب"
    VehicleSetupField.GAS_KM_PER_CUBIC_METER -> "كم لكل متر مكعب"
    VehicleSetupField.PETROL_PRICE_PER_LITRE -> "سعر لتر البنزين"
    VehicleSetupField.PETROL_KM_PER_LITRE -> "كم لكل لتر بنزين"
    VehicleSetupField.GAS_SHARE_PERCENT -> "نسبة الكيلومترات على الغاز"
    VehicleSetupField.IDLE_PETROL_PER_SHIFT -> "بنزين الدوارة"
    VehicleSetupField.NET_TARGET_PER_SHIFT -> "هدف الصافي للشيفت"
    VehicleSetupField.RENT_PER_SHIFT -> "الإيجار للشيفت"
    VehicleSetupField.SHIFT_HOURS -> "ساعات الشيفت"
    VehicleSetupField.ALLOWED_KM_PER_SHIFT -> "مسموح الكيلومترات"
}

private fun VehicleSetupIssue.describe(): String = when (kind) {
    VehicleSetupIssueKind.MISSING -> "${field.label()}: مطلوب"
    VehicleSetupIssueKind.OUT_OF_RANGE -> "${field.label()}: القيمة خارج المدى المسموح"
}

private fun formatTimestamp(epochMillis: Long): String =
    SimpleDateFormat("d MMM yyyy · HH:mm", Locale.forLanguageTag("ar-EG")).format(Date(epochMillis))
