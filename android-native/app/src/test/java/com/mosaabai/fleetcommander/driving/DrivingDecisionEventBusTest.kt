package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DrivingDecisionEventBusTest {
    @After fun clearBus() { DrivingDecisionEventBus.publish(null, null) }

    private fun offer() = RideOfferEvent(
        id = "active-1", provider = RideProvider.UBER, sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = 100_000L, fareAmount = 80.0, currency = "EGP", distanceKm = 4.0,
        distanceMeaning = RideDistanceMeaning.TRIP, pickup = null, destination = null,
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
    )

    private fun card(offerId: String) = ShiftDecisionCard(
        offerId = offerId, recommendation = ShiftRecommendation.ACCEPT, headlineArabic = "اقبل",
        explanationArabic = "مكتمل", netEgp = 50.0, netPerHourEgp = 100.0, netPerKmEgp = 12.5,
        totalDistanceKm = 4.0, missingFields = emptyList(), invalidFields = emptyList(),
        provenance = emptyMap(),
    )

    @Test fun matchingCardIsPublishedWithItsLiveOffer() {
        val event = offer()
        val assessment = card(event.id)
        DrivingDecisionEventBus.publish(event, assessment)
        val snapshot = DrivingDecisionEventBus.current.value
        assertNotNull(snapshot)
        assertEquals(event, snapshot?.offer)
        assertEquals(assessment, snapshot?.decision)
    }

    @Test fun mismatchedEconomicsCardIsNotAttachedToLiveOffer() {
        val event = offer()
        DrivingDecisionEventBus.publish(event, card("older-offer"))
        val snapshot = DrivingDecisionEventBus.current.value
        assertNotNull(snapshot)
        assertEquals(event.id, snapshot?.offer?.id)
        assertNull(snapshot?.decision)
    }

    @Test fun clearingOfferRemovesStoredOrExpiredSnapshot() {
        DrivingDecisionEventBus.publish(offer(), card("active-1"))
        DrivingDecisionEventBus.publish(null, null)
        assertNull(DrivingDecisionEventBus.current.value)
    }
}
