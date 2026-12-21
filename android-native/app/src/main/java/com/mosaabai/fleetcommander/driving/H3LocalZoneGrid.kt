package com.mosaabai.fleetcommander.driving

import com.uber.h3core.H3Core
import com.mosaabai.fleetcommander.operations.ZoneOperatingSample

data class H3GridCoordinate(val latitude: Double, val longitude: Double)
data class H3GridCell(
    val cellId: String,
    val center: H3GridCoordinate,
    val boundary: List<H3GridCoordinate>,
    val isCurrent: Boolean,
)

/** Local H3 geometry only. No roads, traffic, or live-demand claims. */
object H3LocalZoneGridProvider {
    private const val MAX_RING_COUNT = 2
    private const val MAX_CELL_COUNT = 19
    private val core: H3Core? by lazy { runCatching { H3Core.newInstance() }.getOrNull() }

    fun surroundingCells(
        currentCellId: String?,
        resolution: Int,
        rings: Int = MAX_RING_COUNT,
    ): List<H3GridCell> {
        val address = currentCellId?.takeIf(H3ZoneCellAdapter::isCellAddress) ?: return emptyList()
        if (resolution !in H3ZoneCellAdapter.MIN_RESOLUTION..H3ZoneCellAdapter.MAX_RESOLUTION) return emptyList()
        if (rings !in 0..MAX_RING_COUNT) return emptyList()
        val engine = core ?: return emptyList()
        if (runCatching { engine.getResolution(address) }.getOrNull() != resolution) return emptyList()

        return runCatching { engine.gridDisk(address, rings) }.getOrNull().orEmpty()
            .take(MAX_CELL_COUNT)
            .mapNotNull { cellAddress ->
                runCatching {
                    val boundary = engine.cellToBoundary(cellAddress).map { H3GridCoordinate(it.lat, it.lng) }
                    if (boundary.size !in 5..10) return@runCatching null
                    val center = engine.cellToLatLng(cellAddress)
                    H3GridCell(
                        cellId = cellAddress,
                        center = H3GridCoordinate(center.lat, center.lng),
                        boundary = boundary,
                        isCurrent = cellAddress == address,
                    )
                }.getOrNull()
            }
            .sortedByDescending { it.isCurrent }
    }
}

data class H3ZoneEvidenceSummary(
    val sampleCount: Int,
    val medianNetPerHourEgp: Double?,
    val medianNetPerKmEgp: Double?,
)

/** Aggregates only completed operating windows explicitly keyed to an H3-shaped cell ID. */
object H3ZoneEvidencePolicy {
    fun summarizeByCell(samples: List<ZoneOperatingSample>): Map<String, H3ZoneEvidenceSummary> =
        samples.asSequence()
            .filter { H3ZoneCellAdapter.isCellAddress(it.zoneId) }
            .groupBy { it.zoneId }
            .mapValues { (_, rows) ->
                val perHour = rows.mapNotNull {
                    if (it.operatingMinutes <= 0.0 || !it.operatingMinutes.isFinite()) null
                    else (it.actualNetEgp / (it.operatingMinutes / 60.0)).takeIf(Double::isFinite)
                }
                val perKm = rows.mapNotNull {
                    if (it.operatingKilometers <= 0.0 || !it.operatingKilometers.isFinite()) null
                    else (it.actualNetEgp / it.operatingKilometers).takeIf(Double::isFinite)
                }
                H3ZoneEvidenceSummary(rows.size, median(perHour), median(perKm))
            }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else (sorted[middle - 1] / 2.0 + sorted[middle] / 2.0).takeIf(Double::isFinite)
    }
}
