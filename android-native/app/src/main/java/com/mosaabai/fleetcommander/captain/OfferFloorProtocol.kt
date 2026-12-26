package com.mosaabai.fleetcommander.captain

import com.mosaabai.fleetcommander.economics.RideOfferDecision
import com.mosaabai.fleetcommander.economics.RideOfferEconomicsEngine
import com.mosaabai.fleetcommander.economics.RideOfferEconomicsInput
import kotlin.math.ceil

/** Whole-pound asking prices. Advisory only: the captain submits any bid. */
data class OfferPrices(val floorEgp: Int, val targetEgp: Int, val highEgp: Int)

/** PROPOSED. */
object OfferFloorProtocol {
    private const val MAX_FARE_EGP = 100_000

    /**
     * Smallest whole-pound fare that the existing economics engine accepts.
     * The input fare is ignored. Null means data is missing or invalid: "I don't know".
     */
    fun prices(input: RideOfferEconomicsInput): OfferPrices? {
        fun decide(fare: Int) = RideOfferEconomicsEngine.evaluate(input.copy(fareEgp = fare.toDouble())).decision
        if (decide(MAX_FARE_EGP) != RideOfferDecision.ACCEPT) return null
        var low = 1
        var high = MAX_FARE_EGP
        while (low < high) {
            val mid = (low + high) / 2
            if (decide(mid) == RideOfferDecision.ACCEPT) high = mid else low = mid + 1
        }
        // Integer arithmetic for +10% and +20%, rounded up.
        return OfferPrices(low, ceil(low * 11 / 10.0).toInt(), ceil(low * 12 / 10.0).toInt())
    }
}
