package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.commandcenter.AlgState
import com.mosaabai.fleetcommander.commandcenter.CairoDemandDemo
import com.mosaabai.fleetcommander.commandcenter.CommandCenterAlgorithms
import com.mosaabai.fleetcommander.commandcenter.CommandCenterDemoRides
import com.mosaabai.fleetcommander.commandcenter.CommandCenterTheme
import com.mosaabai.fleetcommander.commandcenter.DayGoalDemo
import com.mosaabai.fleetcommander.commandcenter.DemandFilter
import com.mosaabai.fleetcommander.commandcenter.DemandZone
import com.mosaabai.fleetcommander.commandcenter.DrivingHoursDemo
import com.mosaabai.fleetcommander.commandcenter.NetCalculator
import java.util.Locale

/**
 * غرفة القيادة: the room the captain keeps open while he drives.
 *
 * Layout follows the approved reference. Every reading on it is a demo until a
 * licensed source exists, and each block says «توضيحي» next to itself rather
 * than in a footnote nobody reads.
 */
private data class RoomPalette(
    val canvas: Color,
    val surface: Color,
    val surfaceSoft: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val warning: Color,
    val danger: Color,
    val success: Color,
)

private fun paletteFor(theme: CommandCenterTheme): RoomPalette = when (theme) {
    CommandCenterTheme.DARK -> RoomPalette(
        canvas = Color(0xFF120B1A),
        surface = Color(0xFF1B1024),
        surfaceSoft = Color(0xFF241532),
        border = Color(0xFF3A2450),
        textPrimary = Color(0xFFF6F0FA),
        textMuted = Color(0xFFB9A6C9),
        accent = Color(0xFFFF4D6D),
        warning = Color(0xFFFFB020),
        danger = Color(0xFFFF5C7A),
        success = Color(0xFF43D6A6),
    )
    CommandCenterTheme.LIGHT -> RoomPalette(
        canvas = Color(0xFFF7F2FB),
        surface = Color(0xFFFFFFFF),
        surfaceSoft = Color(0xFFF1E9F8),
        border = Color(0xFFDCCDEA),
        textPrimary = Color(0xFF241A2E),
        textMuted = Color(0xFF6F6280),
        accent = Color(0xFFD62850),
        warning = Color(0xFFB26A00),
        danger = Color(0xFFB3243C),
        success = Color(0xFF1C7A5B),
    )
}

private fun number(value: Double): String = String.format(Locale.US, "%.0f", value)
private fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

@Composable
fun CommandCenterScreen(
    theme: CommandCenterTheme,
    onThemeChange: (CommandCenterTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = paletteFor(theme)
    var filter by remember { mutableStateOf(DemandFilter.ALL) }
    val filtered = CairoDemandDemo.filter(filter)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RoomHeader(palette, theme, onThemeChange)
        DayGoalCard(palette)
        WaveCard(palette, CairoDemandDemo.zones.first())
        FilterRow(palette, filter) { filter = it }
        DemandMapCard(palette, filtered.zones)
        TopDemandCard(palette, filtered.zones, filtered.captionArabic)
        ZoneCards(palette, filtered.zones)
        NetCalculatorCard(palette)
        ExpectedNetCard(palette)
        RecentRidesCard(palette)
        DrivingHoursCard(palette)
        AlgorithmsCard(palette)
    }
}

@Composable
private fun RoomHeader(
    palette: RoomPalette,
    theme: CommandCenterTheme,
    onThemeChange: (CommandCenterTheme) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("غرفة القيادة", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Fleet Commander · الكابتن", color = palette.textMuted, fontSize = 10.sp)
                }
                DemoChip(palette, "عرض توضيحي")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ThemeChip(
                    palette = palette,
                    label = "نهاري",
                    selected = theme == CommandCenterTheme.LIGHT,
                    modifier = Modifier.weight(1f),
                    onClick = { onThemeChange(CommandCenterTheme.LIGHT) },
                )
                ThemeChip(
                    palette = palette,
                    label = "داكن",
                    selected = theme == CommandCenterTheme.DARK,
                    modifier = Modifier.weight(1f),
                    onClick = { onThemeChange(CommandCenterTheme.DARK) },
                )
            }
        }
    }
}

