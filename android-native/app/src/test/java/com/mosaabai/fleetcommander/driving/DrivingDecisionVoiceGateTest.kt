package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.shift.ShiftDecisionCard
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingDecisionVoiceGateTest {
    private val now = 1_800_000_000_000L

    private fun card(
        recommendation: ShiftRecommendation = ShiftRecommendation.ACCEPT,
        offerId: String = "offer-1",
    ) = ShiftDecisionCard(
        offerId = offerId,
        recommendation = recommendation,
        headlineArabic = "اقبل",
        explanationArabic = "التقدير يحقق حدود الربحية.",
        netEgp = 120.0,
        netPerHourEgp = 180.0,
        netPerKmEgp = 20.0,
        totalDistanceKm = 6.0,
        missingFields = emptyList(),
        invalidFields = emptyList(),
        provenance = emptyMap(),
    )

    private fun input(
        phase: DrivingPhase = DrivingPhase.SEARCHING_EMPTY,
        speed: Double? = 30.0,
        fixAt: Long? = now - 1_000L,
        offerAt: Long? = now - 2_000L,
        offerId: String? = "offer-1",
        currentCard: ShiftDecisionCard? = card(),
        voiceEnabled: Boolean = true,
        timestamp: Long = now,
    ) = DrivingOfferVoiceInput(
        phase = phase,
        speedKmh = speed,
        lastLocationFixEpochMillis = fixAt,
        offerId = offerId,
        offerReceivedAtEpochMillis = offerAt,
        nowEpochMillis = timestamp,
        voiceEnabled = voiceEnabled,
        decision = currentCard,
    )

    @Test
    fun speaksFreshOfferOnceWhenSearchingAndMoving() {
        val gate = DrivingDecisionVoiceGate()
        val message = gate.nextMessage(input())

        assertNotNull(message)
        assertTrue(message!!.contains("القرار لك"))
        assertNull(gate.nextMessage(input(timestamp = now + 21_000L)))
    }

    @Test
    fun doesNotSpeakDuringPickupApproachOrPassengerTrip() {
        val gate = DrivingDecisionVoiceGate()
        assertNull(gate.nextMessage(input(phase = DrivingPhase.APPROACHING_PICKUP_UNPAID)))
        assertNull(gate.nextMessage(input(phase = DrivingPhase.PASSENGER_ONBOARD)))
    }

    @Test
    fun doesNotSpeakWhenStationaryOrSpeedIsUnknown() {
        val gate = DrivingDecisionVoiceGate()
        assertNull(gate.nextMessage(input(speed = 0.0)))
        assertNull(gate.nextMessage(input(speed = null)))
    }

    @Test
    fun suppressesStaleOrFutureTelemetryAndOffers() {
        val gate = DrivingDecisionVoiceGate()
        assertNull(gate.nextMessage(input(fixAt = now - 31_000L)))
        assertNull(gate.nextMessage(input(fixAt = now + 1L)))
        assertNull(gate.nextMessage(input(offerAt = now - 120_001L)))
        assertNull(gate.nextMessage(input(offerAt = now + 1L)))
    }

    @Test
    fun suppressesIncompleteOrMismatchedDecisionCards() {
        val gate = DrivingDecisionVoiceGate()
        assertNull(gate.nextMessage(input(currentCard = null)))
        assertNull(gate.nextMessage(input(currentCard = card(ShiftRecommendation.NEEDS_DATA))))
        assertNull(gate.nextMessage(input(currentCard = card(offerId = "older-offer"))))
    }

    @Test
    fun cooldownAllowsLaterDifferentOfferAndUpdatedRecommendation() {
        val gate = DrivingDecisionVoiceGate()
        assertNotNull(gate.nextMessage(input()))
        assertNull(gate.nextMessage(input(offerId = "offer-2", currentCard = card(offerId = "offer-2"), timestamp = now + 5_000L)))
        assertNotNull(gate.nextMessage(input(
            offerId = "offer-2",
            currentCard = card(ShiftRecommendation.SKIP, "offer-2"),
            timestamp = now + 21_000L,
        )))
    }

    @Test
    fun respectsVoiceSettingAndDriverConfirmationBoundary() {
        val gate = DrivingDecisionVoiceGate()
        assertNull(gate.nextMessage(input(voiceEnabled = false)))
        val unsafeCard = card().copy(requiresDriverConfirmation = false)
        assertNull(gate.nextMessage(input(currentCard = unsafeCard)))
        val actionCard = card().copy(automaticRideActionPerformed = true)
        assertNull(gate.nextMessage(input(currentCard = actionCard)))
    }
}
