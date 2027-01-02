package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ten screens the driver actually sent from his handset (2 January 2027).
 *
 * Each string below is the visible text of one screen, in reading order, with
 * the noise a real accessibility tree carries: rider ratings, addresses, ad
 * banners, balance bars, bonus counters. Nothing is idealized, so a pattern that
 * passes here is one that survives the real surface.
 */
class RideOfferScreenCorpusTest {

    private val uber = "com.ubercab.driver"
    private val didi = "com.didiglobal.driver"

    // Screen 1: Wasalny single offer, 76.20
    private val screenWasalnySingle7620 = """
        Wasalny · نقدًا
        76.20 ج.م.
        شامل رسوم الخدمة
        عمولة 8.00%
        4.88
        3 د (240 م)
        10 محمد سلام، العزب، قسم المطرية، محافظة القاهرة، مصر
        13 د (4.6 كم)
        صيدلية د/ هاني و نيس, شارع مالك عزيبة النخل القاهرة Al Khosous El Marg C...
    """.trimIndent()

    // Screen 2: Wasalny offer list with a Flex card that carries bid chips
    private val screenWasalnyListFlex = """
        طلبات المشاوير المتاحة
        اختر مشوارك
        الأجرة
        جديد Flex
        201.80 ج.م.
        4.76 • نقدًا
        (7 د 2 كم) شجرة مريم قسم المطرية محافظة القاهرة 4533202 مصر
        (30 د 31.3 كم) معهد الصحابة الأزهري الخاص, المريوطية بحوار نزلة ومحلات رسلان
        قبول 201.80 ج.م.
        217 ج.م.
        225 ج.م.
        239 ج.م.
        جديد Wasalny
        72.10 ج.م.
        4.95 • نقدًا
        (6 د 2.5 كم) El-Souk, Al Amireyah 89 Ash Shamaleyah, Zeitoun, Cairo
        (14 د 5.9 كم) 29 الزهور الزاوية الحمراء قسم الزاوية الحمراء محافظة القاهرة
    """.trimIndent()

    // Screen 3: Uber card in Arabic-Indic digits
    private val screenUberSaver = """
        UberX Saver
        ١٠٠,١٦ ج.م.
        7.70 ج.م./كم تقريبًا
        الدفع النقدي
        4.85
        صافي رسوم الخدمة
        على بعد 6 د (3.1 كم)
        قسم عين شمس
        مشوار لمدة 17 د (لمسافة 9.9 كم)
        فرن التحويلي 1, قسم أول شبرا الخيمة
        تطابق
    """.trimIndent()

    // Screen 4: Wasalny single offer, 33.90, pickup measured in metres
    private val screenWasalnySingle3390 = """
        Wasalny · نقدًا
        33.90 ج.م.
        شامل رسوم الخدمة
        عمولة 8.00%
        4.60
        8 د (3.2 كم)
        13 البنك الاهلي الزيتون الاميرية محافظة القاهرة 4511027 مصر
        3 د (1.6 كم)
        ميدان الاميرية, الاميرية الشمالية الزيتون
    """.trimIndent()

    // Screen 5: Wasalny list, two plain cards
    private val screenWasalnyList = """
        جديد Wasalny
        157.70 ج.م.
        4.78 • نقدًا
        (10 د 2.6 كم) Saad Hussein, Ein 2 Shams Al Gharbeyah, El Matareya
        (23 د 17.4 كم) Al Madboli As 5 Saqayin Abdeen Cairo Governorate 4281014
        قبول
        جديد Wasalny
        70.50 ج.م.
        4.84 • نقدًا
        (8 د 2.8 كم) 54 شارع الترولي، المطرية، عين شمس الغربية، قسم المطرية
        (11 د 4.1 كم) حلال ماركت // ATM , المركز الاجتماعى المرج البحرية
    """.trimIndent()

    // Screens 6 and 7: DiDi map with surge, no offer card
    private val screenDidiSurgeMap = """
        0.00 ج.م.
        1.3 ~ 1.6x
        الكلابلات
        الزيتون
        جارٍ البحث...
        رشح كابتن جديد واكسب مكافأة مالية!
    """.trimIndent()

    // Screen 8: Uber boost areas, not an offer
    private val screenUberBoost = """
        مناطق "حافز زيادة الأرباح"
        مناطق العروض الترويجية المحددة
        22 من الفرص المتاحة
        52 ج.م./الوقت...
        مبلغ إضافي للوقت المستغرق في...
        8 AM - 11 AM
        +Boost
        المشاوير فقط
        تمت الإضافة
        44 ج.م./الوقت...
        11 AM - 1 PM
        +Boost
        تمت الإضافة
    """.trimIndent()

