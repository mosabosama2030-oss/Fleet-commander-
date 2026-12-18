package com.mosaabai.fleetcommander.driving

/**
 * Resolves a zone identifier consistently across live GPS guidance and manual
 * operating-window capture.
 *
 * An explicit driver label wins. When it is blank, only a syntactically valid
 * H3 cell from the current telemetry snapshot may be used. No coordinates are
 * reconstructed and no approximate/geographic name is invented.
 */
object ZoneIdentifierPolicy {
    fun resolve(manualZoneId: String?, currentH3CellId: String?): String? {
        val manual = manualZoneId?.trim()?.takeIf { it.isNotEmpty() }
        if (manual != null) return manual

        return currentH3CellId?.takeIf(H3ZoneCellAdapter::isCellAddress)
    }
}
