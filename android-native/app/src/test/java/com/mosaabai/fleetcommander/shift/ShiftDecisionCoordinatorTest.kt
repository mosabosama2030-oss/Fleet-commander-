package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftDecisionCoordinatorTest {

    private val coordinator = ShiftDecisionCoordinator()

    private fun <T> sourced(
        value: T?,
        source: ShiftInputSource? = if (value == null) null else ShiftInputSource.MANUAL_ENTRY
    ) = SourcedValue(value, source)

    private fun notification(
        distance: Double? = 8.0,
        meaning: OfferDistanceMeaning? = OfferDistanceMeaning.PAID_TRIP
    ) = NotificationRideOfferFacts(
        offerId = sourced("offer-123", ShiftInputSource.NOTIFICATION),
        fareEgp = sourced(200.0, ShiftInputSource.NOTIFICATION),
        singleDistanceKm = sourced(distance, if (distance == null) null else ShiftInputSource.NOTIFICATION),
        distanceMeaning = sourced(meaning, if (meaning == null) null else ShiftInputSource.NOTIFICATION),
        estimatedDurationMinutes = sourced(60.0, ShiftInputSource.NOTIFICATION)
    )

    private fun operations(
        fareOverride: SourcedValue<Double> = sourced(null),
        pickup: SourcedValue<Double> = sourced(2.0),
        trip: SourcedValue<Double> = sourced(null),
        emptyReturn: SourcedValue<Double> = sourced(0.0),
        returnDuration: SourcedValue<Double> = sourced(0.0),
        duration: SourcedValue<Double> = sourced(null),
        pickupDuration: SourcedValue<Double> = sourced(5.0),
    ) = ShiftOperationalFacts(
        fareManualOverrideEgp = fareOverride,
        fareBasis = sourced(ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE),
        commissionPercent = sourced(null),
        pickupDistanceManualKm = pickup,
        tripDistanceManualKm = trip,
        emptyReturnDistanceKm = emptyReturn,
        emptyReturnDurationMinutes = returnDuration,
        durationManualMinutes = duration,
        fuelConsumptionLitersPer100Km = sourced(10.0, ShiftInputSource.VEHICLE_PROFILE),
        fuelPriceEgpPerLiter = sourced(20.0, ShiftInputSource.VEHICLE_PROFILE),
        maintenanceCostEgpPerKm = sourced(1.0, ShiftInputSource.VEHICLE_PROFILE),
        otherCostEgp = sourced(0.0),
        minimumNetPerHourEgp = sourced(150.0, ShiftInputSource.VEHICLE_PROFILE),
        minimumNetPerKmEgp = sourced(15.0, ShiftInputSource.VEHICLE_PROFILE),
        pickupApproachDurationMinutes = pickupDuration
    )

    @Test
    fun combinesNotificationTripDistanceWithManualPickupDistance() {
        val result = coordinator.evaluate(notification(), operations())

        assertEquals(ShiftRecommendation.ACCEPT, result.recommendation)
        assertEquals(10.0, result.totalDistanceKm!!, 0.0001)
        assertEquals(ShiftInputSource.NOTIFICATION, result.provenance["tripDistanceKm"])
        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["pickupDistanceKm"])
    }

    @Test
    fun unknownNotificationDistanceMeaningIsNotUsedAsTripDistance() {
        val result = coordinator.evaluate(
            notification(meaning = OfferDistanceMeaning.UNKNOWN),
            operations()
        )

        assertEquals(ShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("tripDistanceKm"))
        assertNull(result.netEgp)
    }

    @Test
    fun manualTripDistanceOverridesNotificationDistance() {
        val result = coordinator.evaluate(
            notification(distance = 8.0),
            operations(trip = sourced(12.0))
        )

        assertEquals(14.0, result.totalDistanceKm!!, 0.0001)
        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["tripDistanceKm"])
    }

    @Test
    fun incompleteManualOverrideDoesNotFallBackToNotificationValue() {
        val incompleteOverride = SourcedValue<Double>(null, ShiftInputSource.MANUAL_ENTRY)
        val result = coordinator.evaluate(
            notification(),
            operations(trip = incompleteOverride)
        )

        assertEquals(ShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("tripDistanceKm"))
    }

    @Test
    fun completeDecisionCapturesSameEconomicsAndOfferTimeZone() {
        val card = coordinator.evaluate(notification(), operations())
        val snapshot = coordinator.captureSnapshot(
            notification = notification(),
            operations = operations(),
            provider = "UBER",
            capturedAtEpochMillis = 123_456L,
            zoneId = "882a107289fffff",
            waitBeforeRideMinutes = 8.5,
        )

        assertEquals(ShiftRecommendation.ACCEPT, card.recommendation)
        assertEquals(ShiftRecommendation.ACCEPT, snapshot?.recommendation)
        assertEquals(card.netEgp, snapshot?.estimatedNetEgp)
        assertEquals(card.totalDistanceKm, snapshot?.totalDistanceKm)
        assertEquals("882a107289fffff", snapshot?.zoneId)
        assertEquals(8.5, snapshot?.waitBeforeRideMinutes!!, 0.0001)
        assertEquals(123_456L, snapshot.capturedAtEpochMillis)
    }

    @Test
    fun incompleteDecisionDoesNotPersistAnOutcomeSnapshot() {
        val incomplete = operations(trip = sourced(null, ShiftInputSource.MANUAL_ENTRY))
        val snapshot = coordinator.captureSnapshot(
            notification = notification(),
            operations = incomplete,
            provider = "UBER",
            capturedAtEpochMillis = 123_456L,
        )
        assertNull(snapshot)
    }

    @Test
    fun missingEmptyReturnDurationBlocksLiveOfferDecision() {
        val result = coordinator.evaluate(
            notification(),
            operations(returnDuration = sourced(null)),
        )

        assertEquals(ShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("emptyReturnDurationMinutes"))
        assertNull(result.netEgp)
    }

    @Test
    fun liveOfferMetricsUseRideAndEmptyReturnDurationAsOneOperatingCycle() {
        val result = coordinator.evaluate(
            notification(),
            operations(returnDuration = sourced(15.0)),
        )

        assertEquals(ShiftRecommendation.WAIT, result.recommendation)
        assertEquals(170.0, result.netEgp!!, 0.0001)
        assertEquals(127.5, result.netPerHourEgp!!, 0.0001)
        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["pickupApproachDurationMinutes"])
        assertEquals(ShiftInputSource.NOTIFICATION, result.provenance["rideDurationMinutes"])
        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["emptyReturnDurationMinutes"])
        assertEquals(ShiftInputSource.DERIVED, result.provenance["totalDurationMinutes"])
    }

    @Test
    fun missingPickupApproachDurationAndDistanceBlocksDecision() {
        val result = coordinator.evaluate(
            notification(),
            operations(pickup = sourced(null), pickupDuration = sourced(null)),
        )
        assertEquals(ShiftRecommendation.NEEDS_DATA, result.recommendation)
        assertTrue(result.missingFields.contains("pickupApproachDurationMinutes"))
        assertNull(result.netEgp)
    }

    @Test
    fun negativePickupApproachDurationIsInvalid() {
        val result = coordinator.evaluate(
            notification(),
            operations(pickupDuration = sourced(-1.0)),
        )
        assertEquals(ShiftRecommendation.INVALID_INPUT, result.recommendation)
        assertTrue(result.invalidFields.contains("pickupApproachDurationMinutes"))
    }

    @Test
    fun negativeOrNonFiniteEmptyReturnDurationIsInvalid() {
        val negative = coordinator.evaluate(
            notification(),
            operations(returnDuration = sourced(-1.0)),
        )
        val nonFinite = coordinator.evaluate(
            notification(),
            operations(returnDuration = sourced(Double.POSITIVE_INFINITY)),
        )

        assertEquals(ShiftRecommendation.INVALID_INPUT, negative.recommendation)
        assertEquals(listOf("emptyReturnDurationMinutes"), negative.invalidFields)
        assertEquals(ShiftRecommendation.INVALID_INPUT, nonFinite.recommendation)
        assertEquals(listOf("emptyReturnDurationMinutes"), nonFinite.invalidFields)
    }

    @Test
    fun cardAlwaysRequiresDriverConfirmationAndNeverPerformsAutomaticAction() {
        val result = coordinator.evaluate(notification(), operations())

        assertTrue(result.requiresDriverConfirmation)
        assertFalse(result.automaticRideActionPerformed)
        assertEquals("اقبل", result.headlineArabic)
    }

    @Test
    fun manualDurationOverridesNotificationDuration() {
        val result = coordinator.evaluate(
            notification(),
            operations(duration = sourced(90.0))
        )

        assertEquals(10.0, result.totalDistanceKm!!, 0.0001)
        assertEquals(ShiftInputSource.DERIVED, result.provenance["totalDurationMinutes"])
        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["rideDurationMinutes"])
        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["emptyReturnDurationMinutes"])
    }
}
