package com.mosaabai.fleetcommander.economics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformCommissionScheduleTest {
    @Test
    fun uberChargesOneHundredEgpOnlyOnEachTenthCompletedRide() {
        val ninth = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.UBER,
                completedAtEpochMillis = 1_766_738_400_000L,
                completedRideOrdinal = 9L,
                settlementScope = PlatformCommissionSchedule.SettlementScope.DRIVER_ACCOUNT,
            ),
        )
        val tenth = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.UBER,
                completedAtEpochMillis = 1_766_738_400_000L,
                completedRideOrdinal = 10L,
                settlementScope = PlatformCommissionSchedule.SettlementScope.DRIVER_ACCOUNT,
            ),
        )
        val twentieth = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.UBER,
                completedAtEpochMillis = 1_766_738_400_000L,
                completedRideOrdinal = 20L,
                settlementScope = PlatformCommissionSchedule.SettlementScope.VEHICLE,
            ),
        )

        assertEquals(PlatformCommissionSchedule.Status.CALCULATED, ninth.status)
        assertEquals(0L, ninth.commissionMinor)
        assertEquals(false, ninth.uberChargeEvent)

        assertEquals(PlatformCommissionSchedule.Status.CALCULATED, tenth.status)
        assertEquals(10_000L, tenth.commissionMinor)
        assertEquals(true, tenth.uberChargeEvent)

        assertEquals(PlatformCommissionSchedule.Status.CALCULATED, twentieth.status)
        assertEquals(10_000L, twentieth.commissionMinor)
        assertEquals(PlatformCommissionSchedule.SettlementScope.VEHICLE, twentieth.settlementScope)
    }

    @Test
    fun uberRequiresExplicitSettlementScopeCompletionTimeAndRideOrdinal() {
        val noScope = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.UBER,
                completedAtEpochMillis = 1L,
                completedRideOrdinal = 10L,
            ),
        )
        val noTime = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.UBER,
                completedAtEpochMillis = null,
                completedRideOrdinal = 10L,
                settlementScope = PlatformCommissionSchedule.SettlementScope.VEHICLE,
            ),
        )
        val noOrdinal = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.UBER,
                completedAtEpochMillis = 1L,
                settlementScope = PlatformCommissionSchedule.SettlementScope.VEHICLE,
            ),
        )

        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, noScope.status)
        assertEquals(PlatformCommissionSchedule.Reason.UBER_SETTLEMENT_SCOPE_REQUIRED, noScope.reason)
        assertNull(noScope.commissionMinor)

        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, noTime.status)
        assertEquals(PlatformCommissionSchedule.Reason.COMPLETED_AT_REQUIRED, noTime.reason)

        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, noOrdinal.status)
        assertEquals(PlatformCommissionSchedule.Reason.UBER_COMPLETED_RIDE_ORDINAL_REQUIRED, noOrdinal.reason)
    }

    @Test
    fun didiUsesEightPercentAndOnlyTheExplicitlyObservedFixedFee() {
        val eightPoundFee = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.DIDI,
                completedAtEpochMillis = 1_766_738_400_000L,
                grossFareMinor = 10_007L,
                didiFixedFeeMinor = 800L,
                didiFixedFeeEvidenceRef = "settlement-row-8-egp",
            ),
        )
        val sixteenPoundFee = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.DIDI,
                completedAtEpochMillis = 1_766_738_400_000L,
                grossFareMinor = 10_007L,
                didiFixedFeeMinor = 1_600L,
                didiFixedFeeEvidenceRef = "settlement-row-16-egp",
            ),
        )

        assertEquals(PlatformCommissionSchedule.Status.CALCULATED, eightPoundFee.status)
        assertEquals(801L, eightPoundFee.percentageMinor)
        assertEquals(800L, eightPoundFee.fixedFeeMinor)
        assertEquals(1_601L, eightPoundFee.commissionMinor)
        assertEquals("settlement-row-8-egp", eightPoundFee.evidenceRef)

        assertEquals(PlatformCommissionSchedule.Status.CALCULATED, sixteenPoundFee.status)
        assertEquals(801L, sixteenPoundFee.percentageMinor)
        assertEquals(1_600L, sixteenPoundFee.fixedFeeMinor)
        assertEquals(2_401L, sixteenPoundFee.commissionMinor)
    }

    @Test
    fun didiRefusesMissingEvidenceAndOutOfRangeFixedFee() {
        val noFixedFee = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.DIDI,
                completedAtEpochMillis = 1L,
                grossFareMinor = 10_000L,
            ),
        )
        val noEvidence = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.DIDI,
                completedAtEpochMillis = 1L,
                grossFareMinor = 10_000L,
                didiFixedFeeMinor = 800L,
            ),
        )
        val outOfRange = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.DIDI,
                completedAtEpochMillis = 1L,
                grossFareMinor = 10_000L,
                didiFixedFeeMinor = 700L,
                didiFixedFeeEvidenceRef = "observed-but-out-of-range",
            ),
        )

        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, noFixedFee.status)
        assertEquals(PlatformCommissionSchedule.Reason.DIDI_FIXED_FEE_REQUIRED, noFixedFee.reason)
        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, noEvidence.status)
        assertEquals(PlatformCommissionSchedule.Reason.DIDI_FIXED_FEE_EVIDENCE_REQUIRED, noEvidence.reason)
        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, outOfRange.status)
        assertEquals(PlatformCommissionSchedule.Evidence.PROPOSED, outOfRange.evidence)
    }

    @Test
    fun unsupportedPlatformsNeverReceiveAGenericCommissionRate() {
        listOf(
            PlatformCommissionSchedule.Platform.CAREEM,
            PlatformCommissionSchedule.Platform.INDRIVE,
            PlatformCommissionSchedule.Platform.OTHER,
        ).forEach { platform ->
            val result = PlatformCommissionSchedule.calculate(
                PlatformCommissionSchedule.CommissionInput(
                    platform = platform,
                    completedAtEpochMillis = 1L,
                    grossFareMinor = 10_000L,
                ),
            )
            assertEquals(platform, result.platform)
            assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, result.status)
            assertEquals(PlatformCommissionSchedule.Reason.UNSUPPORTED_PLATFORM_POLICY, result.reason)
            assertNull(result.commissionMinor)
        }
    }

    @Test
    fun operatingDistanceRequiresAllLegsAndIncludesTheExplicitEmptyReturn() {
        val missingEmpty = PlatformCommissionSchedule.totalOperatingDistance(
            PlatformCommissionSchedule.OperatingDistanceInput(
                pickupApproachMeters = 1_500L,
                passengerTripMeters = 12_000L,
                emptyReturnMeters = null,
            ),
        )
        val complete = PlatformCommissionSchedule.totalOperatingDistance(
            PlatformCommissionSchedule.OperatingDistanceInput(
                pickupApproachMeters = 1_500L,
                passengerTripMeters = 12_000L,
                emptyReturnMeters = 4_500L,
            ),
        )
        val confirmedZeroReturn = PlatformCommissionSchedule.totalOperatingDistance(
            PlatformCommissionSchedule.OperatingDistanceInput(
                pickupApproachMeters = 1_500L,
                passengerTripMeters = 12_000L,
                emptyReturnMeters = 0L,
            ),
        )

        assertEquals(PlatformCommissionSchedule.DistanceStatus.NEEDS_DATA, missingEmpty.status)
        assertEquals(listOf("emptyReturnMeters"), missingEmpty.missingInputs)
        assertNull(missingEmpty.totalOperatingMeters)

        assertEquals(PlatformCommissionSchedule.DistanceStatus.COMPLETE, complete.status)
        assertEquals(18_000L, complete.totalOperatingMeters)
        assertEquals(4_500L, complete.emptyReturnMeters)

        assertEquals(PlatformCommissionSchedule.DistanceStatus.COMPLETE, confirmedZeroReturn.status)
        assertEquals(13_500L, confirmedZeroReturn.totalOperatingMeters)
    }

    @Test
    fun invalidDistanceAndCommissionOverflowFailClosed() {
        val negative = PlatformCommissionSchedule.totalOperatingDistance(
            PlatformCommissionSchedule.OperatingDistanceInput(
                pickupApproachMeters = 1L,
                passengerTripMeters = -1L,
                emptyReturnMeters = 0L,
            ),
        )
        val overflow = PlatformCommissionSchedule.totalOperatingDistance(
            PlatformCommissionSchedule.OperatingDistanceInput(
                pickupApproachMeters = Long.MAX_VALUE,
                passengerTripMeters = 1L,
                emptyReturnMeters = 0L,
            ),
        )
        val feeOverflow = PlatformCommissionSchedule.calculate(
            PlatformCommissionSchedule.CommissionInput(
                platform = PlatformCommissionSchedule.Platform.DIDI,
                completedAtEpochMillis = 1L,
                grossFareMinor = Long.MAX_VALUE,
                didiFixedFeeMinor = 800L,
                didiFixedFeeEvidenceRef = "valid-fixed-fee-evidence",
            ),
        )

        assertEquals(PlatformCommissionSchedule.DistanceStatus.INVALID_INPUT, negative.status)
        assertEquals(PlatformCommissionSchedule.DistanceReason.DISTANCE_MUST_BE_NON_NEGATIVE, negative.reason)
        assertEquals(PlatformCommissionSchedule.DistanceStatus.INVALID_INPUT, overflow.status)
        assertEquals(PlatformCommissionSchedule.DistanceReason.TOTAL_DISTANCE_OVERFLOW, overflow.reason)
        assertEquals(PlatformCommissionSchedule.Status.NEEDS_INPUT, feeOverflow.status)
        assertEquals(PlatformCommissionSchedule.Reason.CALCULATION_OVERFLOW, feeOverflow.reason)
        assertTrue(feeOverflow.commissionMinor == null)
    }
}
