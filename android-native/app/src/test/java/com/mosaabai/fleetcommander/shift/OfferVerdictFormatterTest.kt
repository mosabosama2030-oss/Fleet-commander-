package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideOfferParser
import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The three lines the overlay shows, and nothing more. */
class OfferVerdictFormatterTest {

    private val text = """
        Wasalny · نقدًا
        76.20 ج.م.
        عمولة 8.00%
        4.88
        3 د (240 م)
        10 محمد سلام
        13 د (4.6 كم)
    """.trimIndent()

    private fun verdict(): LiveOfferVerdict {
        val offer = requireNotNull(
            RideOfferParser.parse(
                provider = RideProvider.DIDI,
                title = null,
                body = text,
                receivedAtEpochMillis = 1_000L,
                stableId = "s",
                screenContext = true,
            ),
        )
        return LiveOfferVerdictEngine.evaluate(
            offer,
            LiveVerdictContextBuilder.build(
                LiveVerdictInputs(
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
                ),
            ),
        )
    }

    @Test
    fun acceptedOfferBecomesOneGreenWordAndTwoNumbers() {
        val card = OfferVerdictFormatter.format(verdict(), offerId = "offer-1")
        assertEquals("خد", card.headlineArabic)
        assertEquals(VerdictAccent.GREEN, card.accent)
        assertTrue(card.isActionable)
        assertTrue(card.numbersArabic.contains("ج/ساعة"))
        assertTrue(card.numbersArabic.contains("ج/كم"))
        assertEquals("offer-1", card.offerId)
        assertEquals(6, card.ttlSeconds)
    }

    @Test
    fun needsDataIsGreyAndNotActionable() {
        val unknown = LiveOfferVerdict(
            action = LiveVerdictAction.NEEDS_DATA,
            headlineArabic = "مش متأكد",
            reasonArabic = "بيانات ناقصة",
            missingInputs = listOf("tripDurationMinutes"),
        )
        val card = OfferVerdictFormatter.format(unknown, offerId = "offer-2")
        assertEquals(VerdictAccent.GREY, card.accent)
        assertFalse(card.isActionable)
        assertEquals("—", card.numbersArabic)
    }

    @Test
    fun ttlStaysInsideTheReadableWindow() {
        val card = OfferVerdictFormatter.format(verdict(), offerId = "x", ttlSeconds = 60)
        assertEquals(15, card.ttlSeconds)
        val tooShort = OfferVerdictFormatter.format(verdict(), offerId = "x", ttlSeconds = 1)
        assertEquals(3, tooShort.ttlSeconds)
    }
}