@Composable
private fun ThemeChip(
    palette: RoomPalette,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier
            .background(
                color = if (selected) palette.accent else palette.surfaceSoft,
                shape = RoundedCornerShape(12.dp),
            ),
    ) {
        Text(
            label,
            color = if (selected) Color.White else palette.textMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun DemoChip(palette: RoomPalette, label: String) {
    Box(
        modifier = Modifier
            .background(palette.surfaceSoft, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text("$label · توضيحي", color = palette.warning, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DayGoalCard(palette: RoomPalette) {
    val goal = DayGoalDemo()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("هدف اليوم", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("[مثال] ${number(goal.progress * 100)}%", color = palette.warning, fontSize = 10.sp)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(palette.surfaceSoft, RoundedCornerShape(50)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(goal.progress.toFloat())
                        .height(10.dp)
                        .background(palette.accent, RoundedCornerShape(50)),
                )
            }
            Text(
                "${number(goal.netSoFarEgp)} / ${number(goal.targetEgp)} ج · فاضل ${goal.ridesLeft} رحلة",
                color = palette.textMuted,
                fontSize = 10.sp,
            )
            Text(
                "القيمة مثال لعرض الشكل فقط، وليست من حساب مؤكد.",
                color = palette.textMuted,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun WaveCard(palette: RoomPalette, top: DemandZone) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("الموجة في وسط البلد", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .background(palette.danger, RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text("${oneDecimal(top.surge)}x", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                "${top.name} أعلى طلبًا في العرض (مثال توضيحي)",
                color = palette.textMuted,
                fontSize = 10.sp,
            )
            Button(
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("روح دلوقتي", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FilterRow(palette: RoomPalette, selected: DemandFilter, onSelect: (DemandFilter) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        DemandFilter.entries.forEach { filter ->
            val active = filter == selected
            TextButton(
                onClick = { onSelect(filter) },
                modifier = Modifier
                    .weight(1f)
                    .background(
                        color = if (active) palette.accent else palette.surfaceSoft,
                        shape = RoundedCornerShape(10.dp),
                    ),
            ) {
                Text(
                    filter.labelArabic,
                    color = if (active) Color.White else palette.textMuted,
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun DemandMapCard(palette: RoomPalette, zones: List<DemandZone>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("القاهرة الكبرى — قوة الطلب", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                DemoChip(palette, "")
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .semantics { contentDescription = "خريطة توضيحية لقوة الطلب في مناطق القاهرة الكبرى" },
            ) {
                val w = size.width
                val h = size.height
                // Grid
                var x = 0f
                while (x < w) {
                    drawLine(palette.border.copy(alpha = 0.25f), Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    x += w / 8f
                }
                var y = 0f
                while (y < h) {
                    drawLine(palette.border.copy(alpha = 0.25f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    y += h / 6f
                }
                // Ring road (approximate, dashed)
                drawCircle(
                    color = palette.border,
                    radius = h * 0.42f,
                    center = Offset(w * 0.5f, h * 0.52f),
                    style = Stroke(
                        width = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f),
                    ),
                )
                // The Nile, drawn as a bent line from top to bottom
                val nile = listOf(
                    Offset(w * 0.46f, 0f),
                    Offset(w * 0.42f, h * 0.3f),
                    Offset(w * 0.5f, h * 0.55f),
                    Offset(w * 0.44f, h),
                )
                for (i in 0 until nile.size - 1) {
                    drawLine(palette.success.copy(alpha = 0.55f), nile[i], nile[i + 1], strokeWidth = 4f)
                }
                // Districts as glow points, sized and coloured by surge
                val spots = listOf(
                    Triple(0.62f, 0.30f, 0),
                    Triple(0.80f, 0.22f, 1),
                    Triple(0.78f, 0.48f, 2),
                    Triple(0.30f, 0.40f, 3),
                    Triple(0.40f, 0.62f, 4),
                    Triple(0.66f, 0.72f, 5),
                )
                spots.forEach { (fx, fy, index) ->
                    val zone = zones.getOrNull(index) ?: return@forEach
                    val intensity = ((zone.surge - 1.6) / 1.8).coerceIn(0.15, 1.0).toFloat()
                    val center = Offset(w * fx, h * fy)
                    val core = 6f + 10f * intensity
                    drawCircle(palette.warning.copy(alpha = 0.18f * intensity + 0.08f), radius = core * 3.2f, center = center)
                    drawCircle(palette.accent.copy(alpha = 0.55f), radius = core * 1.6f, center = center)
                    drawCircle(palette.surface, radius = core * 0.55f, center = center)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("طلب منخفض", color = palette.textMuted, fontSize = 9.sp)
                Text("طلب مرتفع", color = palette.warning, fontSize = 9.sp)
            }
            Text(
                "قوة الطلب بالألوان والحجم. الأرقام والمواقع توضيحية؛ لا يوجد مصدر طلب حي مرخص بعد، ولا هي مواقع جغرافية دقيقة.",
                color = palette.textMuted,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun TopDemandCard(palette: RoomPalette, zones: List<DemandZone>, caption: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("الأكثر طلبًا الآن", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(caption, color = palette.textMuted, fontSize = 9.sp)
            zones.forEach { zone ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(zone.name, color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${oneDecimal(zone.surge)}x",
                            color = palette.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .background(palette.surfaceSoft, RoundedCornerShape(50)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((zone.demandPercent / 100f).coerceIn(0.05f, 1f))
                                .height(7.dp)
                                .background(
                                    if (zone.surge >= 2.5) palette.accent else palette.warning,
                                    RoundedCornerShape(50),
                                ),
                        )
                    }
                }
            }
            Text(
                "الأرقام والتوزيع توضيحيان، وليست مواقع جغرافية حية.",
                color = palette.textMuted,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun ZoneCards(palette: RoomPalette, zones: List<DemandZone>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        zones.forEach { zone ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = palette.surfaceSoft),
                border = BorderStroke(1.dp, palette.border),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(zone.name, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "${zone.cars} عربيات · ${zone.demandPercent}% · ${zone.lean.name.lowercase().replaceFirstChar { it.uppercase() }}",
                            color = palette.textMuted,
                            fontSize = 9.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .background(palette.accent, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            "${oneDecimal(zone.surge)}x",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NetCalculatorCard(palette: RoomPalette) {
    var distance by remember { mutableStateOf(NetCalculator.DEFAULT_DISTANCE_KM) }
    var surge by remember { mutableStateOf(NetCalculator.DEFAULT_SURGE) }
    val breakdown = NetCalculator.breakdown(distanceKm = distance, surge = surge)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("حاسبة الصافي", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                DemoChip(palette, "مثال")
            }
            StepperRow(
                palette = palette,
                label = "المسافة",
                value = "${number(distance)} كم",
                decrement = { distance = (distance - 1.0).coerceAtLeast(1.0) },
                increment = { distance = (distance + 1.0).coerceAtMost(120.0) },
            )
            StepperRow(
                palette = palette,
                label = "الـ Surge",
                value = "${oneDecimal(surge)}x",
                decrement = { surge = (surge - 0.1).coerceAtLeast(1.0) },
                increment = { surge = (surge + 0.1).coerceAtMost(5.0) },
            )
            Text(
                "الأجرة ${number(breakdown.effectiveFareEgp)} ج · بنزين ${number(breakdown.fuelEgp)} ج · عمولة ${number(breakdown.commissionEgp)} ج",
                color = palette.textMuted,
                fontSize = 10.sp,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surfaceSoft, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("الصافي", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${number(breakdown.netEgp)} ج",
                        color = if (breakdown.netEgp >= 0) palette.success else palette.danger,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                "قيم تجريبية قابلة للتعديل. قواعد الدخل والعمولة والبنزين لم تُعتمد بعد، فلا تُعد هذه الأرقام حسابًا مؤكدًا.",
                color = palette.textMuted,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun StepperRow(
    palette: RoomPalette,
    label: String,
    value: String,
    decrement: () -> Unit,
    increment: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = palette.textMuted, fontSize = 10.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = decrement) { Text("−", color = palette.accent, fontSize = 14.sp) }
            Text(value, color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = increment) { Text("+", color = palette.accent, fontSize = 14.sp) }
        }
    }
}

@Composable
private fun ExpectedNetCard(palette: RoomPalette) {
    val goal = DayGoalDemo()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surfaceSoft),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("الصافي المتوقع", color = palette.textMuted, fontSize = 10.sp)
            Text(
                "${number(goal.netSoFarEgp)} ج",
                color = palette.textPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "إجمالي 521 ج · بنزين 243 ج — مثال توضيحي، مش من حساب حقيقي.",
                color = palette.textMuted,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun RecentRidesCard(palette: RoomPalette) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("آخر ٣ رحلات", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                DemoChip(palette, "أمثلة")
            }
            CommandCenterDemoRides.rides.forEach { ride ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "${ride.provider} · ${ride.area}",
                        color = palette.textPrimary,
                        fontSize = 10.sp,
                    )
                    Text(
                        "${number(ride.grossEgp)} ج · صافي ≈ ${number(ride.netEgp)} ج",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                    )
                }
            }
            Text(
                "الرحلات تُسجَّل يدويًا بعد التوقف في مكان آمن، ولا يُعلن الحفظ قبل تأكيده.",
                color = palette.textMuted,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun DrivingHoursCard(palette: RoomPalette) {
    val hours = DrivingHoursDemo()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("ساعات القيادة اليوم", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("${oneDecimal(hours.hoursToday)} س", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(palette.surfaceSoft, RoundedCornerShape(50)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((hours.hoursToday / 12.0).toFloat().coerceIn(0.05f, 1f))
                        .height(8.dp)
                        .background(palette.warning, RoundedCornerShape(50)),
                )
            }
            Text(hours.breakReminderArabic, color = palette.textMuted, fontSize = 10.sp)
            Text(
                "التذكير داخل التطبيق فقط، والقيمة توضيحية لحد ما الشيفت يتفتح.",
                color = palette.textMuted,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun AlgorithmsCard(palette: RoomPalette) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("قدرات الذكاء وحالتها", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(
                "كل خوارزمية بتقول حالتها بصراحة: شغالة بقواعد حتمية، أو مستنية بيانات، أو مقفولة لحد ما قواعد المال تتعتمد.",
                color = palette.textMuted,
                fontSize = 9.sp,
            )
            CommandCenterAlgorithms.rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.titleArabic, color = palette.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                        Text("${row.id} · ${row.descriptionArabic}", color = palette.textMuted, fontSize = 8.sp)
                    }
                    StateChip(palette, row.state)
                }
            }
        }
    }
}

@Composable
private fun StateChip(palette: RoomPalette, state: AlgState) {
    val color = when (state) {
        AlgState.DETERMINISTIC -> palette.success
        AlgState.LOCKED_MONEY_RULES, AlgState.NO_SOURCE -> palette.danger
        AlgState.DRAFT_NO_PROFIT, AlgState.PROPOSED -> palette.warning
        else -> palette.textMuted
    }
    Box(
        modifier = Modifier
            .background(palette.surfaceSoft, RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(state.labelArabic, color = color, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}
