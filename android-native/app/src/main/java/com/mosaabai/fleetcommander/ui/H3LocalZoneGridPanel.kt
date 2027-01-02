package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.driving.H3LocalZoneGridProvider
import com.mosaabai.fleetcommander.driving.H3ZoneEvidencePolicy
import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import java.util.Locale
import kotlin.math.cos

private val GridBackground = FleetDesignTokens.SurfaceRaised
private val GridNeutral = FleetDesignTokens.SurfaceSoft
private val GridPositive = FleetDesignTokens.Success.copy(alpha = 0.28f)
private val GridNegative = FleetDesignTokens.DangerSoft
private val GridCurrent = FleetDesignTokens.Accent
private val GridMuted = FleetDesignTokens.TextMuted

/** A local H3 neighborhood view, not a street map or live-demand heatmap. */
@Composable
fun H3LocalZoneGridPanel(
    currentCellId: String?,
    resolution: Int,
    samples: List<ZoneOperatingSample>,
) {
    val cells = remember(currentCellId, resolution) {
        H3LocalZoneGridProvider.surroundingCells(currentCellId, resolution)
    }
    val evidence = remember(samples) { H3ZoneEvidencePolicy.summarizeByCell(samples) }
    val currentEvidence = currentCellId?.let(evidence::get)
    val evidenceCellCount = cells.count { evidence.containsKey(it.cellId) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = GridBackground),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("الخريطة العصبية المحلية · شبكة H3", color = FleetDesignTokens.TextPrimary, fontSize = 12.sp)
            Text("الخلايا حول آخر موقع GPS مؤكد · الدقة R" + resolution, color = GridMuted, fontSize = 9.sp)

            if (cells.isEmpty()) {
                Text(
                    if (currentCellId.isNullOrBlank()) {
                        "لا توجد خلية GPS موثوقة بعد. فعّل GPS وابدأ تتبع الشيفت لعرض الشبكة."
                    } else {
                        "تعذر توليد شبكة H3 أو أن دقة الخلية لا تطابق الإعداد الحالي."
                    },
                    color = FleetDesignTokens.Warning,
                    fontSize = 10.sp,
                )
            } else {
                Canvas(
                    modifier = Modifier.fillMaxWidth().height(220.dp).semantics {
                        contentDescription = "شبكة خلايا H3 حول موقع GPS الحالي"
                    },
                ) {
                    val all = cells.flatMap { it.boundary }
                    val referenceLatitude = all.map { it.latitude }.average()
                    val longitudeScale = cos(Math.toRadians(referenceLatitude)).coerceIn(0.1, 1.0)
                    val projected = cells.associate { cell ->
                        cell.cellId to cell.boundary.map { point ->
                            Offset(
                                x = (point.longitude * longitudeScale).toFloat(),
                                y = point.latitude.toFloat(),
                            )
                        }
                    }
                    val points = projected.values.flatten()
                    if (points.isNotEmpty()) {
                        val minX = points.minOf { it.x }
                        val maxX = points.maxOf { it.x }
                        val minY = points.minOf { it.y }
                        val maxY = points.maxOf { it.y }
                        val xRange = (maxX - minX).coerceAtLeast(0.000001f)
                        val yRange = (maxY - minY).coerceAtLeast(0.000001f)
                        val availableWidth = (size.width - 28.dp.toPx()).coerceAtLeast(1f)
                        val availableHeight = (size.height - 28.dp.toPx()).coerceAtLeast(1f)
                        val scale = minOf(availableWidth / xRange, availableHeight / yRange)
                        val offsetX = (size.width - xRange * scale) / 2f
                        val offsetY = (size.height - yRange * scale) / 2f

                        cells.forEach { cell ->
                            val raw = projected[cell.cellId].orEmpty()
                            if (raw.size < 5) return@forEach
                            val polygon = Path().apply {
                                raw.forEachIndexed { index, point ->
                                    val x = offsetX + (point.x - minX) * scale
                                    val y = size.height - offsetY - (point.y - minY) * scale
                                    if (index == 0) moveTo(x, y) else lineTo(x, y)
                                }
                                close()
                            }
                            val hourly = evidence[cell.cellId]?.medianNetPerHourEgp
                            val fill = when {
                                cell.isCurrent -> GridCurrent.copy(alpha = 0.28f)
                                hourly == null -> GridNeutral
                                hourly >= 0.0 -> GridPositive
                                else -> GridNegative
                            }
                            drawPath(polygon, fill)
                            drawPath(
                                polygon,
                                if (cell.isCurrent) GridCurrent else FleetDesignTokens.BorderStrong,
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                            val center = Offset(
                                x = (offsetX + (cell.center.longitude * longitudeScale - minX) * scale).toFloat(),
                                y = (size.height - offsetY - (cell.center.latitude - minY) * scale).toFloat(),
                            )
                            drawCircle(
                                if (cell.isCurrent) GridCurrent else FleetDesignTokens.TextMuted,
                                radius = if (cell.isCurrent) 4.dp.toPx() else 2.dp.toPx(),
                                center = center,
                            )
                        }
                    }
                }

                Text(
                    "الشبكة: " + cells.size + " خلية · خلايا مرتبطة بسجل تاريخي: " + evidenceCellCount,
                    color = GridMuted,
                    fontSize = 9.sp,
                )
                Text("الخلية الحالية: " + currentCellId.orEmpty(), color = GridCurrent, fontSize = 9.sp)
                if (currentEvidence != null) {
                    Text(
                        "عدد النوافذ المكتملة: " + currentEvidence.sampleCount +
                            " · وسيط صافي الساعة: " +
                            (currentEvidence.medianNetPerHourEgp?.let { String.format(Locale.US, "%.1f", it) } ?: "—") +
                            " ج.م · وسيط صافي الكيلومتر: " +
                            (currentEvidence.medianNetPerKmEgp?.let { String.format(Locale.US, "%.2f", it) } ?: "—") +
                            " ج.م",
                        color = FleetDesignTokens.TextPrimary,
                        fontSize = 9.sp,
                    )
                } else {
                    Text(
                        "لا توجد نافذة مكتملة مرتبطة بالخلية؛ لا نفترض دخلًا أو طلبًا.",
                        color = GridMuted,
                        fontSize = 9.sp,
                    )
                }
            }

            Text(
                "الفيروزي = موقعك الحالي، الأخضر الداكن = صافي تاريخي موجب، الأحمر الداكن = صافي تاريخي سالب، الرمادي = بلا عينة. ليست خريطة شوارع أو طلب حي.",
                color = GridMuted,
                fontSize = 8.sp,
            )
        }
    }
}
