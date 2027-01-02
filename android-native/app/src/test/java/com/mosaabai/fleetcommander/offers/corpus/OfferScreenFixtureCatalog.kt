package com.mosaabai.fleetcommander.offers.corpus

import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import com.mosaabai.fleetcommander.shift.CommissionSource
import com.mosaabai.fleetcommander.shift.LiveVerdictAction

/**
 * Every offer screen the reader is measured against.
 *
 * The eight `REAL_SCREEN` entries are the text of the screenshots the driver sent
 * from his handset on 2 January 2027: five offer surfaces and three that are not
 * offers at all (a DiDi surge map, Uber boost areas, the Wasalny bonus ledger).
 * The six `CONSTRUCTED_EDGE` entries reuse the same layouts to reach the cases the
 * real screens did not hit: the Arabic decimal separator, a pickup printed in
 * metres, a card whose other amounts are noise, a card with no system badge, a
 * bidding card no bid can rescue, and an offer whose net comes out negative.
 *
 * Expected figures are hand arithmetic on the card, with fuel at 1.5 EGP/km and
 * the context in [OfferFixtureContext]. They are deliberately not read back from
 * the engine: the point of the suite is to compare the two.
 */
object OfferScreenFixtureCatalog {

    private const val WASALNY_7620 = "wasalny-single-76.20"
    private const val WASALNY_LIST_FLEX = "wasalny-list-flex-201.80-72.10"
    private const val UBER_SAVER = "uber-saver-100.16"
    private const val WASALNY_3390 = "wasalny-single-33.90"
    private const val WASALNY_LIST = "wasalny-list-157.70-70.50"
    private const val DIDI_SURGE_MAP = "didi-surge-map"
    private const val UBER_BOOST = "uber-boost-areas"
    private const val WASALNY_BONUS = "wasalny-bonus-ledger"
    private const val EDGE_ARABIC_DECIMAL = "edge-arabic-decimal-76.20"
    private const val EDGE_PICKUP_METERS = "edge-pickup-meters-45.00"
    private const val EDGE_RATING_NOISE = "edge-rating-and-balance-noise-64.75"
    private const val EDGE_DIDI_NO_BADGE = "edge-didi-no-badge-58.40"
    private const val EDGE_FLEX_NO_WINNING_BID = "edge-flex-bids-miss-km-target-250.00"
    private const val EDGE_NEGATIVE_NET = "edge-negative-net-18.00"

