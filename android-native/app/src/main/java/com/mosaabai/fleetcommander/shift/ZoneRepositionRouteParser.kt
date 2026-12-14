package com.mosaabai.fleetcommander.shift

data class ZoneRepositionRouteParseResult(
    val routes: List<ZoneRepositionRouteInput>,
    val error: String?,
) {
    val isValid: Boolean
        get() = error == null && routes.isNotEmpty()
}

/** Parses driver-confirmed route rows using zoneId|distanceKm|durationMinutes. */
object ZoneRepositionRouteParser {
    const val MAX_DESTINATIONS = 12
    private val zoneIdPattern = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}:_-]{0,63}")

    fun parse(input: String, observedAtEpochMillis: Long): ZoneRepositionRouteParseResult {
        if (observedAtEpochMillis < 0L) return invalid("وقت اعتماد المسارات غير صالح.")
        val rows = input.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        if (rows.isEmpty()) return invalid("أدخل منطقة بديلة واحدة على الأقل.")
        if (rows.size > MAX_DESTINATIONS) return invalid("الحد الأقصى $MAX_DESTINATIONS مناطق في التحديث الواحد.")

        val seen = mutableSetOf<String>()
        val routes = mutableListOf<ZoneRepositionRouteInput>()
        rows.forEachIndexed { index, row ->
            val fields = row.split('|')
            if (fields.size != 3) return invalid("السطر \${index + 1}: استخدم zoneId|distanceKm|durationMinutes.")
            val zoneId = fields[0].trim()
            if (!zoneIdPattern.matches(zoneId)) return invalid("السطر \${index + 1}: رمز المنطقة غير صالح.")
            if (!seen.add(zoneId)) return invalid("السطر \${index + 1}: رمز المنطقة مكرر.")
            val distanceKm = fields[1].trim().toDoubleOrNull()
            val durationMinutes = fields[2].trim().toDoubleOrNull()
            if (distanceKm == null || !distanceKm.isFinite() || distanceKm <= 0.0 || distanceKm > 500.0) {
                return invalid("السطر \${index + 1}: المسافة يجب أن تكون أكبر من صفر وحتى 500 كم.")
            }
            if (durationMinutes == null || !durationMinutes.isFinite() ||
                durationMinutes <= 0.0 || durationMinutes > 720.0
            ) return invalid("السطر \${index + 1}: الزمن يجب أن يكون أكبر من صفر وحتى 720 دقيقة.")
            routes += ZoneRepositionRouteInput(
                zoneId = zoneId,
                travelDistanceKm = distanceKm,
                travelDurationMinutes = durationMinutes,
                observedAtEpochMillis = observedAtEpochMillis,
            )
        }
        return ZoneRepositionRouteParseResult(routes = routes, error = null)
    }

    private fun invalid(message: String) =
        ZoneRepositionRouteParseResult(routes = emptyList(), error = message)
}
