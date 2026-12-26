package com.mosaabai.fleetcommander.economics

import kotlin.math.abs

/**
 * Bridges the explicit platform schedule to the one canonical economics kernel.
 *
 * The caller supplies settlement scope, Uber ride ordinal, completion instant and
 * DiDi fixed-fee evidence. This adapter supplies no defaults and never reads a clock.
 */
data class PlatformCommissionEconomicsResult(
    val commission: PlatformCommissionSchedule.CommissionResult?,
    val economics: UnifiedRideEconomicsAssessment,
)

object PlatformCommissionEconomicsAdapter {
    fun evaluate(
        economicsInput: UnifiedRideEconomicsInput,
        commissionInput: PlatformCommissionSchedule.CommissionInput,
    ): PlatformCommissionEconomicsResult {
        // The displayed fare is already the driver's payout. Do not calculate or deduct
        // a second commission, regardless of the supplied platform schedule.
        if (economicsInput.fareBasis == RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE) {
            return PlatformCommissionEconomicsResult(
                commission = null,
                economics = UnifiedRideEconomicsEngine.evaluate(
                    economicsInput.copy(platformFeeAmountEgp = null),
                ),
            )
        }

        if (economicsInput.fareBasis != RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE ||
            economicsInput.fareEgp == null
        ) {
            return PlatformCommissionEconomicsResult(
                commission = null,
                economics = UnifiedRideEconomicsEngine.evaluate(economicsInput),
            )
        }

        // A caller cannot provide a second manual fee while asking the schedule
        // to calculate one. Let the canonical kernel reject this ambiguous contract.
        if (economicsInput.platformFeePercent != null ||
            economicsInput.platformFeeAmountEgp != null
        ) {
            return PlatformCommissionEconomicsResult(
                commission = null,
                economics = UnifiedRideEconomicsEngine.evaluate(
                    economicsInput.copy(
                        platformFeePercent = 0.0,
                        platformFeeAmountEgp = 0.0,
                    ),
                ),
            )
        }

        val scheduleInput = if (commissionInput.platform == PlatformCommissionSchedule.Platform.DIDI) {
            val scaled = economicsInput.fareEgp * 100.0
            if (!scaled.isFinite() || scaled < 0.0 || scaled > Long.MAX_VALUE.toDouble()) {
                val invalid = PlatformCommissionSchedule.CommissionResult(
                    status = PlatformCommissionSchedule.Status.INVALID_INPUT,
                    reason = PlatformCommissionSchedule.Reason.DIDI_GROSS_FARE_INVALID,
                    platform = PlatformCommissionSchedule.Platform.DIDI,
                )
                return PlatformCommissionEconomicsResult(
                    commission = invalid,
                    economics = UnifiedRideEconomicsEngine.evaluate(
                        economicsInput.copy(platformFeePercent = null),
                    ),
                )
            }
            val rounded = scaled.toLong()
            if (abs(scaled - rounded.toDouble()) > 0.000001) {
                val invalid = PlatformCommissionSchedule.CommissionResult(
                    status = PlatformCommissionSchedule.Status.INVALID_INPUT,
                    reason = PlatformCommissionSchedule.Reason.DIDI_GROSS_FARE_INVALID,
                    platform = PlatformCommissionSchedule.Platform.DIDI,
                )
                return PlatformCommissionEconomicsResult(
                    commission = invalid,
                    economics = UnifiedRideEconomicsEngine.evaluate(
                        economicsInput.copy(platformFeePercent = null),
                    ),
                )
            }
            commissionInput.copy(grossFareMinor = rounded)
        } else {
            commissionInput
        }

        val commission = PlatformCommissionSchedule.calculate(scheduleInput)
        if (commission.status != PlatformCommissionSchedule.Status.CALCULATED) {
            return PlatformCommissionEconomicsResult(
                commission = commission,
                economics = UnifiedRideEconomicsEngine.evaluate(
                    economicsInput.copy(
                        platformFeePercent = null,
                        platformFeeAmountEgp = null,
                    ),
                ),
            )
        }

        val feeMinor = requireNotNull(commission.commissionMinor)
        if (feeMinor < 0L) {
            val invalid = commission.copy(
                status = PlatformCommissionSchedule.Status.INVALID_INPUT,
                reason = PlatformCommissionSchedule.Reason.CALCULATION_OVERFLOW,
                commissionMinor = null,
            )
            return PlatformCommissionEconomicsResult(
                commission = invalid,
                economics = UnifiedRideEconomicsEngine.evaluate(
                    economicsInput.copy(platformFeePercent = null),
                ),
            )
        }

        return PlatformCommissionEconomicsResult(
            commission = commission,
            economics = UnifiedRideEconomicsEngine.evaluate(
                economicsInput.copy(
                    platformFeePercent = null,
                    platformFeeAmountEgp = feeMinor / 100.0,
                ),
            ),
        )
    }
}
