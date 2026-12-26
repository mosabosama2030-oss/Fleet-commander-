package com.mosaabai.fleetcommander.economics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformCommissionIntegrationTest {
    private fun economicsInput(
        fare: Double = 200.0,
        basis: RideOfferFareBasis = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE,
        percentage: Double? = null,
        amount: Double? = null,
    ) = UnifiedRideEconomicsInput(
        fareEgp = fare,
        fareBasis = basis,
        platformFeePercent = percentage,
        pickupDistanceKm = 2.0,
        tripDistanceKm = 10.0,
        emptyReturnDistanceKm = 5.0,
        durationMinutes = 40.0,
        fuelConsumptionLitersPer100Km = 8.0,
        fuelPriceEgpPerLiter = 20.0,
        maintenanceCostEgpPerKm = 2.0,
        otherCostsEgp = 0.0,
        platformFeeAmountEgp = amount,
    )

    private fun uber(ordinal: Long, scope: PlatformCommissionSchedule.SettlementScope? =
        PlatformCommissionSchedule.SettlementScope.DRIVER_ACCOUNT) =
        PlatformCommissionSchedule.CommissionInput(
            platform = PlatformCommissionSchedule.Platform.UBER,
            completedAtEpochMillis = 1_766_000_000_000L,
            completedRideOrdinal = ordinal,
            settlementScope = scope,
        )

    @Test
    fun uberEveryTenthRideFeeFlowsIntoCanonicalNetExactlyOnce() {
        val result = PlatformCommissionEconomicsAdapter.evaluate(economicsInput(), uber(10))
        assertEquals(PlatformCommissionSchedule.Status.CALCULATED, result.commission?.status)
        assertEquals(10_000L, result.commission?.commissionMinor)
        assertEquals(UnifiedEconomicsStatus.READY, result.economics.status)
        assertEquals(100.0, result.economics.platformFeeEgp!!, 0.0001)
        assertEquals(38.8, result.economics.netEgp!!, 0.0001)
    }

    @Test
    fun uberNonTenthRideDoesNotInventACharge() {
        val result = PlatformCommissionEconomicsAdapter.evaluate(economicsInput(), uber(9))
        assertEquals(0L, result.commission?.commissionMinor)
        assertEquals(138.8, result.economics.netEgp!!, 0.0001)
    }

    @Test
    fun didiUsesObservedFixedFeeAndSchedulePercentage() {
        val input = PlatformCommissionSchedule.CommissionInput(
            platform = PlatformCommissionSchedule.Platform.DIDI,
            completedAtEpochMillis = 1_766_000_000_000L,
            didiFixedFeeMinor = 1_000L,
            didiFixedFeeEvidenceRef = "offer-settlement:captured-01",
        )
        val result = PlatformCommissionEconomicsAdapter.evaluate(economicsInput(), input)
        assertEquals(PlatformCommissionSchedule.Status.CALCULATED, result.commission?.status)
        assertEquals(2_600L, result.commission?.commissionMinor)
        assertEquals(26.0, result.economics.platformFeeEgp!!, 0.0001)
        assertEquals(112.8, result.economics.netEgp!!, 0.0001)
        assertEquals(16.0, result.economics.platformFeePercentageEgp!!, 0.0001)
        assertEquals(10.0, result.economics.platformFeeFixedEgp!!, 0.0001)
    }

    @Test
    fun missingUberSettlementScopeBlocksAdvice() {
        val result = PlatformCommissionEconomicsAdapter.evaluate(economicsInput(), uber(10, null))
        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, result.commission?.status)
        assertEquals(UnifiedEconomicsStatus.NEEDS_DATA, result.economics.status)
        assertTrue(result.economics.missingInputs.contains("platformFeePercentOrAmount"))
        assertNull(result.economics.netEgp)
    }

    @Test
    fun missingDidiFixedFeeEvidenceBlocksAdvice() {
        val input = PlatformCommissionSchedule.CommissionInput(
            platform = PlatformCommissionSchedule.Platform.DIDI,
            completedAtEpochMillis = 1_766_000_000_000L,
            didiFixedFeeMinor = 1_000L,
            didiFixedFeeEvidenceRef = null,
        )
        val result = PlatformCommissionEconomicsAdapter.evaluate(economicsInput(), input)
        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, result.commission?.status)
        assertEquals(UnifiedEconomicsStatus.NEEDS_DATA, result.economics.status)
        assertNull(result.economics.netEgp)
    }

    @Test
    fun unsupportedPlatformFailsClosed() {
        val input = PlatformCommissionSchedule.CommissionInput(
            platform = PlatformCommissionSchedule.Platform.CAREEM,
            completedAtEpochMillis = 1_766_000_000_000L,
        )
        val result = PlatformCommissionEconomicsAdapter.evaluate(economicsInput(), input)
        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, result.commission?.status)
        assertEquals(UnifiedEconomicsStatus.NEEDS_DATA, result.economics.status)
    }

    @Test
    fun explicitFeeCannotBeCombinedWithPercentageOrPostFeePayout() {
        val both = UnifiedRideEconomicsEngine.evaluate(
            economicsInput(percentage = 8.0, amount = 10.0),
        )
        assertEquals(UnifiedEconomicsStatus.INVALID_INPUT, both.status)
        assertFalse(both.validationErrors.isEmpty())

        val postFeeWithExplicitFee = UnifiedRideEconomicsEngine.evaluate(
            economicsInput(
                fare = 200.0,
                basis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
                amount = 10.0,
            ),
        )
        assertEquals(UnifiedEconomicsStatus.INVALID_INPUT, postFeeWithExplicitFee.status)
    }

    @Test
    fun postFeePayoutNeverCalculatesOrDeductsCommissionAgain() {
        val result = PlatformCommissionEconomicsAdapter.evaluate(
            economicsInput(
                fare = 200.0,
                basis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
            ),
            uber(10),
        )
        assertNull(result.commission)
        assertEquals(UnifiedEconomicsStatus.READY, result.economics.status)
        assertEquals(0.0, result.economics.platformFeeEgp!!, 0.0001)
        assertEquals(138.8, result.economics.netEgp!!, 0.0001)
    }

    @Test
    fun directExplicitFeeIsIncludedInAllCanonicalTotals() {
        val result = UnifiedRideEconomicsEngine.evaluate(economicsInput(amount = 10.0))
        assertEquals(UnifiedEconomicsStatus.READY, result.status)
        assertEquals(10.0, result.platformFeeEgp!!, 0.0001)
        assertEquals(10.0, result.platformFeeFixedEgp!!, 0.0001)
        assertEquals(0.0, result.platformFeePercentageEgp!!, 0.0001)
        assertEquals(128.8, result.netEgp!!, 0.0001)
    }
    @Test
    fun shiftAdapterAcceptsSourcedExplicitCommissionAmount() {
        fun sourced(value: Double) = com.mosaabai.fleetcommander.shift.SourcedValue(
            value,
            com.mosaabai.fleetcommander.shift.ShiftInputSource.MANUAL_ENTRY,
        )
        val missing = com.mosaabai.fleetcommander.shift.SourcedValue<Double>(null, null)
        val assessment = com.mosaabai.fleetcommander.shift.ShiftDecisionEngine().assess(
            com.mosaabai.fleetcommander.shift.ShiftDecisionInput(
                fareEgp = sourced(200.0),
                fareBasis = com.mosaabai.fleetcommander.shift.SourcedValue(
                    com.mosaabai.fleetcommander.shift.ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                    com.mosaabai.fleetcommander.shift.ShiftInputSource.MANUAL_ENTRY,
                ),
                commissionPercent = missing,
                pickupDistanceKm = sourced(2.0),
                tripDistanceKm = sourced(10.0),
                emptyReturnDistanceKm = sourced(5.0),
                totalDurationMinutes = sourced(40.0),
                fuelConsumptionLitersPer100Km = sourced(8.0),
                fuelPriceEgpPerLiter = sourced(20.0),
                maintenanceCostEgpPerKm = sourced(2.0),
                otherCostEgp = sourced(0.0),
                minimumNetPerHourEgp = sourced(0.0),
                minimumNetPerKmEgp = sourced(0.0),
                commissionAmountEgp = sourced(100.0),
            ),
        )
        assertEquals(com.mosaabai.fleetcommander.shift.ShiftDecisionStatus.READY, assessment.status)
        assertEquals(38.8, assessment.netEgp!!, 0.0001)
    }

    @Test
    fun offerAdapterAcceptsExplicitFeeWithoutRecalculatingIt() {
        val result = RideOfferEconomicsEngine.evaluate(
            RideOfferEconomicsInput(
                fareEgp = 200.0,
                fareBasis = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                pickupDistanceKm = 2.0,
                tripDistanceKm = 10.0,
                emptyReturnDistanceKm = 5.0,
                estimatedMinutes = 40.0,
                fuelConsumptionLitersPer100Km = 8.0,
                fuelPriceEgpPerLiter = 20.0,
                platformFeePercent = null,
                maintenanceCostEgpPerKm = 2.0,
                otherCostsEgp = 0.0,
                minimumNetPerHourEgp = 0.0,
                minimumNetPerKmEgp = 0.0,
                platformFeeAmountEgp = 100.0,
            ),
        )
        assertEquals(RideOfferDecision.ACCEPT, result.decision)
        assertEquals(38.8, result.netEarningsEgp!!, 0.0001)
        assertEquals(100.0, result.platformFeeEgp!!, 0.0001)
        assertEquals(100.0, result.platformFeeFixedEgp!!, 0.0001)
    }

}
