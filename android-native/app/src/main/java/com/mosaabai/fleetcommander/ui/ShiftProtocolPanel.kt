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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.operations.CheckAnswer
import com.mosaabai.fleetcommander.operations.ProtocolStatus
import com.mosaabai.fleetcommander.operations.ShiftCashInput
import com.mosaabai.fleetcommander.operations.ShiftCloseProtocol
import com.mosaabai.fleetcommander.operations.ShiftCloseRecord
import com.mosaabai.fleetcommander.operations.ShiftCloseStore
import com.mosaabai.fleetcommander.operations.ShiftProtocolInput
import com.mosaabai.fleetcommander.operations.ShiftStartProtocol
import com.mosaabai.fleetcommander.operations.VehicleCheck
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFFEAF4F7)

/** PROPOSED. Advisory only: only the close record is saved, locally, and nothing blocks the shift. */
@Composable
fun ShiftProtocolPanel() {
    val context = LocalContext.current
    val store = remember { ShiftCloseStore(context) }
    val scope = rememberCoroutineScope()
    // Null while loading or if the log is unreadable; saving stays disabled then.
    var records by remember { mutableStateOf<List<ShiftCloseRecord>?>(null) }
    var storeMessage by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { store.load() } }
            .onSuccess { records = it }
            .onFailure { storeMessage = "تعذر قراءة سجل الإغلاق؛ لن نكتب فوقه." }
    }
    // Saved as "" / "F" / "P", one per VehicleCheck.
    var checks by rememberSaveable { mutableStateOf(List(VehicleCheck.entries.size) { "" }.joinToString(",")) }
    var startKm by rememberSaveable { mutableStateOf("") }
    var endKm by rememberSaveable { mutableStateOf("") }
    var opening by rememberSaveable { mutableStateOf("") }
    var collected by rememberSaveable { mutableStateOf("") }
    var spent by rememberSaveable { mutableStateOf("") }
    var counted by rememberSaveable { mutableStateOf("") }

    val codes = checks.split(",")
    val answers = VehicleCheck.entries.mapNotNull { check ->
        when (codes.getOrNull(check.ordinal)) {
            "F" -> check to CheckAnswer.FINE
            "P" -> check to CheckAnswer.PROBLEM
            else -> null
        }
    }.toMap()
    val start = ShiftStartProtocol.evaluate(answers, ShiftProtocolInput.odometerKm(startKm), records?.lastOrNull()?.endOdometerKm)
    val close = ShiftCloseProtocol.evaluate(
        ShiftCashInput(
            ShiftProtocolInput.piasters(opening),
            ShiftProtocolInput.piasters(collected),
            ShiftProtocolInput.piasters(spent),
            ShiftProtocolInput.piasters(counted),
        ),
        ShiftProtocolInput.odometerKm(startKm),
        ShiftProtocolInput.odometerKm(endKm),
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading("فحص بداية الوردية")
            VehicleCheck.entries.forEach { check ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(label(check), color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    listOf("F" to "سليم", "P" to "مشكلة").forEach { (code, text) ->
                        FilterChip(
                            selected = codes.getOrNull(check.ordinal) == code,
                            onClick = {
                                checks = codes.toMutableList().also { it[check.ordinal] = code }.joinToString(",")
                            },
                            label = { Text(text) },
                        )
                    }
                }
            }
            NumberField("عداد البداية (كم)", startKm, ShiftProtocolInput::odometerKm) { startKm = it }
            if (start.odometerBelowPrevious) {
                Text("عداد البداية أقل من نهاية آخر وردية محفوظة.", color = Color(0xFFFFD38A), fontSize = 12.sp)
            }
            StatusLine(start.status)

            Heading("إغلاق الوردية")
            NumberField("عداد النهاية (كم)", endKm, ShiftProtocolInput::odometerKm) { endKm = it }
            NumberField("كاش أول الوردية (ج.م)", opening) { opening = it }
            NumberField("الكاش المحصّل (ج.م)", collected) { collected = it }
            NumberField("المصروف كاش (ج.م)", spent) { spent = it }
            NumberField("الكاش المعدود الآن (ج.م)", counted) { counted = it }
            close.expectedCashPiasters?.let { Text("المتوقع: ${egp(it)}", color = Ink, fontSize = 13.sp) }
            close.differencePiasters?.let {
                val text = when {
                    it < 0 -> "عجز: ${egp(-it)}"
                    it > 0 -> "زيادة: ${egp(it)}"
                    else -> "الكاش مطابق"
                }
                Text(text, color = Ink, fontSize = 13.sp)
            }
            close.distanceKm?.let { Text("مسافة الوردية: $it كم", color = Ink, fontSize = 13.sp) }
            if (close.odometerBelowStart) {
                Text("عداد النهاية أقل من عداد البداية.", color = Color(0xFFFFD38A), fontSize = 12.sp)
            }
            StatusLine(close.status)
            val candidate = shiftCloseRecord(startKm, endKm, opening, collected, spent, counted)
            val alreadySaved = candidate != null &&
                records?.lastOrNull()?.copy(savedAtEpochMillis = 0) == candidate
            Button(
                enabled = candidate != null && records != null && !alreadySaved && !saving,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val record = candidate?.copy(savedAtEpochMillis = System.currentTimeMillis())
                        ?: return@Button
                    saving = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                store.append(record)
                                store.load()
                            }
                        }.onSuccess {
                            records = it
                            storeMessage = "تم حفظ الإغلاق على هذا الهاتف."
                        }.onFailure { storeMessage = "فشل حفظ الإغلاق." }
                        saving = false
                    }
                },
            ) { Text(if (alreadySaved) "محفوظ" else "حفظ الإغلاق") }
            if (storeMessage.isNotEmpty()) Text(storeMessage, color = Ink, fontSize = 12.sp)
            Text("استرشادي. يُحفظ الإغلاق على هذا الهاتف فقط.", color = Color(0xFF9CB0BC), fontSize = 11.sp)
        }
    }
}

