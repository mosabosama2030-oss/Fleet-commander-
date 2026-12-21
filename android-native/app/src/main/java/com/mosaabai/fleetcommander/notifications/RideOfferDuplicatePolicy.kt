package com.mosaabai.fleetcommander.notifications

import java.util.Locale

/** Cross-source duplicate guard. Partial offers are retained rather than guessed as equal. */
object RideOfferDuplicatePolicy {
    const val DEFAULT_WINDOW_MILLIS = 8_000L

    fun isDuplicate(candidate: RideOfferEvent, recentEvents: List<RideOfferEvent>, windowMillis: Long = DEFAULT_WINDOW_MILLIS): Boolean {
        require(windowMillis >= 0L) { "windowMillis cannot be negative" }
        val candidateSignature = signature(candidate) ?: return false
        if (candidate.receivedAtEpochMillis < 0L) return false
        return recentEvents.any { previous ->
            if (previous.provider != candidate.provider || previous.receivedAtEpochMillis < 0L) return@any false
            val age = candidate.receivedAtEpochMillis - previous.receivedAtEpochMillis
            age in 0L..windowMillis && signature(previous) == candidateSignature
        }
    }

    private fun signature(event: RideOfferEvent): Signature? {
        val fare = event.fareAmount ?: return null
        val distance = event.distanceKm ?: return null
        val fareMinorUnits = scaledPositiveLong(fare, 100.0) ?: return null
        val distanceMeters = scaledPositiveLong(distance, 1_000.0) ?: return null
        if (event.distanceMeaning == RideDistanceMeaning.UNKNOWN) return null
        val pickup = normalizeRoute(event.pickup) ?: return null
        val destination = normalizeRoute(event.destination) ?: return null
        val currency = event.currency?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return Signature(
            provider = event.provider,
            fareMinorUnits = fareMinorUnits,
            currency = currency,
            distanceMeters = distanceMeters,
            distanceMeaning = event.distanceMeaning,
            pickup = pickup,
            destination = destination,
        )
    }

    private fun scaledPositiveLong(value: Double, multiplier: Double): Long? {
        if (!value.isFinite() || value <= 0.0) return null
        val scaled = value * multiplier
        if (!scaled.isFinite()) return null
        val rounded = kotlin.math.round(scaled)
        // Double cannot represent Long.MAX_VALUE exactly; reject the upper edge rather than
        // allowing saturation to collapse unrelated extreme values into the same signature.
        if (rounded < 1.0 || rounded >= Long.MAX_VALUE.toDouble()) return null
        return rounded.toLong()
    }

    private fun normalizeRoute(value: String?): String? =
        value?.trim()?.replace(Regex("""\s+"""), " ")?.lowercase(Locale.ROOT)?.takeIf { it.length >= 2 }

    private data class Signature(
        val provider: RideProvider,
        val fareMinorUnits: Long,
        val currency: String,
        val distanceMeters: Long,
        val distanceMeaning: RideDistanceMeaning,
        val pickup: String,
        val destination: String,
    )
}
