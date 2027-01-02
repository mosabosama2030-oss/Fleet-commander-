package com.mosaabai.fleetcommander.offers.corpus

import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParser
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import com.mosaabai.fleetcommander.shift.CommissionSource
import com.mosaabai.fleetcommander.shift.LiveOfferVerdict
import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The single-behaviour checks behind the corpus: each one pins a rule that a
 * real screen got wrong or nearly got wrong, so a regression names the rule
 * instead of only a fixture.
 */
class OfferScreenEdgeCaseTest {

    private val context = OfferFixtureContext.standard

    private fun parse(fixture: OfferScreenFixture): List<RideOfferEvent> = RideOfferParser.parseAll(
        provider = fixture.provider,
        title = null,
        body = fixture.text,
        receivedAtEpochMillis = 1_767_312_000_000L,
        stableId = fixture.id,
        screenContext = true,
    )

    private fun verdict(fixtureId: String, index: Int = 0): LiveOfferVerdict {
        val fixture = OfferScreenFixtureCatalog.byId(fixtureId)
        val offer = parse(fixture)[index]
        return LiveOfferVerdictEngine.evaluate(offer, context)
    }

    @Test
    fun arabicDecimalSeparatorReadsLikeTheAsciiTwin() {
        val ascii = parse(OfferScreenFixtureCatalog.byId("wasalny-single-76.20")).single()
        val arabic = parse(OfferScreenFixtureCatalog.byId("edge-arabic-decimal-76.20")).single()

        assertEquals(ascii.fareAmount!!, arabic.fareAmount!!, 0.001)
        assertEquals(76.20, arabic.fareAmount!!, 0.001)
        assertEquals(ascii.commissionPercentOnScreen!!, arabic.commissionPercentOnScreen!!, 0.001)
        assertEquals(ascii.pickupDistanceKm!!, arabic.pickupDistanceKm!!, 0.001)
        assertEquals(ascii.tripDistanceKm!!, arabic.tripDistanceKm!!, 0.001)
        assertEquals(ascii.tripDurationMinutes!!, arabic.tripDurationMinutes!!, 0.001)

        val asciiVerdict = LiveOfferVerdictEngine.evaluate(ascii, context)
        val arabicVerdict = LiveOfferVerdictEngine.evaluate(arabic, context)
        assertEquals(asciiVerdict.action, arabicVerdict.action)
        assertEquals(asciiVerdict.netEgp!!, arabicVerdict.netEgp!!, 0.001)
        assertEquals(asciiVerdict.netPerHourEgp!!, arabicVerdict.netPerHourEgp!!, 0.001)
    }

    @Test
    fun arabicThousandsSeparatorIsNeverTheFare() {
        val offer = parse(OfferScreenFixtureCatalog.byId("edge-rating-and-balance-noise-64.75")).single()

        assertEquals("the fare on the card", 64.75, offer.fareAmount!!, 0.001)
        assertNotEquals("the wallet balance is not the fare", 1_234.50, offer.fareAmount!!, 0.001)
        assertNotEquals("the promo discount is not the fare", 50.0, offer.fareAmount!!, 0.001)

        // A single comma with three digits behind it groups thousands, not decimals.
        assertEquals(1_234.50, RideOfferParser.parseAmount("1,234.50")!!, 0.001)
        assertEquals(1_800.0, RideOfferParser.parseAmount("1,800")!!, 0.001)
        assertEquals(100.16, RideOfferParser.parseAmount("100,16")!!, 0.001)
    }

    @Test
    fun riderRatingIsNotAFareOrADistance() {
        val offer = parse(OfferScreenFixtureCatalog.byId("edge-rating-and-balance-noise-64.75")).single()

        assertEquals(64.75, offer.fareAmount!!, 0.001)
        assertEquals(1.2, offer.pickupDistanceKm!!, 0.001)
        assertEquals(6.3, offer.tripDistanceKm!!, 0.001)
        assertNotEquals("the 4.91 rating must not become the fare", 4.91, offer.fareAmount!!, 0.001)
        assertNotEquals("the rating must not become a leg", 4.91, offer.tripDistanceKm!!, 0.001)
    }

    @Test
    fun pickupPrintedInMetersBecomesKilometers() {
        val meters = parse(OfferScreenFixtureCatalog.byId("edge-pickup-meters-45.00")).single()
        assertEquals("950 m", 0.95, meters.pickupDistanceKm!!, 0.001)
        assertEquals(2.4, meters.tripDistanceKm!!, 0.001)

        val real = parse(OfferScreenFixtureCatalog.byId("wasalny-single-76.20")).single()
        assertEquals("240 m on the driver's own screen", 0.24, real.pickupDistanceKm!!, 0.001)
        assertEquals("4.6 km trip", 4.6, real.tripDistanceKm!!, 0.001)

        // The metre reading is what keeps the fuel bill honest: 950 m costs 1.43 EGP, not 1,425.
        val verdict = LiveOfferVerdictEngine.evaluate(meters, context)
        assertEquals(36.38, verdict.netEgp!!, 0.01)
    }

