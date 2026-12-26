package com.mosaabai.fleetcommander.captain

/** What followed a past drop-off in a zone: the wait, then the next ride. */
data class DestinationSample(
    val zoneId: String,
    val waitMinutes: Double,
    val nextRideNetEgp: Double,
    val nextRideMinutes: Double,
)

data class DestinationValue(val netPerHourEgp: Double, val sampleCount: Int)

/**
 * PROPOSED. Net per hour of an offer together with the ride that usually follows
 * from its destination. Below [MIN_SAMPLES] the answer is null, not a guess.
 */
object DestinationValueEngine {
    const val MIN_SAMPLES = 5

    fun evaluate(
        offerNetEgp: Double,
        offerMinutes: Double,
        destinationZoneId: String,
        history: List<DestinationSample>,
    ): DestinationValue? {
        require(offerNetEgp.isFinite()) { "Offer net must be finite" }
        require(offerMinutes.isFinite() && offerMinutes > 0) { "Offer minutes must be positive" }
        val samples = history.filter {
            it.zoneId == destinationZoneId &&
                it.waitMinutes.isFinite() && it.waitMinutes >= 0 &&
                it.nextRideNetEgp.isFinite() &&
                it.nextRideMinutes.isFinite() && it.nextRideMinutes > 0
        }
        if (samples.size < MIN_SAMPLES) return null
        val count = samples.size.toDouble()
        val net = offerNetEgp + samples.sumOf { it.nextRideNetEgp } / count
        val minutes = offerMinutes + samples.sumOf { it.waitMinutes + it.nextRideMinutes } / count
        return DestinationValue(net * 60 / minutes, samples.size)
    }
}
