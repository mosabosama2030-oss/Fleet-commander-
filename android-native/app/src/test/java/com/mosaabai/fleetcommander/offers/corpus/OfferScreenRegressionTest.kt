package com.mosaabai.fleetcommander.offers.corpus

import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParser
import com.mosaabai.fleetcommander.shift.LiveOfferVerdict
import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The regression line for the offer reader: every screen in
 * [OfferScreenFixtureCatalog] is parsed and scored, and the verdict the driver
 * would see is compared with the verdict he should see.
 *
 * The comparison is on the three things he actually reads - the word
 * (خد / استنى / سيب), the net per hour, and the net per kilometer - plus the
 * money the decision is built on. A change in the parser, in the economics
 * kernel or in the verdict policy that moves any of them shows up here as a
 * named fixture, not as a silently different number on the overlay.
 */
class OfferScreenRegressionTest {

    private val context = OfferFixtureContext.standard

    private fun parse(fixture: OfferScreenFixture): List<RideOfferEvent> = RideOfferParser.parseAll(
        provider = fixture.provider,
        title = null,
        body = fixture.text,
        receivedAtEpochMillis = RECEIVED_AT,
        stableId = fixture.id,
        screenContext = true,
    )

    private fun verdicts(fixture: OfferScreenFixture): Pair<List<RideOfferEvent>, List<LiveOfferVerdict>> {
        val offers = parse(fixture)
        return offers to offers.map { LiveOfferVerdictEngine.evaluate(it, context) }
    }

    @Test
    fun everyFixtureIsListedOnceWithItsTextOnTheClasspath() {
        val ids = OfferScreenFixtureCatalog.all.map { it.id }
        assertEquals("duplicate fixture id", ids.size, ids.distinct().size)

        for (fixture in OfferScreenFixtureCatalog.all) {
            assertTrue("${fixture.id}: fixture text is empty", fixture.text.isNotBlank())
            assertTrue(
                "${fixture.id}: a screen must declare one verdict per expected offer",
                fixture.offers.size == fixture.verdicts.size || fixture.offers.isEmpty(),
            )
        }
    }

    @Test
    fun theCorpusKeepsBothTheRealScreensAndTheConstructedEdges() {
        val real = OfferScreenFixtureCatalog.all.filter { it.origin == FixtureOrigin.REAL_SCREEN }
        val edges = OfferScreenFixtureCatalog.all.filter { it.origin == FixtureOrigin.CONSTRUCTED_EDGE }

        assertEquals("the five offer screens plus the three screens that are not offers", 8, real.size)
        assertEquals("the constructed edge cases", 6, edges.size)
        assertEquals("the driver's 76.20 single offer", 1, real.count { it.id == "wasalny-single-76.20" })
        assertEquals("the Flex list", 1, real.count { it.id == "wasalny-list-flex-201.80-72.10" })
        assertEquals("the Uber card", 1, real.count { it.id == "uber-saver-100.16" })
        assertEquals("the plain list", 1, real.count { it.id == "wasalny-list-157.70-70.50" })
        assertEquals("the 33.90 single offer", 1, real.count { it.id == "wasalny-single-33.90" })
    }

    @Test
    fun screensThatAreNotOffersStaySilent() {
        val silent = OfferScreenFixtureCatalog.all.filter { it.offers.isEmpty() }
        assertEquals("map, boost and bonus screens", 3, silent.size)

        for (fixture in silent) {
            val offers = parse(fixture)
            assertTrue(
                "${fixture.id}: a ${fixture.note.take(40)} screen must not produce an offer, got " +
                    "${offers.map { it.fareAmount }}",
                offers.isEmpty(),
            )
        }
    }

    @Test
    fun everyScreenReadsTheExpectedFields() {
        for (fixture in OfferScreenFixtureCatalog.all) {
            if (fixture.offers.isEmpty()) continue
            val offers = parse(fixture)
            assertEquals("${fixture.id}: offer count", fixture.offers.size, offers.size)

            fixture.offers.forEachIndexed { index, expected ->
                val where = "${fixture.id}[$index]"
                val offer = offers[index]
                assertEquals("$where system", expected.system, offer.system)
                assertEquals("$where fare", expected.fareEgp, requireNotNull(offer.fareAmount) { "$where fare is null" }, MONEY)
                assertEquals("$where currency", "EGP", offer.currency)
                assertSameAmount("$where printed commission", expected.commissionPercentOnScreen, offer.commissionPercentOnScreen)
                assertEquals("$where pickup minutes", expected.pickupEtaMinutes, requireNotNull(offer.pickupEtaMinutes), MONEY)
                assertEquals("$where pickup km", expected.pickupDistanceKm, requireNotNull(offer.pickupDistanceKm), DISTANCE)
                assertEquals("$where trip minutes", expected.tripDurationMinutes, requireNotNull(offer.tripDurationMinutes), MONEY)
                assertEquals("$where trip km", expected.tripDistanceKm, requireNotNull(offer.tripDistanceKm), DISTANCE)
                assertEquals("$where paid leg is the trip", expected.tripDistanceKm, requireNotNull(offer.distanceKm), DISTANCE)
                assertTrue("$where both legs and durations present", offer.hasCompleteLegs)

                expected.bidOptionsEgp?.let { expectedBids ->
                    assertEquals("$where bid chips", expectedBids, offer.bidOptionsEgp)
                }
            }

            val ids = offers.map { it.id }
            assertEquals("${fixture.id}: offer ids must stay distinct", ids.size, ids.distinct().size)
        }
    }

