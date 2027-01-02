package com.mosaabai.fleetcommander.notifications

import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictAction
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import com.mosaabai.fleetcommander.shift.OfferVerdictFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fallback verdict for an offer that arrived as a notification while the
 * driver was in another app.
 *
 * The rule under test is the one the driver asked for: read what the
 * notification printed, judge on that, say it came from a notification, and
 * never fill a gap. A verdict built on part of the offer may only be a verdict
 * that holds whatever the missing numbers are.
 */
class NotificationOfferFallbackTest {

    private val now = 1_700_000_000_000L

    private val context = LiveVerdictContext(
        blendedFuelCostEgpPerKm = 1.5,
        maintenanceCostEgpPerKm = 0.5,
        otherCostEgp = 0.0,
        targetNetPerHourEgp = 187.5,
        targetNetPerKmEgp = 5.0,
    )

    private fun notificationOffer(
        fare: Double? = 45.0,
        currency: String? = "EGP",
        provider: RideProvider = RideProvider.UBER,
        system: RideProviderSystem = RideProviderSystem.UBER,
        pickupEta: Double? = null,
        pickupKm: Double? = null,
        tripMinutes: Double? = null,
        tripKm: Double? = null,
        receivedAt: Long = now,
        id: String = NotificationOfferSource.idFor("fingerprint"),
    ) = RideOfferEvent(
        id = id,
        provider = provider,
        sourcePackage = provider.packageName,
        receivedAtEpochMillis = receivedAt,
        fareAmount = fare,
        currency = currency,
        distanceKm = tripKm,
        distanceMeaning = if (tripKm == null) RideDistanceMeaning.UNKNOWN else RideDistanceMeaning.TRIP,
        pickup = null,
        destination = null,
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
        system = system,
        pickupEtaMinutes = pickupEta,
        pickupDistanceKm = pickupKm,
        tripDurationMinutes = tripMinutes,
        tripDistanceKm = tripKm,
    )

    private fun verdictOf(
        offer: RideOfferEvent,
        context: LiveVerdictContext = this.context,
        at: Long = now,
    ): NotificationOfferVerdict {
        val outcome = NotificationOfferFallback.evaluate(offer, context, at)
        assertTrue("expected a verdict for a fresh notification offer", outcome is NotificationVerdictOutcome.Verdict)
        return (outcome as NotificationVerdictOutcome.Verdict).verdict
    }

    @Test
    fun aScreenOfferIsLeftToTheScreenPath() {
        val screen = notificationOffer(id = "screen-abc123")
        assertEquals(
            NotificationVerdictOutcome.NotFromNotification,
            NotificationOfferFallback.evaluate(screen, context, now),
        )
    }

    @Test
    fun aReplayedNotificationThatIsNoLongerAnOfferGetsNoVerdict() {
        val old = notificationOffer(fare = 45.0, receivedAt = now - 120_000L)
        assertEquals(NotificationVerdictOutcome.Expired, NotificationOfferFallback.evaluate(old, context, now))
    }

    @Test
    fun aNotificationWithoutAFareIsNotGuessed() {
        val verdict = verdictOf(notificationOffer(fare = null))
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        assertEquals("مش متأكد", verdict.card.headlineArabic)
        assertTrue(verdict.missing.contains("fareEgp"))
        assertTrue(verdict.card.reasonArabic.startsWith(NotificationOfferFallback.PARTIAL_TAG))
        assertNull(verdict.bestCaseNetPerHourEgp)
    }

    @Test
    fun aFareInAnotherCurrencyIsNotConverted() {
        val verdict = verdictOf(notificationOffer(fare = 45.0, currency = "USD"))
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        assertTrue(verdict.missing.contains("fareEgp"))
    }

    @Test
    fun aFareAndThePickupMinutesThatCannotReachTheTargetWait() {
        val verdict = verdictOf(notificationOffer(fare = 12.0, pickupEta = 6.0))
        assertEquals(LiveVerdictAction.WAIT, verdict.action)
        assertEquals("استنى", verdict.card.headlineArabic)
        assertEquals(120.0, verdict.bestCaseNetPerHourEgp!!, 0.01)
        assertTrue(verdict.bestCase)
        assertTrue(verdict.card.numbersArabic.contains("أقصى"))
        assertTrue(verdict.card.reasonArabic.contains("أقل من هدفك"))
    }

