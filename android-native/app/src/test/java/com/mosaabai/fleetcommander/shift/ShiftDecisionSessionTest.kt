package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftDecisionSessionTest {

    private val session = ShiftDecisionSession()

    private fun <T> sourced(
        value: T?,
        source: ShiftInputSource? = if (value == null) null else ShiftInputSource.MANUAL_ENTRY
    ) = SourcedValue(value, source)

    private fun notification(
        id: String = "offer-1",
        fare: Double = 200.0,
        distance: Double = 8.0
    ) = NotificationRideOfferFacts(
        offerId = sourced(id, ShiftInputSource.NOTIFICATION),
        fareEgp = sourced(fare, ShiftInputSource.NOTIFICATION),
        singleDistanceKm = sourced(distance, ShiftInputSource.NOTIFICATION),
        distanceMeaning = sourced(
            OfferDistanceMeaning.PAID_TRIP,
            ShiftInputSource.NOTIFICATION
        ),
        estimatedDurationMinutes = sourced(60.0, ShiftInputSource.NOTIFICATION)
    )

    private fun operations(
        emptyReturnKm: Double = 0.0,
        emptyReturnMinutes: Double? = 0.0,
        otherCostEgp: Double = 0.0
    ) = ShiftOperationalFacts(
        fareManualOverrideEgp = sourced(null),
        fareBasis = sourced(
            ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
        ),
        commissionPercent = sourced(null),
        pickupDistanceManualKm = sourced(2.0),
        tripDistanceManualKm = sourced(null),
        emptyReturnDistanceKm = sourced(emptyReturnKm),
        emptyReturnDurationMinutes = sourced(emptyReturnMinutes),
        pickupApproachDurationMinutes = sourced(5.0),
        durationManualMinutes = sourced(null),
        fuelConsumptionLitersPer100Km = sourced(
            10.0,
            ShiftInputSource.VEHICLE_PROFILE
        ),
        fuelPriceEgpPerLiter = sourced(20.0, ShiftInputSource.VEHICLE_PROFILE),
        maintenanceCostEgpPerKm = sourced(1.0, ShiftInputSource.VEHICLE_PROFILE),
        otherCostEgp = sourced(otherCostEgp),
        minimumNetPerHourEgp = sourced(150.0, ShiftInputSource.VEHICLE_PROFILE),
        minimumNetPerKmEgp = sourced(15.0, ShiftInputSource.VEHICLE_PROFILE)
    )

    @Test
    fun receivingAnOfferProducesAnActiveDecisionCard() {
        val result = session.onOfferReceived(
            notification(),
            operations(),
            receivedAtEpochMillis = 1234L
        )

        assertEquals(ShiftSessionStatus.ACTIVE, result.status)
        assertEquals("offer-1", result.offerId)
        assertEquals(1234L, result.receivedAtEpochMillis)
        assertEquals(ShiftRecommendation.ACCEPT, result.decisionCard!!.recommendation)
        assertEquals(result, session.currentState())
    }

    @Test
    fun identicalOfferDeliveryIsIdempotent() {
        val first = session.onOfferReceived(notification(), operations(), 1000L)
        val duplicate = session.onOfferReceived(notification(), operations(), 2000L)

        assertSame(first, duplicate)
        assertEquals(1L, duplicate.revision)
        assertEquals(1000L, duplicate.receivedAtEpochMillis)
    }

    @Test
    fun aNewOfferReplacesThePreviousOfferAndAdvancesRevision() {
        session.onOfferReceived(notification("offer-1"), operations(), 1000L)
        val second = session.onOfferReceived(
            notification("offer-2", fare = 250.0),
            operations(),
            2000L
        )

        assertEquals("offer-2", second.offerId)
        assertEquals(2L, second.revision)
        assertEquals(2000L, second.receivedAtEpochMillis)
    }

    @Test
    fun changingOperatingFactsRecalculatesTheActiveOffer() {
        val initial = session.onOfferReceived(notification(), operations(), 1000L)
        val updated = session.onOperatingFactsChanged(
            operations(emptyReturnKm = 10.0, otherCostEgp = 20.0)
        )

        assertEquals(initial.revision + 1L, updated.revision)
        assertEquals(ShiftRecommendation.WAIT, updated.decisionCard!!.recommendation)
        assertEquals("offer-1", updated.offerId)
    }

    @Test
    fun changingEmptyReturnTimeRecalculatesTheActiveOfferUsingFullCycle() {
        val initial = session.onOfferReceived(notification(), operations(), 1000L)
        val updated = session.onOperatingFactsChanged(
            operations(emptyReturnMinutes = 15.0),
        )

        assertEquals(initial.revision + 1L, updated.revision)
        assertEquals(170.0, updated.decisionCard!!.netEgp!!, 0.0001)
        assertEquals(127.5, updated.decisionCard.netPerHourEgp!!, 0.0001)
        assertEquals(ShiftRecommendation.WAIT, updated.decisionCard.recommendation)
    }

    @Test
    fun missingEmptyReturnTimeKeepsLiveOfferDecisionBlocked() {
        val result = session.onOfferReceived(
            notification(),
            operations(emptyReturnMinutes = null),
            receivedAtEpochMillis = 1000L,
        )

        assertEquals(ShiftRecommendation.NEEDS_DATA, result.decisionCard!!.recommendation)
        assertTrue(result.decisionCard.missingFields.contains("emptyReturnDurationMinutes"))
        assertNull(result.decisionCard.netEgp)
    }

    @Test
    fun staleDismissalCannotDismissANewerOffer() {
        session.onOfferReceived(notification("offer-1"), operations(), 1000L)
        session.onOfferReceived(notification("offer-2"), operations(), 2000L)

        val result = session.dismissCurrentOffer("offer-1")

        assertEquals(ShiftSessionStatus.ACTIVE, result.status)
        assertEquals("offer-2", result.offerId)
        assertEquals(2L, result.revision)
    }

    @Test
    fun matchingDismissalIsUiOnlyAndDoesNotPerformARideAction() {
        session.onOfferReceived(notification(), operations(), 1000L)

        val result = session.dismissCurrentOffer("offer-1")

        assertEquals(ShiftSessionStatus.DISMISSED, result.status)
        assertEquals(ShiftRecommendation.ACCEPT, result.decisionCard!!.recommendation)
        assertTrue(result.decisionCard.requiresDriverConfirmation)
        assertFalse(result.decisionCard.automaticRideActionPerformed)
    }

    @Test
    fun clearRemovesOfferAndDecisionFromMemory() {
        session.onOfferReceived(notification(), operations(), 1000L)

        val result = session.clear()

        assertEquals(ShiftSessionStatus.EMPTY, result.status)
        assertNull(result.offerId)
        assertNull(result.receivedAtEpochMillis)
        assertNull(result.decisionCard)
        assertNull(session.currentState().decisionCard)
    }

    @Test
    fun invalidTimestampIsRejected() {
        var rejected = false
        try {
            session.onOfferReceived(notification(), operations(), -1L)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }

        assertTrue(rejected)
        assertEquals(ShiftSessionStatus.EMPTY, session.currentState().status)
    }

    @Test
    fun dismissedSessionDoesNotReopenWhenVehicleInputsChange() {
        session.onOfferReceived(notification(), operations(), 1000L)
        session.dismissCurrentOffer("offer-1")

        val dismissed = session.currentState()
        val result = session.onOperatingFactsChanged(operations(emptyReturnKm = 5.0))

        assertSame(dismissed, result)
        assertEquals(ShiftSessionStatus.DISMISSED, result.status)
    }
}
