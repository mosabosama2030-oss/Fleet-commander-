package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftDecisionCoordinatorTest {

    private val coordinator = ShiftDecisionCoordinator()

    private fun value(number: Double, source: ShiftInputSource = ShiftInputSource.MANUAL_ENTRY) =
        SourcedValue(number, source)

    private fun offer(
        fareBasis: ShiftFareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
        tripDistance: SourcedValue<Double> = value(8.0, ShiftInputSource.NOTIFICATION),
        duration: SourcedValue<Double> = value(60.0, ShiftInputSource.NOTIFICATION)
    ) = ShiftOfferCandidate(
        offerId = "offer-123",
        provider = ShiftOfferProvider.UBER,
        receivedAtEpochMillis = 1_800_000_000_000L,
        fareEgp = value(200.0, ShiftInputSource.NOTIFICATION),
        fareBasis = SourcedValue(fareBasis, ShiftInputSource.MANUAL_ENTRY),
        commissionPercent = SourcedValue(null, null),
        pickupDistanceKm = value(2.0, ShiftInputSource.NOTIFICATION),
        tripDistanceKm = tripDistance,
        totalDurationMinutes = duration
    )

    private fun context(
        returnDistance: SourcedValue<Double> = value(0.0),
        commissionIndependent: Boolean = true
    ) = ShiftOperatingContext(
        emptyReturnDistanceKm = returnDistance,
        fuelConsumptionLitersPer100Km = value(10.0, ShiftInputSource.VEHICLE_PROFILE),
        fuelPriceEgpPerLiter = value(20.0),
        maintenanceCostEgpPerKm = value(1.0, ShiftInputSource.VEHICLE_PROFILE),
        otherCostEgp = value(0.0),
        minimumNetPerHourEgp = value(150.0, ShiftInputSource.VEHICLE_PROFILE),
        minimumNetPerKmEgp = value(15.0, ShiftInputSource.VEHICLE_PROFILE)
    )

    @Test
    fun coordinatesNotificationFactsAndVehicleContextIntoAnAcceptAssessment() {
        val card = coordinator.evaluate(offer(), context())

        assertEquals("offer-123", card.offerId)
        assertEquals(ShiftOfferProvider.UBER, card.provider)
        assertEquals(ShiftRecommendation.ACCEPT, card.assessment.recommendation)
        assertEquals("اقبل بعد مراجعة التفاصيل", card.actionLabelAr)
        assertTrue(card.driverConfirmationRequired)
    }

    @Test
    fun ambiguousOrMissingNotificationFactsBlockRecommendation() {
        val incompleteOffer = offer(
            tripDistance = SourcedValue(null, null),
            duration = SourcedValue(null, null)
        )

        val card = coordinator.evaluate(incompleteOffer, context())

        assertEquals(ShiftRecommendation.NEEDS_DATA, card.assessment.recommendation)
        assertTrue(card.assessment.missingFields.contains("tripDistanceKm"))
        assertTrue(card.assessment.missingFields.contains("totalDurationMinutes"))
        assertTrue(card.driverConfirmationRequired)
    }

    @Test
    fun unknownEmptyReturnDistanceCannotBecomeAnAcceptRecommendation() {
        val card = coordinator.evaluate(
            offer(),
            context(returnDistance = SourcedValue(null, null))
        )

        assertEquals(ShiftRecommendation.NEEDS_DATA, card.assessment.recommendation)
        assertTrue(card.assessment.missingFields.contains("emptyReturnDistanceKm"))
    }

    @Test
    fun grossFareStillRequiresAnExplicitCommissionValue() {
        val grossOffer = offer(fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE)

        val card = coordinator.evaluate(grossOffer, context())

        assertEquals(ShiftRecommendation.NEEDS_DATA, card.assessment.recommendation)
        assertTrue(card.assessment.missingFields.contains("commissionPercent"))
    }

    @Test
    fun invalidOfferMetadataFailsClosed() {
        val invalidOffer = offer().copy(offerId = "  ", receivedAtEpochMillis = 0L)

        val card = coordinator.evaluate(invalidOffer, context())

        assertEquals(ShiftDecisionStatus.INVALID_INPUT, card.assessment.status)
        assertEquals(ShiftRecommendation.INVALID_INPUT, card.assessment.recommendation)
        assertTrue(card.assessment.invalidFields.contains("offerId"))
        assertTrue(card.assessment.invalidFields.contains("receivedAtEpochMillis"))
    }

    @Test
    fun platformIdentityIsPreservedInDecisionCard() {
        val didiOffer = offer().copy(provider = ShiftOfferProvider.DIDI)

        val card = coordinator.evaluate(didiOffer, context())

        assertEquals(ShiftOfferProvider.DIDI, card.provider)
        assertEquals("offer-123", card.offerId)
    }
}