    @Test
    fun aFareThatCannotCoverTheKnownCostIsSkipped() {
        val verdict = verdictOf(
            notificationOffer(fare = 10.0, pickupKm = 3.1),
            context.copy(maintenanceCostEgpPerKm = 2.0),
        )
        assertEquals(LiveVerdictAction.SKIP, verdict.action)
        assertEquals("سيب", verdict.card.headlineArabic)
        assertTrue(verdict.bestCaseNetEgp!! < 0.0)
        assertTrue(verdict.card.reasonArabic.contains("قبل خصم عمولة المنصة"))
    }

    @Test
    fun anUnprofitableOfferIsSkippedEvenWithoutATarget() {
        val verdict = verdictOf(
            notificationOffer(fare = 10.0, pickupKm = 3.1),
            context.copy(maintenanceCostEgpPerKm = 2.0, targetNetPerHourEgp = null),
        )
        assertEquals(LiveVerdictAction.SKIP, verdict.action)
    }

    @Test
    fun aFareAloneNamesTheLegsItIsMissing() {
        val verdict = verdictOf(notificationOffer(fare = 45.0))
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        assertEquals(
            listOf("pickupDistanceKm", "tripDistanceKm", "pickupEtaMinutes", "tripDurationMinutes"),
            verdict.missing,
        )
        assertNull(verdict.bestCaseNetPerHourEgp)
        assertNull(verdict.requiredPayoutEgp)
        assertTrue(verdict.card.reasonArabic.contains("دقايق الاستلام"))
    }

    @Test
    fun anOfferThatCouldClearTheTargetIsStillNotAcceptedFromAPartialNotification() {
        val verdict = verdictOf(notificationOffer(fare = 45.0, pickupEta = 6.0))
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        // 187.5 EGP/hour for the 6 minutes the notification printed.
        assertEquals(18.75, verdict.requiredPayoutEgp!!, 0.01)
        assertTrue(verdict.card.numbersArabic.contains("محتاج"))
        assertTrue(verdict.card.reasonArabic.contains("مش هأكد قبول"))
    }

    @Test
    fun aMissingVehicleCostStopsTheVerdictWithItsOwnName() {
        val verdict = verdictOf(
            notificationOffer(fare = 45.0, pickupEta = 6.0),
            context.copy(blendedFuelCostEgpPerKm = null),
        )
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        assertTrue(verdict.missing.contains("fuelCostEgpPerKm"))
    }

    @Test
    fun aMissingTargetStopsTheVerdictWhenTheOfferCouldBeProfitable() {
        val verdict = verdictOf(
            notificationOffer(fare = 45.0, pickupEta = 6.0),
            context.copy(targetNetPerHourEgp = null),
        )
        assertEquals(LiveVerdictAction.NEEDS_DATA, verdict.action)
        assertTrue(verdict.missing.contains("targetNetPerHourEgp"))
    }

    @Test
    fun aCompleteNotificationGetsTheFullVerdictAndSaysTheDataWasComplete() {
        val offer = notificationOffer(
            fare = 100.16,
            pickupEta = 6.0,
            pickupKm = 3.1,
            tripMinutes = 17.0,
            tripKm = 9.9,
        )
        val verdict = verdictOf(offer)
        val engine = LiveOfferVerdictEngine.evaluate(offer, context)
        val formatted = OfferVerdictFormatter.format(engine, offerId = offer.id)

        assertEquals(engine.action, verdict.action)
        assertEquals(NotificationVerdictCompleteness.FULL, verdict.completeness)
        assertFalse(verdict.bestCase)
        assertEquals(formatted.numbersArabic, verdict.card.numbersArabic)
        assertTrue(verdict.card.reasonArabic.startsWith(NotificationOfferFallback.FULL_TAG))
        assertTrue(verdict.card.reasonArabic.endsWith(engine.reasonArabic))
    }

    @Test
    fun completeLegsWithoutAFareStillCountAsAPartialNotification() {
        val offer = notificationOffer(
            fare = null,
            pickupEta = 6.0,
            pickupKm = 3.1,
            tripMinutes = 17.0,
            tripKm = 9.9,
        )
        val verdict = verdictOf(offer)
        assertEquals(NotificationVerdictCompleteness.PARTIAL, verdict.completeness)
        assertTrue(verdict.missing.contains("fareEgp"))
    }

