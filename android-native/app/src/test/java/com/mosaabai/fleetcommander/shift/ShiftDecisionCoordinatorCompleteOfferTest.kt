package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The screenshot case: a complete offer (84 EGP, 2.5 km approach, 12.4 km ride,
 * 6 km empty return, 15/25/0 minutes) must end in a verdict, never «بيانات ناقصة».
 */
class ShiftDecisionCoordinatorCompleteOfferTest {

    private val coordinator = ShiftDecisionCoordinator()

    private fun <T> v(value: T?, source: ShiftInputSource? = if (value == null) null else ShiftInputSource.MANUAL_ENTRY) =
        SourcedValue(value, source)

    /** The offer card exactly as the captain sees it, no manual typing at all. */
    private fun screenshotOffer(pickupEta: Double? = 15.0) = NotificationRideOfferFacts(
        offerId = v("offer-84", ShiftInputSource.NOTIFICATION),
        fareEgp = v(84.0, ShiftInputSource.NOTIFICATION),
        singleDistanceKm = v(12.4, ShiftInputSource.NOTIFICATION),
        distanceMeaning = v(OfferDistanceMeaning.PAID_TRIP, ShiftInputSource.NOTIFICATION),
        estimatedDurationMinutes = v(25.0, ShiftInputSource.NOTIFICATION),
        pickupEtaMinutes = v(pickupEta, if (pickupEta == null) null else ShiftInputSource.NOTIFICATION),
        pickupDistanceKm = v(2.5, ShiftInputSource.NOTIFICATION),
        tripDistanceKm = v(12.4, ShiftInputSource.NOTIFICATION),
    )

    private fun operatingProfile(pickupMinutes: Double? = null) = ShiftOperationalFacts(
        fareManualOverrideEgp = v(null),
        fareBasis = v(ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE),
        commissionPercent = v(null),
        pickupDistanceManualKm = v(null),
        tripDistanceManualKm = v(null),
        emptyReturnDistanceKm = v(6.0),
        emptyReturnDurationMinutes = v(0.0),
        durationManualMinutes = v(null),
        fuelConsumptionLitersPer100Km = v(1.5, ShiftInputSource.VEHICLE_PROFILE),
        fuelPriceEgpPerLiter = v(13.0, ShiftInputSource.VEHICLE_PROFILE),
        maintenanceCostEgpPerKm = v(0.0, ShiftInputSource.VEHICLE_PROFILE),
        otherCostEgp = v(0.0),
        minimumNetPerHourEgp = v(1000.0 / 8.0, ShiftInputSource.VEHICLE_PROFILE),
        minimumNetPerKmEgp = v(1000.0 / 200.0, ShiftInputSource.VEHICLE_PROFILE),
        pickupApproachDurationMinutes = v(pickupMinutes),
    )

    private val verdicts = setOf(
        ShiftRecommendation.ACCEPT,
        ShiftRecommendation.WAIT,
        ShiftRecommendation.SKIP,
    )

    @Test
    fun completeOfferWithPickupEtaOnTheCardReturnsAVerdict() {
        val result = coordinator.evaluate(screenshotOffer(pickupEta = 15.0), operatingProfile())

        assertTrue("complete offer must reach a verdict, got ${result.recommendation}", result.recommendation in verdicts)
        assertFalse(result.missingFields.contains("pickupApproachDurationMinutes"))
        assertFalse(result.missingFields.contains("totalDurationMinutes"))
        assertTrue(result.missingFields.isEmpty())
        assertEquals(ShiftInputSource.NOTIFICATION, result.provenance["pickupApproachDurationMinutes"])
    }

    @Test
    fun completeOfferWithoutPickupEtaStillReturnsAVerdictFromTheApproachDistance() {
        val result = coordinator.evaluate(screenshotOffer(pickupEta = null), operatingProfile())

        assertTrue("derived approach must still reach a verdict, got ${result.recommendation}", result.recommendation in verdicts)
        assertFalse(result.missingFields.contains("pickupApproachDurationMinutes"))
        assertEquals(ShiftInputSource.DERIVED, result.provenance["pickupApproachDurationMinutes"])
    }

    @Test
    fun typedPickupMinutesWinOverTheCard() {
        val result = coordinator.evaluate(screenshotOffer(pickupEta = 15.0), operatingProfile(pickupMinutes = 5.0))

        assertEquals(ShiftInputSource.MANUAL_ENTRY, result.provenance["pickupApproachDurationMinutes"])
    }
}
