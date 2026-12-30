package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftDataQualityAnalyzerTest {
    private fun <T> value(
        item: T?,
        source: ShiftInputSource? = if (item == null) null else ShiftInputSource.MANUAL_ENTRY,
    ) = SourcedValue(item, source)

    private fun notification(
        fare: Double? = 200.0,
        distance: Double? = 8.0,
        meaning: OfferDistanceMeaning = OfferDistanceMeaning.PAID_TRIP,
        duration: Double? = null,
    ) = NotificationRideOfferFacts(
        offerId = value("offer-1", ShiftInputSource.NOTIFICATION),
        fareEgp = value(fare, if (fare == null) null else ShiftInputSource.NOTIFICATION),
        singleDistanceKm = value(distance, if (distance == null) null else ShiftInputSource.NOTIFICATION),
        distanceMeaning = value(meaning, ShiftInputSource.NOTIFICATION),
        estimatedDurationMinutes = value(duration, if (duration == null) null else ShiftInputSource.NOTIFICATION),
    )

    private fun operations(
        fareBasis: ShiftFareBasis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
        commission: Double? = null,
        pickup: Double? = 2.0,
        trip: Double? = null,
        returnKm: Double? = 1.0,
        returnMinutes: Double? = 0.0,
        duration: Double? = 60.0,
        fareOverride: Double? = null,
        fuelConsumption: Double? = 10.0,
        fuelPrice: Double? = 20.0,
        maintenance: Double? = 1.0,
        other: Double? = 0.0,
        targetHour: Double? = 150.0,
        targetKm: Double? = 15.0,
        blendedFuel: Double? = null,
        allocatedRental: Double? = 0.0,
        pickupDuration: Double? = 5.0,
    ) = ShiftOperationalFacts(
        fareManualOverrideEgp = value(fareOverride),
        fareBasis = value(fareBasis),
        commissionPercent = value(commission),
        pickupDistanceManualKm = value(pickup),
        tripDistanceManualKm = value(trip),
        emptyReturnDistanceKm = value(returnKm),
        emptyReturnDurationMinutes = value(returnMinutes),
        durationManualMinutes = value(duration),
        fuelConsumptionLitersPer100Km = value(
            fuelConsumption,
            if (fuelConsumption == null) null else ShiftInputSource.VEHICLE_PROFILE,
        ),
        fuelPriceEgpPerLiter = value(
            fuelPrice,
            if (fuelPrice == null) null else ShiftInputSource.VEHICLE_PROFILE,
        ),
        maintenanceCostEgpPerKm = value(
            maintenance,
            if (maintenance == null) null else ShiftInputSource.VEHICLE_PROFILE,
        ),
        otherCostEgp = value(other),
        minimumNetPerHourEgp = value(
            targetHour,
            if (targetHour == null) null else ShiftInputSource.VEHICLE_PROFILE,
        ),
        minimumNetPerKmEgp = value(
            targetKm,
            if (targetKm == null) null else ShiftInputSource.VEHICLE_PROFILE,
        ),
        blendedFuelCostEgpPerKm = value(
            blendedFuel,
            if (blendedFuel == null) null else ShiftInputSource.VEHICLE_PROFILE,
        ),
        allocatedRentalCostEgp = value(
            allocatedRental,
            if (allocatedRental == null) null else ShiftInputSource.VEHICLE_PROFILE,
        ),
        pickupApproachDurationMinutes = value(pickupDuration),
    )

    private fun card(
        recommendation: ShiftRecommendation = ShiftRecommendation.ACCEPT,
        missing: List<String> = emptyList(),
        invalid: List<String> = emptyList(),
    ) = ShiftDecisionCard(
        offerId = "offer-1",
        recommendation = recommendation,
        headlineArabic = "اقبل",
        explanationArabic = "تقييم",
        netEgp = 100.0,
        netPerHourEgp = 100.0,
        netPerKmEgp = 10.0,
        totalDistanceKm = 10.0,
        missingFields = missing,
        invalidFields = invalid,
        provenance = emptyMap(),
    )

    @Test
    fun reportsFullCoverageWhenEveryRequiredInputIsKnownAndValid() {
        val report = ShiftDataQualityAnalyzer.analyze(notification(), operations(), card())

        assertEquals(100, report.completenessPercent)
        assertEquals(15, report.requiredFieldCount)
        assertEquals(15, report.completeFieldCount)
        assertEquals(ShiftDataReadiness.READY_FOR_DRIVER_REVIEW, report.readiness)
    }

    @Test
    fun grossFareMakesCommissionAnAdditionalRequiredInput() {
        val report = ShiftDataQualityAnalyzer.analyze(
            notification(),
            operations(
                fareBasis = ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                commission = null,
            ),
            card(
                recommendation = ShiftRecommendation.NEEDS_DATA,
                missing = listOf("commissionPercent"),
            ),
        )

        assertEquals(16, report.requiredFieldCount)
        assertEquals(ShiftDataReadiness.BLOCKED, report.readiness)
        assertTrue(report.missingFields.contains("commissionPercent"))
    }

    @Test
    fun missingAndInvalidRequiredInputsReduceCoverageAndBlockReadiness() {
        val report = ShiftDataQualityAnalyzer.analyze(
            notification(),
            operations(),
            card(
                recommendation = ShiftRecommendation.INVALID_INPUT,
                missing = listOf("emptyReturnDistanceKm"),
                invalid = listOf("rideDurationMinutes"),
            ),
        )

        assertEquals(86, report.completenessPercent)
        assertEquals(1, report.missingFields.size)
        assertEquals(1, report.invalidFields.size)
        assertEquals(ShiftDataReadiness.BLOCKED, report.readiness)
    }

    @Test
    fun missingEmptyReturnTimeIsIncludedInCoverageAndReadiness() {
        val report = ShiftDataQualityAnalyzer.analyze(
            notification(),
            operations(returnMinutes = null),
            card(
                recommendation = ShiftRecommendation.NEEDS_DATA,
                missing = listOf("emptyReturnDurationMinutes"),
            ),
        )

        assertEquals(93, report.completenessPercent)
        assertTrue(report.missingFields.contains("emptyReturnDurationMinutes"))
        assertEquals(ShiftDataReadiness.BLOCKED, report.readiness)
    }

    @Test
    fun blendedFuelReplacesLegacyFuelPairInCompletenessRequirements() {
        val report = ShiftDataQualityAnalyzer.analyze(
            notification(),
            operations(blendedFuel = 1.50, fuelConsumption = null, fuelPrice = null),
            card(
                recommendation = ShiftRecommendation.ACCEPT,
                missing = listOf("fuelConsumptionLitersPer100Km", "fuelPriceEgpPerLiter"),
            ),
        )
        assertEquals(14, report.requiredFieldCount)
        assertEquals(14, report.completeFieldCount)
        assertEquals(100, report.completenessPercent)
        assertTrue(report.missingFields.isEmpty())
        assertEquals(ShiftDataReadiness.READY_FOR_DRIVER_REVIEW, report.readiness)
    }

    @Test
    fun missingPickupApproachDurationBlocksCompleteness() {
        val report = ShiftDataQualityAnalyzer.analyze(
            notification(),
            operations(pickupDuration = null),
            card(
                recommendation = ShiftRecommendation.NEEDS_DATA,
                missing = listOf("pickupApproachDurationMinutes"),
            ),
        )
        assertEquals(93, report.completenessPercent)
        assertTrue(report.missingFields.contains("pickupApproachDurationMinutes"))
        assertEquals(ShiftDataReadiness.BLOCKED, report.readiness)
    }

    @Test
    fun notificationDistanceWithUnknownMeaningCreatesExplicitCaveat() {
        val report = ShiftDataQualityAnalyzer.analyze(
            notification(meaning = OfferDistanceMeaning.UNKNOWN),
            operations(trip = null),
            card(
                recommendation = ShiftRecommendation.NEEDS_DATA,
                missing = listOf("tripDistanceKm"),
            ),
        )

        assertTrue(report.caveats.any { it.contains("غير محدد معناها") })
        assertEquals(ShiftDataReadiness.BLOCKED, report.readiness)
    }

    @Test
    fun manualFareOverrideIsDisclosed() {
        val report = ShiftDataQualityAnalyzer.analyze(
            notification(fare = null),
            operations(fareOverride = 190.0),
            card(),
        )

        assertTrue(report.caveats.any { it.contains("يدويًا") })
    }

    @Test
    fun manualReturnDurationIsDisclosed() {
        val report = ShiftDataQualityAnalyzer.analyze(
            notification(),
            operations(returnMinutes = 12.0),
            card(),
        )

        assertTrue(report.caveats.any { it.contains("تقدير يدوي") })
    }

    @Test
    fun completenessIsNotDescribedAsProbabilityOrProfitGuarantee() {
        val report = ShiftDataQualityAnalyzer.analyze(notification(), operations(), card())

        assertFalse(report.caveats.isEmpty())
        assertTrue(report.caveats.any { it.contains("لا تمثل احتمال صحة") })
        assertTrue(report.caveats.any { it.contains("ضمان الربح") })
    }
}
