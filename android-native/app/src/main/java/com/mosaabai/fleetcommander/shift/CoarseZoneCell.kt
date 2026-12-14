package com.mosaabai.fleetcommander.shift

import kotlin.math.floor

/**
 * Coarse privacy-oriented rectangular grid key, not H3.
 * 0.01 degrees is roughly 1.1 km north/south; east-west width varies by latitude.
 * Persist only the key, never the input coordinates.
 */
object CoarseZoneCell {
    const val CELL_SIZE_DEGREES = 0.01

    fun fromCoordinates(latitude: Double, longitude: Double): String {
        require(latitude.isFinite() && latitude in -90.0..90.0) { "Latitude is outside the valid range" }
        require(longitude.isFinite() && longitude in -180.0..180.0) { "Longitude is outside the valid range" }
        val latitudeCell = floor((latitude + 90.0) / CELL_SIZE_DEGREES).toLong()
        val longitudeCell = floor((longitude + 180.0) / CELL_SIZE_DEGREES).toLong()
        return "grid01:v1:$latitudeCell:$longitudeCell"
    }
}
