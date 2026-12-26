package com.mosaabai.fleetcommander.captain

import com.mosaabai.fleetcommander.core.ShiftSession
import com.mosaabai.fleetcommander.economics.RideOfferDecision
import com.mosaabai.fleetcommander.economics.RideOfferEconomicsEngine
import com.mosaabai.fleetcommander.economics.RideOfferEconomicsInput
import com.mosaabai.fleetcommander.economics.RideOfferFareBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptainLogicTest {
    private val offer = RideOfferEconomicsInput(
        fareEgp = null,
        fareBasis = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE,
        pickupDistanceKm = 2.0,
        tripDistanceKm = 10.0,
        estimatedMinutes = 35.0,
        fuelConsumptionLitersPer100Km = 10.0,
        fuelPriceEgpPerLiter = 20.0,
        platformFeePercent = 10.0,
        maintenanceCostEgpPerKm = 1.0,
        otherCostsEgp = 0.0,
        minimumNetPerHourEgp = 80.0,
        minimumNetPerKmEgp = 3.0,
        emptyReturnDistanceKm = 0.0,
    )

    @Test fun floorIsTheFirstAcceptedFare() {
        val prices = OfferFloorProtocol.prices(offer)!!
        fun decide(fare: Int) = RideOfferEconomicsEngine.evaluate(offer.copy(fareEgp = fare.toDouble())).decision
        assertEquals(RideOfferDecision.ACCEPT, decide(prices.floorEgp))
        assertNotEquals(RideOfferDecision.ACCEPT, decide(prices.floorEgp - 1))
        // costs 36 + hourly target 46.67 = 82.67 payout; / 0.9 = 91.85
        assertEquals(92, prices.floorEgp)
        assertEquals(102, prices.targetEgp)
        assertEquals(111, prices.highEgp)
    }

    @Test fun missingDataGivesNoPrice() {
        assertNull(OfferFloorProtocol.prices(offer.copy(tripDistanceKm = null)))
        assertNull(OfferFloorProtocol.prices(offer.copy(emptyReturnDistanceKm = null)))
        assertNull(OfferFloorProtocol.prices(offer.copy(minimumNetPerHourEgp = null)))
    }

    private val minute = 60_000L
    private val limits = FatigueLimits(continuousMinutes = 180, totalActiveMinutes = 600)
    private fun session(pause: Long = 0, pausedAt: Long? = null, last: Long = 0, end: Long? = null) =
        ShiftSession("00000000-0000-0000-0000-000000000001", 0, end, pause, pausedAt, last)
    private fun advise(s: ShiftSession, at: Long) = FatigueProtocol.advise(s, limits, at * minute)

    @Test fun fatigue() {
        assertEquals(FatigueAdvice.OK, advise(session(), 179))
        assertEquals(FatigueAdvice.TAKE_BREAK, advise(session(), 180))
        // resumed at 200 after a 20 minute break
        assertEquals(FatigueAdvice.OK, advise(session(pause = 20 * minute, last = 200 * minute), 300))
        assertEquals(FatigueAdvice.END_SHIFT, advise(session(pause = 20 * minute, last = 500 * minute), 620))
        assertEquals(FatigueAdvice.OK, advise(session(pausedAt = 200 * minute, last = 200 * minute), 900))
        assertEquals(FatigueAdvice.OK, advise(session(last = 700 * minute, end = 700 * minute), 900))
    }

    private val samples = List(5) { DestinationSample("busy", 5.0, 60.0, 20.0) }

    @Test fun destinationValue() {
        val value = DestinationValueEngine.evaluate(90.0, 35.0, "busy", samples)!!
        assertEquals(150.0 * 60 / 60, value.netPerHourEgp, 1e-9)
        assertEquals(5, value.sampleCount)
    }

    @Test fun tooFewSamplesIsUnknown() {
        assertNull(DestinationValueEngine.evaluate(90.0, 35.0, "busy", samples.drop(1)))
        assertNull(DestinationValueEngine.evaluate(90.0, 35.0, "quiet", samples))
        assertNull(DestinationValueEngine.evaluate(90.0, 35.0, "busy", samples.drop(1) + samples[0].copy(waitMinutes = -1.0)))
    }
}