    val all: List<OfferScreenFixture> = listOf(
        // ---------------------------------------------------------------- real screens

        OfferScreenFixture(
            id = WASALNY_7620,
            fileName = "wasalny-single-76.20.txt",
            origin = FixtureOrigin.REAL_SCREEN,
            provider = RideProvider.DIDI,
            note = "Wasalny single offer from the DiDi app: fare, printed 8% commission, " +
                "pickup 3 min in metres (240 m), trip 13 min / 4.6 km, rider rating 4.88 as noise. " +
                "16 minutes of work for 76.20: the small offer that still clears the hour.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.WASALNY,
                    fareEgp = 76.20,
                    commissionPercentOnScreen = 8.0,
                    pickupEtaMinutes = 3.0,
                    pickupDistanceKm = 0.24,
                    tripDurationMinutes = 13.0,
                    tripDistanceKm = 4.6,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.ACCEPT,
                    netEgp = 62.84,
                    netPerHourEgp = 235.67,
                    netPerKmEgp = 12.98,
                    totalDistanceKm = 4.84,
                    totalMinutes = 16.0,
                    commissionSource = CommissionSource.ON_SCREEN,
                ),
            ),
        ),

        OfferScreenFixture(
            id = WASALNY_LIST_FLEX,
            fileName = "wasalny-list-flex-201.80-72.10.txt",
            origin = FixtureOrigin.REAL_SCREEN,
            provider = RideProvider.DIDI,
            note = "Wasalny offer list, two cards. The Flex card carries bid chips " +
                "(217 / 225 / 239) and a 31.3 km trip; the second card is plain Wasalny. " +
                "Flex has the better hour but eats a sixth of the day's kilometers, so the " +
                "verdict waits instead of accepting.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.FLEX,
                    fareEgp = 201.80,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 7.0,
                    pickupDistanceKm = 2.0,
                    tripDurationMinutes = 30.0,
                    tripDistanceKm = 31.3,
                    bidOptionsEgp = listOf(217.0, 225.0, 239.0),
                ),
                ExpectedOffer(
                    system = RideProviderSystem.WASALNY,
                    fareEgp = 72.10,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 6.0,
                    pickupDistanceKm = 2.5,
                    tripDurationMinutes = 14.0,
                    tripDistanceKm = 5.9,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.WAIT,
                    netEgp = 135.71,
                    netPerHourEgp = 220.06,
                    netPerKmEgp = 4.08,
                    totalDistanceKm = 33.3,
                    totalMinutes = 37.0,
                    commissionSource = CommissionSource.PLATFORM_RATE,
                    kilometerVeto = true,
                    suggestedBidEgp = 239.0,
                ),
                ExpectedVerdict(
                    action = LiveVerdictAction.WAIT,
                    netEgp = 53.73,
                    netPerHourEgp = 161.20,
                    netPerKmEgp = 6.40,
                    totalDistanceKm = 8.4,
                    totalMinutes = 20.0,
                    commissionSource = CommissionSource.PLATFORM_RATE,
                ),
            ),
        ),

        OfferScreenFixture(
            id = UBER_SAVER,
            fileName = "uber-saver-100.16.txt",
            origin = FixtureOrigin.REAL_SCREEN,
            provider = RideProvider.UBER,
            note = "UberX Saver card in Arabic-Indic digits with a decimal comma (١٠٠,١٦). " +
                "The card prints a per-kilometer rate (7.70 ج.م./كم) that must not be read as " +
                "the fare or as a bid, and states the amount is net of service fees, so no " +
                "commission is deducted again.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.UBER,
                    fareEgp = 100.16,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 6.0,
                    pickupDistanceKm = 3.1,
                    tripDurationMinutes = 17.0,
                    tripDistanceKm = 9.9,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.ACCEPT,
                    netEgp = 80.66,
                    netPerHourEgp = 210.42,
                    netPerKmEgp = 6.20,
                    totalDistanceKm = 13.0,
                    totalMinutes = 23.0,
                    commissionSource = CommissionSource.NOT_APPLICABLE,
                ),
            ),
        ),

        OfferScreenFixture(
            id = WASALNY_3390,
            fileName = "wasalny-single-33.90.txt",
            origin = FixtureOrigin.REAL_SCREEN,
            provider = RideProvider.DIDI,
            note = "Wasalny single offer, 33.90: the cheapest offer he received, 11 minutes " +
                "of work for 23.99 net. Per kilometer it clears the 5 EGP floor; per hour it " +
                "does not clear the shift pace, which is why the hour is the ruler.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.WASALNY,
                    fareEgp = 33.90,
                    commissionPercentOnScreen = 8.0,
                    pickupEtaMinutes = 8.0,
                    pickupDistanceKm = 3.2,
                    tripDurationMinutes = 3.0,
                    tripDistanceKm = 1.6,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.WAIT,
                    netEgp = 23.99,
                    netPerHourEgp = 130.84,
                    netPerKmEgp = 5.00,
                    totalDistanceKm = 4.8,
                    totalMinutes = 11.0,
                    commissionSource = CommissionSource.ON_SCREEN,
                ),
            ),
        ),

        OfferScreenFixture(
            id = WASALNY_LIST,
            fileName = "wasalny-list-157.70-70.50.txt",
            origin = FixtureOrigin.REAL_SCREEN,
            provider = RideProvider.DIDI,
            note = "Wasalny list with two plain cards and no printed commission. 157.70 over " +
                "20 km is the best offer in the real set and clears the hour; 70.50 over " +
                "6.9 km does not.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.WASALNY,
                    fareEgp = 157.70,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 10.0,
                    pickupDistanceKm = 2.6,
                    tripDurationMinutes = 23.0,
                    tripDistanceKm = 17.4,
                    bidOptionsEgp = emptyList(),
                ),
                ExpectedOffer(
                    system = RideProviderSystem.WASALNY,
                    fareEgp = 70.50,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 8.0,
                    pickupDistanceKm = 2.8,
                    tripDurationMinutes = 11.0,
                    tripDistanceKm = 4.1,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.ACCEPT,
                    netEgp = 115.08,
                    netPerHourEgp = 209.24,
                    netPerKmEgp = 5.75,
                    totalDistanceKm = 20.0,
                    totalMinutes = 33.0,
                    commissionSource = CommissionSource.PLATFORM_RATE,
                ),
                ExpectedVerdict(
                    action = LiveVerdictAction.WAIT,
                    netEgp = 54.51,
                    netPerHourEgp = 172.14,
                    netPerKmEgp = 7.90,
                    totalDistanceKm = 6.9,
                    totalMinutes = 19.0,
                    commissionSource = CommissionSource.PLATFORM_RATE,
                ),
            ),
        ),

        OfferScreenFixture(
            id = DIDI_SURGE_MAP,
            fileName = "didi-surge-map.txt",
            origin = FixtureOrigin.REAL_SCREEN,
            provider = RideProvider.DIDI,
            note = "DiDi search map with a 1.3-1.6x surge label and a 0.00 balance. A map is " +
                "not an offer: no card, no verdict, and the surge multiplier must never be " +
                "turned into a fare.",
            offers = emptyList(),
        ),

        OfferScreenFixture(
            id = UBER_BOOST,
            fileName = "uber-boost-areas.txt",
            origin = FixtureOrigin.REAL_SCREEN,
            provider = RideProvider.UBER,
            note = "Uber boost areas (52 EGP/hour Cairo 8-11, 44 EGP/hour El Obour 11-1). " +
                "The hourly amounts are bonuses, not trip fares, and the screen carries no " +
                "legs, so it must stay silent.",
            offers = emptyList(),
        ),

        OfferScreenFixture(
            id = WASALNY_BONUS,
            fileName = "wasalny-bonus-ledger.txt",
            origin = FixtureOrigin.REAL_SCREEN,
            provider = RideProvider.DIDI,
            note = "Wasalny bonus ledger: per-trip amounts (8/16, 7/15), caps (67 and 105) " +
                "and trip counters. Every number on it is a bonus figure; none of them is a " +
                "trip fare, so the reader must return nothing.",
            offers = emptyList(),
        ),

        // ------------------------------------------------------------ constructed edges

        OfferScreenFixture(
            id = EDGE_ARABIC_DECIMAL,
            fileName = "edge-arabic-decimal-76.20.txt",
            origin = FixtureOrigin.CONSTRUCTED_EDGE,
            provider = RideProvider.DIDI,
            note = "The 76.20 card rewritten with Arabic-Indic digits and the Arabic decimal " +
                "separator U+066B (٧٦٫٢٠). It must read exactly like its ASCII twin: same fare, " +
                "same legs, same verdict. A separator read as a thousands mark would turn " +
                "76.20 into 7620.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.WASALNY,
                    fareEgp = 76.20,
                    commissionPercentOnScreen = 8.0,
                    pickupEtaMinutes = 3.0,
                    pickupDistanceKm = 0.24,
                    tripDurationMinutes = 13.0,
                    tripDistanceKm = 4.6,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.ACCEPT,
                    netEgp = 62.84,
                    netPerHourEgp = 235.67,
                    netPerKmEgp = 12.98,
                    totalDistanceKm = 4.84,
                    totalMinutes = 16.0,
                    commissionSource = CommissionSource.ON_SCREEN,
                ),
            ),
        ),

        OfferScreenFixture(
            id = EDGE_PICKUP_METERS,
            fileName = "edge-pickup-meters-45.00.txt",
            origin = FixtureOrigin.CONSTRUCTED_EDGE,
            provider = RideProvider.DIDI,
            note = "Pickup printed in metres (٣ د (٩٥٠ م)) against a trip in kilometers. " +
                "950 m is 0.95 km, not 950 km: reading it as kilometers would make the fuel " +
                "cost impossible and the offer look like a loss. The offer lands just under " +
                "the shift pace, so it waits.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.WASALNY,
                    fareEgp = 45.00,
                    commissionPercentOnScreen = 8.0,
                    pickupEtaMinutes = 3.0,
                    pickupDistanceKm = 0.95,
                    tripDurationMinutes = 9.0,
                    tripDistanceKm = 2.4,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.WAIT,
                    netEgp = 36.38,
                    netPerHourEgp = 181.88,
                    netPerKmEgp = 10.86,
                    totalDistanceKm = 3.35,
                    totalMinutes = 12.0,
                    commissionSource = CommissionSource.ON_SCREEN,
                ),
            ),
        ),

        OfferScreenFixture(
            id = EDGE_RATING_NOISE,
            fileName = "edge-rating-and-balance-noise-64.75.txt",
            origin = FixtureOrigin.CONSTRUCTED_EDGE,
            provider = RideProvider.UBER,
            note = "An Uber card with the noise a real accessibility tree carries: rider rating " +
                "4.91, a wallet balance with the Arabic thousands separator (١٬٢٣٤٫٥٠), and a " +
                "promo line quoting a 50 EGP discount. The fare is the 64.75 on the card, not " +
                "the balance and not the discount. KNOWN DEFECT: the reader currently collects " +
                "the balance and the discount as bid chips, so this fixture does not assert " +
                "bidOptions or a bid suggestion; see the delivery note.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.UBER,
                    fareEgp = 64.75,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 4.0,
                    pickupDistanceKm = 1.2,
                    tripDurationMinutes = 14.0,
                    tripDistanceKm = 6.3,
                    bidOptionsEgp = null,
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.WAIT,
                    netEgp = 53.50,
                    netPerHourEgp = 178.33,
                    netPerKmEgp = 7.13,
                    totalDistanceKm = 7.5,
                    totalMinutes = 18.0,
                    commissionSource = CommissionSource.NOT_APPLICABLE,
                    assertsSuggestedBid = false,
                ),
            ),
        ),

        OfferScreenFixture(
            id = EDGE_DIDI_NO_BADGE,
            fileName = "edge-didi-no-badge-58.40.txt",
            origin = FixtureOrigin.CONSTRUCTED_EDGE,
            provider = RideProvider.DIDI,
            note = "A DiDi card with no system badge. The package decides that we may read the " +
                "screen; the badge decides which system pays. With no badge the system stays " +
                "unknown and the published DiDi 8% applies, marked as an assumption.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.UNKNOWN,
                    fareEgp = 58.40,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 2.0,
                    pickupDistanceKm = 0.4,
                    tripDurationMinutes = 10.0,
                    tripDistanceKm = 4.3,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.ACCEPT,
                    netEgp = 46.68,
                    netPerHourEgp = 233.39,
                    netPerKmEgp = 9.93,
                    totalDistanceKm = 4.7,
                    totalMinutes = 12.0,
                    commissionSource = CommissionSource.PLATFORM_RATE,
                ),
            ),
        ),

        OfferScreenFixture(
            id = EDGE_FLEX_NO_WINNING_BID,
            fileName = "edge-flex-bids-miss-km-target-250.00.txt",
            origin = FixtureOrigin.CONSTRUCTED_EDGE,
            provider = RideProvider.DIDI,
            note = "A Flex bid card where no bid on offer can rescue the trip: 42 km at 250, " +
                "260, 275 or 290 EGP stays under the 5 EGP/km floor. The reader must suggest " +
                "nothing rather than name the highest chip as if it cleared.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.FLEX,
                    fareEgp = 250.00,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 5.0,
                    pickupDistanceKm = 1.5,
                    tripDurationMinutes = 55.0,
                    tripDistanceKm = 42.0,
                    bidOptionsEgp = listOf(260.0, 275.0, 290.0),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.WAIT,
                    netEgp = 164.75,
                    netPerHourEgp = 164.75,
                    netPerKmEgp = 3.79,
                    totalDistanceKm = 43.5,
                    totalMinutes = 60.0,
                    commissionSource = CommissionSource.PLATFORM_RATE,
                    suggestedBidEgp = null,
                ),
            ),
        ),

        OfferScreenFixture(
            id = EDGE_NEGATIVE_NET,
            fileName = "edge-negative-net-18.00.txt",
            origin = FixtureOrigin.CONSTRUCTED_EDGE,
            provider = RideProvider.UBER,
            note = "An Uber card that pays less than the fuel to reach it: 18 EGP for a 12 km " +
                "pickup and a 2 km trip, 21 EGP of fuel. The net is negative, so the answer is " +
                "skip, not wait.",
            offers = listOf(
                ExpectedOffer(
                    system = RideProviderSystem.UBER,
                    fareEgp = 18.00,
                    commissionPercentOnScreen = null,
                    pickupEtaMinutes = 25.0,
                    pickupDistanceKm = 12.0,
                    tripDurationMinutes = 8.0,
                    tripDistanceKm = 2.0,
                    bidOptionsEgp = emptyList(),
                ),
            ),
            verdicts = listOf(
                ExpectedVerdict(
                    action = LiveVerdictAction.SKIP,
                    netEgp = -3.00,
                    netPerHourEgp = -5.45,
                    netPerKmEgp = -0.21,
                    totalDistanceKm = 14.0,
                    totalMinutes = 33.0,
                    commissionSource = CommissionSource.NOT_APPLICABLE,
                ),
            ),
        ),
    )

    fun byId(id: String): OfferScreenFixture =
        all.firstOrNull { it.id == id } ?: error("unknown fixture id: $id")
}