    @Test
    fun everyOfferGetsTheExpectedVerdict() {
        for (fixture in OfferScreenFixtureCatalog.all) {
            if (fixture.verdicts.isEmpty()) continue
            val (offers, verdicts) = verdicts(fixture)
            assertEquals("${fixture.id}: verdict count", offers.size, verdicts.size)

            fixture.verdicts.forEachIndexed { index, expected ->
                val where = "${fixture.id}[$index]"
                val verdict = verdicts[index]
                assertEquals("$where action", expected.action, verdict.action)
                assertEquals("$where headline", headline(expected.action), verdict.headlineArabic)
                assertEquals("$where net", expected.netEgp, requireNotNull(verdict.netEgp) { "$where net is null" }, MONEY)
                assertEquals("$where net/hour", expected.netPerHourEgp, requireNotNull(verdict.netPerHourEgp), RATE)
                assertEquals("$where net/km", expected.netPerKmEgp, requireNotNull(verdict.netPerKmEgp), RATE)
                assertEquals("$where total km", expected.totalDistanceKm, requireNotNull(verdict.totalDistanceKm), DISTANCE)
                assertEquals("$where total minutes", expected.totalMinutes, requireNotNull(verdict.totalMinutes), MONEY)
                assertEquals("$where commission source", expected.commissionSource, verdict.commissionSource)
                assertEquals("$where kilometer veto", expected.kilometerVeto, verdict.kilometerVeto)
                if (expected.assertsSuggestedBid) {
                    assertSameAmount("$where suggested bid", expected.suggestedBidEgp, verdict.suggestedBidEgp)
                }
                assertTrue("$where verdict must carry no missing input", verdict.missingInputs.isEmpty())
                assertTrue("$where reason must not be blank", verdict.reasonArabic.isNotBlank())
            }
        }
    }

    @Test
    fun theAcceptedOffersAreTheOnesThatClearTheShiftPace() {
        val accepted = mutableListOf<String>()
        val waited = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        for (fixture in OfferScreenFixtureCatalog.all) {
            parse(fixture).forEachIndexed { index, offer ->
                val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
                val label = "${fixture.id}[$index]"
                when (verdict.action) {
                    LiveVerdictAction.ACCEPT -> {
                        accepted += label
                        assertTrue(
                            "$label: accept needs a positive net",
                            requireNotNull(verdict.netEgp) > 0.0,
                        )
                        assertTrue(
                            "$label: accept must clear the hourly target",
                            requireNotNull(verdict.netPerHourEgp) >= OfferFixtureContext.NET_PER_HOUR_TARGET_EGP,
                        )
                        assertTrue("$label: an accepted offer cannot be vetoed", !verdict.kilometerVeto)
                    }
                    LiveVerdictAction.WAIT -> {
                        waited += label
                        assertNotNull("$label: wait still carries numbers", verdict.netPerHourEgp)
                    }
                    LiveVerdictAction.SKIP -> {
                        skipped += label
                        assertTrue(
                            "$label: skip means the net is not positive",
                            requireNotNull(verdict.netEgp) <= 0.0,
                        )
                    }
                    LiveVerdictAction.NEEDS_DATA ->
                        throw AssertionError("$label: every fixture carries the data the verdict needs")
                }
            }
        }

        assertEquals("offers that clear the hour", 5, accepted.size)
        assertEquals("offers that wait", 7, waited.size)
        assertEquals("offers that lose money", 1, skipped.size)
    }

    private fun assertSameAmount(message: String, expected: Double?, actual: Double?) {
        if (expected == null) {
            assertNull(message, actual)
            return
        }
        assertEquals(message, expected, requireNotNull(actual) { "$message is missing" }, MONEY)
    }

    private fun headline(action: LiveVerdictAction): String = when (action) {
        LiveVerdictAction.ACCEPT -> "خد"
        LiveVerdictAction.WAIT -> "استنى"
        LiveVerdictAction.SKIP -> "سيب"
        LiveVerdictAction.NEEDS_DATA -> "مش متأكد"
    }

    private companion object {
        const val RECEIVED_AT = 1_767_312_000_000L
        const val MONEY = 0.01
        const val RATE = 0.02
        const val DISTANCE = 0.01
    }
}