/** Null until every value is entered and valid. */
private fun shiftCloseRecord(
    startKm: String,
    endKm: String,
    opening: String,
    collected: String,
    spent: String,
    counted: String,
): ShiftCloseRecord? {
    val start = ShiftProtocolInput.odometerKm(startKm) ?: return null
    val end = ShiftProtocolInput.odometerKm(endKm)?.takeIf { it >= start } ?: return null
    return ShiftCloseRecord(
        savedAtEpochMillis = 0,
        startOdometerKm = start,
        endOdometerKm = end,
        openingPiasters = ShiftProtocolInput.piasters(opening) ?: return null,
        cashCollectedPiasters = ShiftProtocolInput.piasters(collected) ?: return null,
        cashSpentPiasters = ShiftProtocolInput.piasters(spent) ?: return null,
        countedPiasters = ShiftProtocolInput.piasters(counted) ?: return null,
    )
}

@Composable
private fun Heading(text: String) = Text(text, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)

@Composable
private fun NumberField(
    label: String,
    value: String,
    parse: (String) -> Long? = ShiftProtocolInput::piasters,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = value.isNotBlank() && parse(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun StatusLine(status: ProtocolStatus) {
    val (text, color) = when (status) {
        ProtocolStatus.OK -> "مكتمل وسليم" to Color(0xFF42E6D0)
        ProtocolStatus.INCOMPLETE -> "غير مكتمل" to Color(0xFF9CB0BC)
        ProtocolStatus.NEEDS_ATTENTION -> "يحتاج انتباهك" to Color(0xFFFFD38A)
    }
    Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
}

private fun label(check: VehicleCheck) = when (check) {
    VehicleCheck.TIRES -> "الإطارات"
    VehicleCheck.ENGINE_OIL -> "زيت المحرك"
    VehicleCheck.COOLANT -> "مياه التبريد"
    VehicleCheck.FUEL -> "الوقود / الغاز"
    VehicleCheck.LIGHTS_AND_BRAKES -> "الأنوار والفرامل"
}

private fun egp(piasters: Long) = String.format(Locale.US, "%.2f ج.م", piasters / 100.0)
