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
        val fare = event.fareAmount?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val distance = event.distanceKm?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        if (event.distanceMeaning == RideDistanceMeaning.UNKNOWN) return null
        val pickup = normalizeRoute(event.pickup) ?: return null
        val destination = normalizeRoute(event.destination) ?: return null
        val currency = event.currency?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return Signature(
            provider = event.provider,
            fareMinorUnits = kotlin.math.round(fare * 100.0).toLong(),
            currency = currency,
            distanceMeters = kotlin.math.round(distance * 1_000.0).toLong(),
            distanceMeaning = event.distanceMeaning,
            pickup = pickup,
            destination = destination,
        )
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