    @Test
    fun missingCommissionFallsBackToThePublishedRateAndSaysSo() {
        val listCards = parse(OfferScreenFixtureCatalog.byId("wasalny-list-flex-201.80-72.10"))
        assertNull("the list cards print no commission", listCards[0].commissionPercentOnScreen)

        for (fixtureId in listOf("wasalny-list-flex-201.80-72.10", "wasalny-list-157.70-70.50", "edge-didi-no-badge-58.40")) {
            val offer = parse(OfferScreenFixtureCatalog.byId(fixtureId)).first()
            val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
            assertEquals("$fixtureId commission source", CommissionSource.PLATFORM_RATE, verdict.commissionSource)
            assertEquals("$fixtureId commission used", 8.0, verdict.commissionPercentUsed!!, 0.001)
            assertTrue(
                "$fixtureId must tell the driver the rate was assumed: ${verdict.reasonArabic}",
                verdict.reasonArabic.contains("سعر منصة"),
            )
        }
    }

    @Test
    fun uberFareIsTakenAsThePayoutAndNoCommissionIsCharged() {
        val offer = parse(OfferScreenFixtureCatalog.byId("uber-saver-100.16")).single()
        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)

        assertEquals(CommissionSource.NOT_APPLICABLE, verdict.commissionSource)
        assertEquals("fare minus fuel only", 100.16 - 13.0 * OfferFixtureContext.FUEL_EGP_PER_KM, verdict.netEgp!!, 0.01)
        assertTrue(verdict.reasonArabic.isNotBlank())
    }

    @Test
    fun biddingCardSuggestsTheLowestBidThatClearsBothMetrics() {
        val offer = parse(OfferScreenFixtureCatalog.byId("wasalny-list-flex-201.80-72.10")).first()
        assertEquals("bid chips are not the fare", 201.80, offer.fareAmount!!, 0.001)
        assertEquals(listOf(217.0, 225.0, 239.0), offer.bidOptionsEgp)

        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        assertEquals(239.0, verdict.suggestedBidEgp!!, 0.001)
        assertTrue("217 and 225 stay under the 5 EGP/km floor", verdict.suggestedBidEgp!! > 225.0)
    }

    @Test
    fun biddingCardSuggestsNothingWhenNoBidClearsTheKilometerFloor() {
        val offer = parse(OfferScreenFixtureCatalog.byId("edge-flex-bids-miss-km-target-250.00")).single()
        assertEquals(listOf(260.0, 275.0, 290.0), offer.bidOptionsEgp)

        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        assertNull("no chip on the card clears 5 EGP/km", verdict.suggestedBidEgp)
        assertEquals(LiveVerdictAction.WAIT, verdict.action)
    }

    @Test
    fun theSameOfferFlipsWhenTheKilometerBudgetIsNearlySpent() {
        val offer = parse(OfferScreenFixtureCatalog.byId("wasalny-list-157.70-70.50")).first()

        val atShiftStart = LiveOfferVerdictEngine.evaluate(offer, context)
        assertEquals(LiveVerdictAction.ACCEPT, atShiftStart.action)

        val nearlySpent = LiveOfferVerdictEngine.evaluate(
            offer,
            context.copy(remainingShiftMinutes = 180.0, remainingShiftKilometers = 20.0),
        )
        assertEquals(LiveVerdictAction.WAIT, nearlySpent.action)
        assertTrue("20 km of a 20 km budget", nearlySpent.kilometerVeto)
        assertEquals(100.0, nearlySpent.distanceSharePercent!!, 0.01)
        assertTrue(nearlySpent.timeSharePercent!! < 25.0)
    }

    @Test
    fun anOfferThatPaysLessThanItsFuelIsSkipped() {
        val offer = parse(OfferScreenFixtureCatalog.byId("edge-negative-net-18.00")).single()
        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)

        assertEquals(LiveVerdictAction.SKIP, verdict.action)
        assertEquals("سيب", verdict.headlineArabic)
        assertEquals(-3.00, verdict.netEgp!!, 0.01)
        assertTrue(verdict.netPerHourEgp!! < 0.0)
        assertTrue(verdict.reasonArabic.contains("مش موجب"))
    }

    @Test
    fun displayedAmountsAreRejectedWhenTheyAreNotMoney() {
        assertNull(RideOfferParser.parseAmount("0.00"))
        assertNull(RideOfferParser.parseAmount(""))
        assertNull(RideOfferParser.parseAmount("abc"))
        assertNull(RideOfferParser.parseAmount("-12"))
        assertNotNull(RideOfferParser.parseAmount("76.20"))
    }

    @Test
    fun aDidiCardWithoutABadgeStillUsesTheDidiFamilyRate() {
        val offer = parse(OfferScreenFixtureCatalog.byId("edge-didi-no-badge-58.40")).single()
        assertEquals(RideProviderSystem.UNKNOWN, offer.system)

        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        assertEquals(CommissionSource.PLATFORM_RATE, verdict.commissionSource)
        assertEquals(58.40 * 0.92 - 4.7 * OfferFixtureContext.FUEL_EGP_PER_KM, verdict.netEgp!!, 0.01)
    }
}
