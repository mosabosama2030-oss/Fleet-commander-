package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.calibration.OfferCalibrationState
import com.mosaabai.fleetcommander.calibration.OfferCalibrationStore
import com.mosaabai.fleetcommander.calibration.OfferCalibrationViewModel
import com.mosaabai.fleetcommander.calibration.OfferField
import com.mosaabai.fleetcommander.calibration.OfferFieldKind
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import com.mosaabai.fleetcommander.shift.VerdictAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shows the driver every value the app took off the offer card, next to the
 * verdict it produced, and lets him fix any of them. A fix is stored as a
 * reference sample so a later parser change is judged against what he saw.
 *
 * Nothing here changes the parser or the verdict engine: a correction is a copy
 * of the parsed offer with that field replaced, and the verdict is recalculated
 * with the same engine the overlay uses.
 */
@Composable
fun OfferCalibrationScreen(verdictContext: LiveVerdictContext? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { OfferCalibrationStore(context.applicationContext) }
    val inbox = remember(context) { RideOfferInboxStore(context.applicationContext) }
    val uiState = remember { mutableStateOf(OfferCalibrationState()) }
    val viewModel = remember(store, verdictContext) {
        OfferCalibrationViewModel(store, { verdictContext }, System::currentTimeMillis) { next ->
            uiState.value = next
        }
    }
    LaunchedEffect(store, verdictContext) {
        withContext(Dispatchers.IO) {
            viewModel.refresh()
            runCatching { inbox.load() }
                .getOrNull()
                ?.maxByOrNull { it.receivedAtEpochMillis }
                ?.let(viewModel::onOffer)
        }
        RideOfferEventBus.events.collect { offer -> viewModel.onOffer(offer) }
    }

    val state = uiState.value

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "معايرة قراءة العرض",
                color = Color(0xFFEAF4F7),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
            Text(
                "دي القيم اللي التطبيق قارئها من الكارت. صحّح أي حقل غلط والحكم بيتحسب تاني، والتصحيح بيتخزن عينة مرجعية.",
                color = Color(0xFFB7C8D1),
                fontSize = 10.sp,
                lineHeight = 15.sp,
            )

            if (state.snapshot == null) {
                Text(
                    "مفيش عرض متقرأ لحد الآن. شغّل تطبيق السواقة واستنى عرض يجي.",
                    color = Color(0xFFFFD38A),
                    fontSize = 10.sp,
                )
            } else {
                OfferCalibrationBody(
                    state = state,
                    onEdit = { field, text -> viewModel.edit(field, text) },
                    onClear = { field -> viewModel.clear(field) },
                    onSave = { viewModel.save() },
                    onClearAll = { viewModel.clearAll() },
                    onRefresh = {
                        scope.launch { withContext(Dispatchers.IO) { viewModel.refresh() } }
                    },
                )
            }
        }
    }
}

/**
 * The offer as it was read, field by field, with the verdict above it. Kept in
 * its own composable so the empty state stays a single line.
 */
@Composable
private fun OfferCalibrationBody(
    state: OfferCalibrationState,
    onEdit: (OfferField, String) -> Unit,
    onClear: (OfferField) -> Unit,
    onSave: () -> Unit,
    onClearAll: () -> Unit,
    onRefresh: () -> Unit,
) {
    var editing by remember { mutableStateOf<OfferField?>(null) }
    var draft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VerdictStrip(state)

        OfferField.entries.forEach { field ->
            val problem = state.problemFor(field)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        buildString {
                            append(field.arabicLabel)
                            field.unitArabic?.let { append(" (").append(it).append(")") }
                        },
                        color = Color(0xFFB7C8D1),
                        fontSize = 10.sp,
                    )
                    Text(
                        state.valueText(field),
                        color = if (state.isCorrected(field)) Color(0xFF8FE6C0) else Color(0xFFEAF4F7),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            editing = if (editing == field) null else field
                            draft = state.valueText(field)
                        },
                    ) {
                        Text(if (editing == field) "إلغاء" else "صحّح", fontSize = 10.sp)
                    }
                    if (state.isCorrected(field)) {
                        TextButton(onClick = { onClear(field) }) {
                            Text("رجّع القراءة", fontSize = 10.sp)
                        }
                    }
                }
                if (editing == field) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = {
                            Text(
                                if (field.kind == OfferFieldKind.AMOUNT_LIST) {
                                    "أرقام مفصولة بفاصلة"
                                } else {
                                    "القيمة الصح"
                                },
                                fontSize = 10.sp,
                            )
                        },
                    )
                    Button(
                        onClick = {
                            onEdit(field, draft)
                            editing = null
                        },
                    ) {
                        Text("ثبّت التصحيح", fontSize = 10.sp)
                    }
                }
                if (problem != null) {
                    Text(problem, color = Color(0xFFFF9A9A), fontSize = 10.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onSave,
                enabled = state.canSave,
                modifier = Modifier.weight(1f),
            ) {
                Text("خزّن العينة", fontSize = 10.sp)
            }
            TextButton(onClick = onClearAll, enabled = state.hasCorrections) {
                Text("امسح التصحيحات", fontSize = 10.sp)
            }
        }

        state.messageArabic?.let { message ->
            Text(message, color = Color(0xFF8FE6C0), fontSize = 10.sp, lineHeight = 15.sp)
        }
        Text(
            "عينات مرجعية متخزنة: ${state.savedCount}",
            color = Color(0xFFB7C8D1),
            fontSize = 10.sp,
        )
        TextButton(onClick = onRefresh) {
            Text("حدّث", fontSize = 10.sp)
        }
    }
}

@Composable
private fun VerdictStrip(state: OfferCalibrationState) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            "الحكم على القراءة الأصلية: ${state.verdictBefore}",
            color = Color(0xFFB7C8D1),
            fontSize = 10.sp,
        )
        Text(
            "الحكم بعد التصحيح: ${state.verdictAfter}",
            color = accentColor(state.accentAfter),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
        state.reasonAfter?.let { reason ->
            Text(reason, color = Color(0xFFB7C8D1), fontSize = 10.sp, lineHeight = 15.sp)
        }
    }
}

private fun accentColor(accent: VerdictAccent?): Color = when (accent) {
    VerdictAccent.GREEN -> Color(0xFF8FE6C0)
    VerdictAccent.AMBER -> Color(0xFFFFD38A)
    VerdictAccent.RED -> Color(0xFFFF9A9A)
    VerdictAccent.GREY, null -> Color(0xFFEAF4F7)
}