    @Test
    fun aRealNotificationTextReachesAFullVerdictThroughThePipeline() {
        val title = "طلب مشوار جديد"
        val body = """
            100.16 ج.م.
            على بعد 6 د (3.1 كم)
            مشوار لمدة 17 د (لمسافة 9.9 كم)
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            provider = RideProvider.UBER,
            title = title,
            body = body,
            receivedAtEpochMillis = now,
            stableId = NotificationOfferSource.idFor("pipeline"),
        )
        assertNotNull(parsed)
        val offer = NotificationOfferTimeFacts.enrich(parsed!!, title, body)
        assertTrue(offer.hasCompleteLegs)

        val verdict = verdictOf(offer)
        assertEquals(NotificationVerdictCompleteness.FULL, verdict.completeness)
        assertEquals(LiveOfferVerdictEngine.evaluate(offer, context).action, verdict.action)
        assertTrue(NotificationOfferSource.isNotificationSourced(offer))
    }

    @Test
    fun aNotificationThatPrintsOnlyItsMinutesStillReachesAVerdict() {
        val title = "عرض رحلة جديدة"
        val body = "12.00 ج.م. · على بعد 6 د"
        val parsed = RideOfferParser.parse(
            provider = RideProvider.DIDI,
            title = title,
            body = body,
            receivedAtEpochMillis = now,
            stableId = NotificationOfferSource.idFor("minutes-only"),
        )
        assertNotNull(parsed)
        val offer = NotificationOfferTimeFacts.enrich(parsed!!, title, body)
        assertFalse(offer.hasCompleteLegs)

        val verdict = verdictOf(offer)
        assertEquals(LiveVerdictAction.WAIT, verdict.action)
        assertTrue(verdict.card.reasonArabic.startsWith(NotificationOfferFallback.PARTIAL_TAG))
    }

    @Test
    fun noPartialNotificationIsEverAccepted() {
        val partials = listOf(
            notificationOffer(fare = 12.0, pickupEta = 6.0),
            notificationOffer(fare = 45.0, pickupEta = 6.0),
            notificationOffer(fare = 45.0),
            notificationOffer(fare = 45.0, pickupKm = 3.1),
            notificationOffer(fare = 45.0, tripMinutes = 17.0),
            notificationOffer(fare = 45.0, pickupEta = 6.0, tripMinutes = 17.0),
            notificationOffer(fare = 500.0, pickupEta = 30.0),
            notificationOffer(fare = 500.0, pickupKm = 20.0),
        )
        partials.forEach { offer ->
            val verdict = verdictOf(offer)
            assertFalse(
                "a partial notification must never be accepted: " + offer,
                verdict.action == LiveVerdictAction.ACCEPT,
            )
        }
    }

    @Test
    fun everyCardCarriesItsSourceTag() {
        val offers = listOf(
            notificationOffer(fare = null),
            notificationOffer(fare = 12.0, pickupEta = 6.0),
            notificationOffer(fare = 10.0, pickupKm = 3.1),
            notificationOffer(fare = 45.0),
        )
        offers.forEach { offer ->
            val card = verdictOf(offer, context.copy(maintenanceCostEgpPerKm = 2.0)).card
            assertTrue(
                card.reasonArabic,
                card.reasonArabic.startsWith(NotificationOfferFallback.PARTIAL_TAG),
            )
        }
    }

    @Test
    fun theWordsAndColoursMatchTheScreenFormatter() {
        val accepted = notificationOffer(fare = 100.16, pickupEta = 6.0, pickupKm = 3.1, tripMinutes = 17.0, tripKm = 9.9)
        val waited = notificationOffer(fare = 30.0, pickupEta = 2.0, pickupKm = 1.0, tripMinutes = 10.0, tripKm = 5.0)
        val skipped = notificationOffer(fare = 10.0, pickupEta = 2.0, pickupKm = 1.0, tripMinutes = 10.0, tripKm = 5.0)

        val partialWaited = notificationOffer(fare = 12.0, pickupEta = 6.0)
        val partialSkipped = notificationOffer(fare = 10.0, pickupKm = 3.1)

        assertSameWords(waited, partialWaited, context)
        assertSameWords(
            skipped,
            partialSkipped,
            context.copy(maintenanceCostEgpPerKm = 2.0),
        )
        assertSameWords(accepted, accepted, context)
    }

    private fun assertSameWords(
        screenOffer: RideOfferEvent,
        partialOffer: RideOfferEvent,
        context: LiveVerdictContext,
    ) {
        val engineCard = OfferVerdictFormatter.format(
            LiveOfferVerdictEngine.evaluate(screenOffer, context),
            offerId = screenOffer.id,
        )
        val partialCard = verdictOf(partialOffer, context).card
        assertEquals(engineCard.headlineArabic, partialCard.headlineArabic)
        assertEquals(engineCard.accent, partialCard.accent)
    }
}