    // Screen 9: Wasalny bonus ledger, not an offer
    private val screenWasalnyBonus = """
        عرضي
        السجل
        8 ج.م. نقدًا
        16 ج.م. نقدًا
        10:30 ص - 03:30 م
        Wasalny, Comfort
        بحد أقصى: 67 ج.م. نقدًا
        أكمل 1 إلى 9 من المشاوير
        المتبقي: 1 من المشاوير
        7 ج.م. نقدًا
        15 ج.م. نقدًا
        Flex
        بحد أقصى: 105 ج.م. نقدًا
        أكمل 2 إلى 10 من المشاوير
        21 ج.م. نقدًا
        08:00 م - 11:59 م
        Wasalny, Comfort
    """.trimIndent()

    private fun parseWasalny(text: String) = RideOfferParser.parseAll(
        provider = RideProvider.DIDI,
        title = null,
        body = text,
        receivedAtEpochMillis = 1_000L,
        stableId = "screen",
        screenContext = true,
    )

    @Test
    fun wasalnySingleOfferReadsBothLegsAndMeterPickup() {
        val offers = parseWasalny(screenWasalnySingle7620)
        assertEquals(1, offers.size)
        val offer = offers.single()
        assertEquals(76.20, offer.fareAmount!!, 0.001)
        assertEquals("EGP", offer.currency)
        assertEquals(RideProviderSystem.WASALNY, offer.system)
        assertEquals(8.00, offer.commissionPercentOnScreen!!, 0.001)
        assertTrue(offer.fareIncludesServiceFees)
        assertEquals(3.0, offer.pickupEtaMinutes!!, 0.001)
        assertEquals(0.24, offer.pickupDistanceKm!!, 0.001)
        assertEquals(13.0, offer.tripDurationMinutes!!, 0.001)
        assertEquals(4.6, offer.tripDistanceKm!!, 0.001)
        assertEquals(RideDistanceMeaning.TRIP, offer.distanceMeaning)
        assertEquals(4.6, offer.distanceKm!!, 0.001)
        assertTrue(offer.hasCompleteLegs)
    }

    @Test
    fun wasalnyListSplitsCardsAndKeepsBidChipsOutOfTheFare() {
        val offers = parseWasalny(screenWasalnyListFlex)
        assertEquals(2, offers.size)

        val flex = offers[0]
        assertEquals(RideProviderSystem.FLEX, flex.system)
        assertEquals(201.80, flex.fareAmount!!, 0.001)
        assertEquals(listOf(217.0, 225.0, 239.0), flex.bidOptionsEgp)
        assertEquals(7.0, flex.pickupEtaMinutes!!, 0.001)
        assertEquals(2.0, flex.pickupDistanceKm!!, 0.001)
        assertEquals(30.0, flex.tripDurationMinutes!!, 0.001)
        assertEquals(31.3, flex.tripDistanceKm!!, 0.001)
        assertNull(flex.commissionPercentOnScreen)

        val plain = offers[1]
        assertEquals(RideProviderSystem.WASALNY, plain.system)
        assertEquals(72.10, plain.fareAmount!!, 0.001)
        assertEquals(6.0, plain.pickupEtaMinutes!!, 0.001)
        assertEquals(2.5, plain.pickupDistanceKm!!, 0.001)
        assertEquals(14.0, plain.tripDurationMinutes!!, 0.001)
        assertEquals(5.9, plain.tripDistanceKm!!, 0.001)
        assertTrue(plain.bidOptionsEgp.isEmpty())
    }

    @Test
    fun uberArabicIndicFareWithDecimalCommaIsNotInflated() {
        val offer = RideOfferParser.parse(
            sourcePackage = uber,
            title = null,
            body = screenUberSaver,
            receivedAtEpochMillis = 2_000L,
            stableId = "uber-screen",
            screenContext = true,
        )
        assertNotNull(offer)
        assertEquals(100.16, offer!!.fareAmount!!, 0.001)
        assertEquals(RideProviderSystem.UBER, offer.system)
        assertEquals(6.0, offer.pickupEtaMinutes!!, 0.001)
        assertEquals(3.1, offer.pickupDistanceKm!!, 0.001)
        assertEquals(17.0, offer.tripDurationMinutes!!, 0.001)
        assertEquals(9.9, offer.tripDistanceKm!!, 0.001)
        assertNull(offer.commissionPercentOnScreen)
        // The per-kilometre rate on the card is not an offer and not a bid.
        assertTrue(offer.bidOptionsEgp.isEmpty())
    }

