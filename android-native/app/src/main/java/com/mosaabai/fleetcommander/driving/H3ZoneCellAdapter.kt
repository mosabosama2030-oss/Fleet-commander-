package com.mosaabai.fleetcommander.driving

import com.uber.h3core.H3Core

/**
 * Converts a fresh in-memory GPS point to a coarse H3 cell.
 * Raw coordinates are never returned, stored, or logged by this adapter.
 */
object H3ZoneCellAdapter {
    const val DEFAULT_RESOLUTION = 8
    const val MIN_RESOLUTION = 7
    const val MAX_RESOLUTION = 9

    private val core: H3Core? by lazy {
        runCatching { H3Core.newInstance() }.getOrNull()
    }

    fun cellAddress(latitude: Double, longitude: Double, resolution: Int): String? =
        cellAddress(latitude, longitude, resolution) { lat, lon, res ->
            core?.latLngToCellAddress(lat, lon, res)
        }

    /** Pure validation seam so host-side unit tests do not load Android-only native binaries. */
    internal fun cellAddress(
        latitude: Double,
        longitude: Double,
        resolution: Int,
        indexer: (Double, Double, Int) -> String?,
    ): String? {
        if (!latitude.isFinite() || latitude !in -90.0..90.0 ||
            !longitude.isFinite() || longitude !in -180.0..180.0 ||
            resolution !in MIN_RESOLUTION..MAX_RESOLUTION
        ) return null

        val address = runCatching { indexer(latitude, longitude, resolution) }.getOrNull() ?: return null
        return address.takeIf { H3_CELL_ADDRESS.matches(it) }
    }

    fun isCellAddress(value: String?): Boolean =
        value != null && H3_CELL_ADDRESS.matches(value)

    private val H3_CELL_ADDRESS = Regex("[0-9a-f]{15}")
}
