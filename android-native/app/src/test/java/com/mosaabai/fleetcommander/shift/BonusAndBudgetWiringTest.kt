package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideOfferParser
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 2: the kilometer budget and the platform bonuses reach the decision card.
 *
 * The bonus figures are the ones on the driver's own screens: Uber `+Boost 52
 * EGP/hour` (8-11 AM), Wasalny `67 EGP on 9 trips` with one trip left, DiDi
 * `8-16 EGP` per trip.
 */
class BonusAndBudgetWiringTest {

    private val wasalnyText = """
        Wasalny · نقدًا
        76.20 ج.م.
        شامل رسوم الخدمة
        عمولة 8.00%
        4.88
        3 د (240 م)
        10 محمد سلام
        13 د (4.6 كم)
    """.trimIndent()

    private val uberText = """
        UberX Saver
        ١٠٠,١٦ ج.م.
        7.70 ج.م./كم تقريبًا
        الدفع النقدي
        4.85
        صافي رسوم الخدمة
        على بعد 6 د (3.1 كم)
        مشوار لمدة 17 د (لمسافة 9.9 كم)
        تطابق
    """.trimIndent()

    private fun offer(provider: RideProvider, text: String) =
        requireNotNull(
            RideOfferParser.parse(
                provider = provider,
                title = null,
                body = text,
                receivedAtEpochMillis = 1_000L,
                stableId = "s",
                screenContext = true,
            ),
        )

    private val baseInputs = LiveVerdictInputs(
        targetNetEgp = 1_000.0,
        actualNetEgp = 0.0,
        remainingMinutes = 480.0,
        remainingKilometers = 200.0,
        shiftTotalMinutes = 480.0,
        shiftTotalKilometers = 200.0,
        rentPerShiftEgp = 500.0,
        blendedFuelCostEgpPerKm = 1.5,
        maintenanceCostEgpPerKm = 0.0,
        targetNetPerKmEgp = 5.0,
    )

    @Test
    fun basePaceIsTheShiftGoalPlusRentSpreadOverTheShift() {
        val context = LiveVerdictContextBuilder.build(baseInputs)
        assertEquals(187.5, context.targetNetPerHourEgp!!, 0.01)
    }

    @Test
    fun fallingBehindRaisesTheHourlyTarget() {
        // Two hours in, only 100 earned: the gap must be earned in the six hours left.
        val context = LiveVerdictContextBuilder.build(
            baseInputs.copy(actualNetEgp = 100.0, remainingMinutes = 360.0),
        )
        assertEquals(150.0 + 62.5, context.targetNetPerHourEgp!!, 0.01)
    }

    @Test
    fun beingAheadDoesNotLowerTheStandardPace() {
        val context = LiveVerdictContextBuilder.build(
            baseInputs.copy(actualNetEgp = 600.0, remainingMinutes = 300.0),
        )
        assertEquals(187.5, context.targetNetPerHourEgp!!, 0.01)
    }

    @Test
    fun uberBoostInsideItsWindowTurnsAWeakOfferIntoAnAccept() {
        val uberOffer = offer(RideProvider.UBER, uberText)
        val plain = LiveVerdictContextBuilder.build(baseInputs)
        val withoutBoost = LiveOfferVerdictEngine.evaluate(uberOffer, plain)
        assertEquals(LiveVerdictAction.ACCEPT, withoutBoost.action)

        // 8:00-11:00 window, evaluated at 09:30.
        val boost = PlatformBonus(
            system = RideProviderSystem.UBER,
            kind = BonusKind.PER_HOUR,
            amountEgp = 52.0,
            startMinuteOfDay = 8 * 60,
            endMinuteOfDay = 11 * 60,
        )
        val withBoost = LiveOfferVerdictEngine.evaluate(
            uberOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(bonuses = listOf(boost), minuteOfDay = 9 * 60 + 30)),
        )
        assertTrue(withBoost.appliedBonusEgp > 0.0)
        assertTrue(withBoost.netPerHourEgp!! > withoutBoost.netPerHourEgp!!)
        assertTrue(withBoost.reasonArabic.contains("بونص"))

        val outsideWindow = LiveOfferVerdictEngine.evaluate(
            uberOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(bonuses = listOf(boost), minuteOfDay = 12 * 60)),
        )
        assertEquals(0.0, outsideWindow.appliedBonusEgp, 0.001)
    }

    @Test
    fun boostIsNotAppliedToAnotherPlatform() {
        val wasalnyOffer = offer(RideProvider.DIDI, wasalnyText)
        val boost = PlatformBonus(
            system = RideProviderSystem.UBER,
            kind = BonusKind.PER_HOUR,
            amountEgp = 52.0,
            startMinuteOfDay = 8 * 60,
            endMinuteOfDay = 11 * 60,
        )
        val verdict = LiveOfferVerdictEngine.evaluate(
            wasalnyOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(bonuses = listOf(boost), minuteOfDay = 9 * 60)),
        )
        assertEquals(0.0, verdict.appliedBonusEgp, 0.001)
    }

    @Test
    fun lastTripOfAWasalnyCounterCarriesTheWholeRemainingBonus() {
        val wasalnyOffer = offer(RideProvider.DIDI, wasalnyText)
        val counter = PlatformBonus(
            system = RideProviderSystem.WASALNY,
            kind = BonusKind.TRIP_COUNT_TARGET,
            amountEgp = 67.0,
            tripsRequired = 9,
            tripsDone = 8,
            serviceClass = null,
        )
        val verdict = LiveOfferVerdictEngine.evaluate(
            wasalnyOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(bonuses = listOf(counter), tripsDoneInShift = 8)),
        )
        assertEquals(67.0, verdict.appliedBonusEgp, 0.001)
        assertTrue(verdict.reasonArabic.contains("بيقفل"))
    }

    @Test
    fun counterWithTwoTripsLeftSpreadsTheBonusInsteadOfCountingItTwice() {
        val wasalnyOffer = offer(RideProvider.DIDI, wasalnyText)
        val counter = PlatformBonus(
            system = RideProviderSystem.WASALNY,
            kind = BonusKind.TRIP_COUNT_TARGET,
            amountEgp = 105.0,
            tripsRequired = 10,
            tripsDone = 8,
        )
        val verdict = LiveOfferVerdictEngine.evaluate(
            wasalnyOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(bonuses = listOf(counter), tripsDoneInShift = 8)),
        )
        assertEquals(52.5, verdict.appliedBonusEgp, 0.001)
    }

    @Test
    fun serviceClassMismatchSkipsTheBonus() {
        val wasalnyOffer = offer(RideProvider.DIDI, wasalnyText)
        val comfortBonus = PlatformBonus(
            system = RideProviderSystem.WASALNY,
            kind = BonusKind.PER_TRIP,
            amountEgp = 8.0,
            serviceClass = "Comfort",
        )
        val notComfort = LiveOfferVerdictEngine.evaluate(
            wasalnyOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(bonuses = listOf(comfortBonus), serviceClass = "Flex")),
        )
        assertEquals(0.0, notComfort.appliedBonusEgp, 0.001)

        val comfort = LiveOfferVerdictEngine.evaluate(
            wasalnyOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(bonuses = listOf(comfortBonus), serviceClass = "Comfort")),
        )
        assertEquals(8.0, comfort.appliedBonusEgp, 0.001)
    }

    @Test
    fun surgeIsShownButNeverAddedToTheFareTwice() {
        // A DiDi card inside the Wasalny app: the badge, not the package, decides the system.
        val didiText = """
            جديد DiDi
            157.70 ج.م.
            4.78 • نقدًا
            (10 د 2.6 كم) Saad Hussein
            (23 د 17.4 كم) Al Madboli As 5
            قبول
        """.trimIndent()
        val didiOffer = offer(RideProvider.DIDI, didiText)
        assertEquals(RideProviderSystem.DIDI, didiOffer.system)

        val plain = LiveOfferVerdictEngine.evaluate(didiOffer, LiveVerdictContextBuilder.build(baseInputs))
        val surge = SurgeContext(
            system = RideProviderSystem.DIDI,
            multiplierMin = 1.3,
            multiplierMax = 1.6,
            observedAtEpochMillis = 1_000L,
            areaLabel = "الكلابلات",
        )
        val surged = LiveOfferVerdictEngine.evaluate(
            didiOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(surge = surge)),
        )
        assertNotNull(surged.surgeNoteArabic)
        assertTrue(surged.surgeNoteArabic!!.contains("1.3"))
        assertEquals(plain.netEgp!!, surged.netEgp!!, 0.001)
        assertEquals(plain.netPerHourEgp!!, surged.netPerHourEgp!!, 0.001)

        // The same surge never labels an offer from another system.
        val wasalnyOffer = offer(RideProvider.DIDI, wasalnyText)
        val mismatched = LiveOfferVerdictEngine.evaluate(
            wasalnyOffer,
            LiveVerdictContextBuilder.build(baseInputs.copy(surge = surge)),
        )
        assertNull(mismatched.surgeNoteArabic)
    }

    @Test
    fun kilometerVetoFiresOnlyWhenTheTripOutrunsItsTimeShare() {
        val flexText = """
            طلبات المشاوير المتاحة
            جديد Flex
            201.80 ج.م.
            4.76 • نقدًا
            (7 د 2 كم) شجرة مريم
            (30 د 31.3 كم) معهد الصحابة
            قبول 201.80 ج.م.
            239 ج.م.
        """.trimIndent()
        val flexOffer = offer(RideProvider.DIDI, flexText)

        val tight = LiveVerdictContextBuilder.build(
            baseInputs.copy(remainingMinutes = 180.0, remainingKilometers = 40.0),
        )
        assertTrue(LiveOfferVerdictEngine.evaluate(flexOffer, tight).kilometerVeto)

        val roomy = LiveVerdictContextBuilder.build(
            baseInputs.copy(remainingMinutes = 400.0, remainingKilometers = 250.0),
        )
        assertFalse(LiveOfferVerdictEngine.evaluate(flexOffer, roomy).kilometerVeto)
    }

    @Test
    fun aMissingShiftBudgetLeavesTheVerdictStandingWithoutTheVeto() {
        val wasalnyOffer = offer(RideProvider.DIDI, wasalnyText)
        val noBudget = LiveVerdictContextBuilder.build(
            baseInputs.copy(remainingMinutes = null, remainingKilometers = null),
        )
        val verdict = LiveOfferVerdictEngine.evaluate(wasalnyOffer, noBudget)
        assertFalse(verdict.kilometerVeto)
        assertNull(verdict.distanceSharePercent)
        assertEquals(LiveVerdictAction.ACCEPT, verdict.action)
    }
}