    @Test
    fun wasalnySecondSingleOfferUsesItsOwnValues() {
        val offer = parseWasalny(screenWasalnySingle3390).single()
        assertEquals(33.90, offer.fareAmount!!, 0.001)
        assertEquals(8.0, offer.pickupEtaMinutes!!, 0.001)
        assertEquals(3.2, offer.pickupDistanceKm!!, 0.001)
        assertEquals(3.0, offer.tripDurationMinutes!!, 0.001)
        assertEquals(1.6, offer.tripDistanceKm!!, 0.001)
        assertEquals(8.00, offer.commissionPercentOnScreen!!, 0.001)
    }

    @Test
    fun wasalnyPlainListReadsBothOffers() {
        val offers = parseWasalny(screenWasalnyList)
        assertEquals(2, offers.size)
        assertEquals(157.70, offers[0].fareAmount!!, 0.001)
        assertEquals(17.4, offers[0].tripDistanceKm!!, 0.001)
        assertEquals(70.50, offers[1].fareAmount!!, 0.001)
        assertEquals(4.1, offers[1].tripDistanceKm!!, 0.001)
    }

    @Test
    fun mapsBonusAndLedgerScreensProduceNoOffer() {
        assertTrue(parseWasalny(screenWasalnyBonus).isEmpty())
        assertTrue(
            RideOfferParser.parseAll(
                sourcePackage = uber,
                title = null,
                body = screenUberBoost,
                receivedAtEpochMillis = 3_000L,
                stableId = "boost",
                screenContext = true,
            ).isEmpty(),
        )
        assertTrue(
            RideOfferParser.parseAll(
                sourcePackage = didi,
                title = null,
                body = screenDidiSurgeMap,
                receivedAtEpochMillis = 4_000L,
                stableId = "surge",
                screenContext = true,
            ).isEmpty(),
        )
    }

    @Test
    fun wasalnyAndFlexCardsArriveThroughTheDidiPackage() {
        assertEquals("com.didiglobal.driver", RideProvider.DIDI.packageName)
        assertEquals(RideProvider.DIDI, RideProvider.fromPackageName("com.didiglobal.driver"))
        // The badge decides the system; the package only decides whether we may read the screen.
        assertEquals(RideProviderSystem.WASALNY, parseWasalny(screenWasalnySingle7620).single().system)
        assertEquals(RideProviderSystem.FLEX, parseWasalny(screenWasalnyListFlex).first().system)
    }

    @Test
    fun anArabicWasalnyBadgeIsStillWasalny() {
        val text = """
            واصلني · نقدًا
            54.30 ج.م.
            عمولة 8.00%
            4.70
            4 د (1.2 كم)
            11 د (5.4 كم)
        """.trimIndent()
        val offer = RideOfferParser.parseAll(
            provider = RideProvider.DIDI,
            title = null,
            body = text,
            receivedAtEpochMillis = 6_000L,
            stableId = "arabic-wasalny",
            screenContext = true,
        ).single()
        assertEquals(RideProviderSystem.WASALNY, offer.system)
        assertEquals(54.30, offer.fareAmount!!, 0.001)
    }

    @Test
    fun walletBalanceAndPromoOnAnUberCardAreNotBids() {
        val text = """
            UberX Saver
            الرصيد 1,234.50 ج.م.
            خصم ترويجي 50 ج.م.
            ١٠٠,١٦ ج.م.
            7.70 ج.م./كم تقريبًا
            على بعد 6 د (3.1 كم)
            مشوار لمدة 17 د (لمسافة 9.9 كم)
            تطابق
        """.trimIndent()
        val offer = RideOfferParser.parse(
            provider = RideProvider.UBER,
            title = null,
            body = text,
            receivedAtEpochMillis = 5_000L,
            stableId = "uber-balance",
            screenContext = true,
        )
        requireNotNull(offer)
        assertTrue("balance and promo must not become bids: ${offer.bidOptionsEgp}", offer.bidOptionsEgp.isEmpty())
    }

    @Test
    fun decimalCommaIsReadAsDecimalsAndThousandsSeparatorStaysAThousand() {
        assertEquals(100.16, RideOfferParser.parseAmount("100,16")!!, 0.001)
        assertEquals(1_800.0, RideOfferParser.parseAmount("1,800")!!, 0.001)
        assertEquals(1_234.56, RideOfferParser.parseAmount("1,234.56")!!, 0.001)
        assertEquals(76.2, RideOfferParser.parseAmount("76.20")!!, 0.001)
        assertNull(RideOfferParser.parseAmount("0.00"))
        assertFalse(RideOfferParser.parseAmount("abc") != null)
    }
}
