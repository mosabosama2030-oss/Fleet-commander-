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
 * Verdicts for the driver's own offers, using the figures he confirmed:
 * fuel 1.5 EGP/km (gas-first), shift goal 1000 net over 8 hours plus the 500
 * shift rent, so the net-per-hour target is 187.5.
 */
class LiveOfferVerdictEngineTest {

    private val context = LiveVerdictContext(
        blendedFuelCostEgpPerKm = 1.5,
        maintenanceCostEgpPerKm = 0.0,
        otherCostEgp = 0.0,
        targetNetPerHourEgp = 187.5,
        targetNetPerKmEgp = 5.0,
    )

    private fun wasalny(text: String) = RideOfferParser.parseAll(
        provider = RideProvider.DIDI,
        title = null,
        body = text,
        receivedAtEpochMillis = 1_000L,
        stableId = "screen",
        screenContext = true,
    )

    private fun uber(text: String) = RideOfferParser.parse(
        provider = RideProvider.UBER,
        title = null,
        body = text,
        receivedAtEpochMillis = 1_000L,
        stableId = "screen",
        screenContext = true,
    )

    private val wasalny7620 = """
        Wasalny · نقدًا
        76.20 ج.م.
        شامل رسوم الخدمة
        عمولة 8.00%
        4.88
        3 د (240 م)
        10 محمد سلام، العزب، قسم المطرية، محافظة القاهرة، مصر
        13 د (4.6 كم)
        صيدلية د/ هاني و نيس
    """.trimIndent()

    private val uber100 = """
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

    private val flexList = """
        طلبات المشاوير المتاحة
        جديد Flex
        201.80 ج.م.
        4.76 • نقدًا
        (7 د 2 كم) شجرة مريم
        (30 د 31.3 كم) معهد الصحابة
        قبول 201.80 ج.م.
        217 ج.م.
        225 ج.م.
        239 ج.م.
    """.trimIndent()

    private val wasalny3390 = """
        Wasalny · نقدًا
        33.90 ج.م.
        عمولة 8.00%
        4.60
        8 د (3.2 كم) البنك الاهلي
        3 د (1.6 كم) ميدان الاميرية
    """.trimIndent()

    @Test
    fun wasalnySmallOfferClearsTheHourlyTarget() {
        val offer = wasalny(wasalny7620).single()
        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        assertEquals(LiveVerdictAction.ACCEPT, verdict.action)
        assertEquals("خد", verdict.headlineArabic)
        assertEquals(235.71, verdict.netPerHourEgp!!, 0.05)
        assertEquals(12.98, verdict.netPerKmEgp!!, 0.02)
        assertEquals(4.84, verdict.totalDistanceKm!!, 0.01)
        assertEquals(16.0, verdict.totalMinutes!!, 0.01)
        assertEquals(CommissionSource.ON_SCREEN, verdict.commissionSource)
        assertEquals(8.0, verdict.commissionPercentUsed!!, 0.001)
    }

    @Test
    fun uberFareIsPayoutAfterFeesAndNoCommissionIsDeducted() {
        val offer = uber(uber100)
        assertNotNull(offer)
        val verdict = LiveOfferVerdictEngine.evaluate(offer!!, context)
        assertEquals(LiveVerdictAction.ACCEPT, verdict.action)
        assertEquals(210.42, verdict.netPerHourEgp!!, 0.05)
        assertEquals(6.20, verdict.netPerKmEgp!!, 0.02)
        assertEquals(13.0, verdict.totalDistanceKm!!, 0.01)
        assertEquals(RideProviderSystem.UBER, offer.system)
    }

    @Test
    fun flexCardWithoutPrintedCommissionIsMarkedAsAssumed() {
        val offer = wasalny(flexList).first()
        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        assertEquals(LiveVerdictAction.ACCEPT, verdict.action)
        assertEquals(CommissionSource.PLATFORM_RATE, verdict.commissionSource)
        assertEquals(8.0, verdict.commissionPercentUsed!!, 0.001)
        assertEquals(220.07, verdict.netPerHourEgp!!, 0.05)
        assertTrue(verdict.reasonArabic.contains("سعر منصة"))
    }

    @Test
    fun longTripIsVetoedWhenItEatsTheRemainingKilometers() {
        val offer = wasalny(flexList).first()
        val tight = context.copy(remainingShiftMinutes = 180.0, remainingShiftKilometers = 40.0)
        val verdict = LiveOfferVerdictEngine.evaluate(offer, tight)
        assertEquals(LiveVerdictAction.WAIT, verdict.action)
        assertTrue(verdict.kilometerVeto)
        assertTrue(verdict.distanceSharePercent!! > 80.0)
        assertTrue(verdict.timeSharePercent!! < 25.0)
    }

    @Test
    fun longTripPassesWhenTheKilometerBudgetIsStillWide() {
        val offer = wasalny(flexList).first()
        val roomy = context.copy(remainingShiftMinutes = 400.0, remainingShiftKilometers = 250.0)
        val verdict = LiveOfferVerdictEngine.evaluate(offer, roomy)
        assertEquals(LiveVerdictAction.ACCEPT, verdict.action)
        assertFalse(verdict.kilometerVeto)
    }

    @Test
    fun bidSuggestionIsTheLowestBidThatClearsBothMetrics() {
        val offer = wasalny(flexList).first()
        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        assertEquals(239.0, verdict.suggestedBidEgp!!, 0.001)
    }

    @Test
    fun weakOfferWaitsInsteadOfBeingAccepted() {
        val offer = wasalny(wasalny3390).single()
        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        assertEquals(LiveVerdictAction.WAIT, verdict.action)
        assertEquals("استنى", verdict.headlineArabic)
        assertEquals(130.83, verdict.netPerHourEgp!!, 0.05)
    }

    @Test
    fun missingDurationsBlockTheVerdictInsteadOfGuessing() {
        val partial = wasalny(wasalny7620).single().copy(
            pickupEtaMinutes = null,
            tripDurationMinutes = null,
        )
        val verdict = LiveOfferVerdictEngine.evaluate(partial, context)
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        assertEquals("مش متأكد", verdict.headlineArabic)
        assertTrue(verdict.missingInputs.contains("tripDurationMinutes"))
        assertNull(verdict.netEgp)
    }

    @Test
    fun missingFuelCostBlocksTheVerdict() {
        val offer = wasalny(wasalny7620).single()
        val verdict = LiveOfferVerdictEngine.evaluate(
            offer,
            context.copy(blendedFuelCostEgpPerKm = null),
        )
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        assertTrue(verdict.missingInputs.contains("fuelCostEgpPerKm"))
    }

    @Test
    fun anOfferWithoutAPriceSaysThereIsNoVerdictInsteadOfNothing() {
        val offer = uber(
            """
            4 د (1.2 كم)
            11 د (5.4 كم)
            قبول
            """.trimIndent(),
        )
        assertNull(offer?.fareAmount)
        val verdict = LiveOfferVerdictEngine.evaluate(requireNotNull(offer), context)
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        assertEquals("مفيش حكم", verdict.headlineArabic)
        assertTrue(verdict.reasonArabic.contains("السعر مش ظاهر"))
        assertEquals(listOf("fareEgp"), verdict.missingInputs)
    }
}
