package com.mosaabai.fleetcommander.operations

enum class VehicleRentalAllocationStatus {
    NO_RENT_CONFIRMED,
    READY,
    NEEDS_DATA,
    INVALID_INPUT,
}

data class VehicleRentalRateAssessment(
    val status: VehicleRentalAllocationStatus,
    val rentalMode: VehicleRentalMode? = null,
    val periodAmountEgp: Double? = null,
    val coverageMinutes: Double? = null,
    val rateEgpPerMinute: Double? = null,
    val reason: String? = null,
)

data class VehicleRentalAllocationAssessment(
    val status: VehicleRentalAllocationStatus,
    val allocatedCostEgp: Double? = null,
    val rateEgpPerMinute: Double? = null,
    val periodAmountEgp: Double? = null,
    val coverageMinutes: Double? = null,
    val cycleDurationMinutes: Double? = null,
    val reason: String? = null,
)

/**
 * One deterministic rent allocator shared by offer, shift and in-motion cost layers.
 *
 * PER_SHIFT and FULL_DAY are mutually exclusive. A missing coverage duration is
 * never replaced with an assumed 10h or 24h period. Each activity receives only
 * its proportional time share; the complete period ledger must reconcile those
 * shares plus idle/search time to the selected period amount exactly once.
 */
object VehicleRentalAllocationEngine {
    fun rate(profile: VehicleOperatingProfile?): VehicleRentalRateAssessment {
        if (profile == null) {
            return VehicleRentalRateAssessment(
                status = VehicleRentalAllocationStatus.NEEDS_DATA,
                reason = "Load or configure the vehicle profile and explicitly select its rental mode.",
            )
        }

        val mode = profile.rentalMode
            ?: return VehicleRentalRateAssessment(
                status = VehicleRentalAllocationStatus.NEEDS_DATA,
                reason = "Select NO_RENT, PER_SHIFT or FULL_DAY before allocating vehicle rental.",
            )

        if (mode == VehicleRentalMode.NO_RENT) {
            val hasRentalTerms = profile.rentalPerShiftEgp != null ||
                profile.rentalFullDayEgp != null ||
                profile.shiftCoverageMinutes != null ||
                profile.fullDayCoverageMinutes != null
            return if (hasRentalTerms) {
                VehicleRentalRateAssessment(
                    status = VehicleRentalAllocationStatus.INVALID_INPUT,
                    rentalMode = mode,
                    reason = "A confirmed no-rent profile cannot also contain rental amounts or coverage.",
                )
            } else {
                VehicleRentalRateAssessment(
                    status = VehicleRentalAllocationStatus.NO_RENT_CONFIRMED,
                    rentalMode = mode,
                    periodAmountEgp = 0.0,
                    rateEgpPerMinute = 0.0,
                )
            }
        }

        val amount = profile.selectedRentalAmountEgp()
            ?: return VehicleRentalRateAssessment(
                status = VehicleRentalAllocationStatus.NEEDS_DATA,
                rentalMode = mode,
                reason = "The selected rental amount is not configured.",
            )
        val coverage = profile.selectedRentalCoverageMinutes()
            ?: return VehicleRentalRateAssessment(
                status = VehicleRentalAllocationStatus.NEEDS_DATA,
                rentalMode = mode,
                periodAmountEgp = amount,
                reason = "Enter the actual duration covered by the selected rental mode.",
            )

        if (!amount.isFinite() || amount !in 0.0..1_000_000.0 ||
            !coverage.isFinite() || coverage !in 1.0..10_080.0
        ) {
            return VehicleRentalRateAssessment(
                status = VehicleRentalAllocationStatus.INVALID_INPUT,
                rentalMode = mode,
                periodAmountEgp = amount,
                coverageMinutes = coverage,
                reason = "Rental amount or period coverage is outside the supported range.",
            )
        }

        val rate = amount / coverage
        if (!rate.isFinite() || rate < 0.0) {
            return VehicleRentalRateAssessment(
                status = VehicleRentalAllocationStatus.INVALID_INPUT,
                rentalMode = mode,
                periodAmountEgp = amount,
                coverageMinutes = coverage,
                reason = "Rental rate could not be calculated safely.",
            )
        }

        return VehicleRentalRateAssessment(
            status = VehicleRentalAllocationStatus.READY,
            rentalMode = mode,
            periodAmountEgp = amount,
            coverageMinutes = coverage,
            rateEgpPerMinute = rate,
        )
    }

    fun allocate(
        profile: VehicleOperatingProfile?,
        cycleDurationMinutes: Double?,
    ): VehicleRentalAllocationAssessment {
        val rate = rate(profile)
        if (rate.status == VehicleRentalAllocationStatus.NO_RENT_CONFIRMED) {
            return VehicleRentalAllocationAssessment(
                status = VehicleRentalAllocationStatus.NO_RENT_CONFIRMED,
                allocatedCostEgp = 0.0,
                rateEgpPerMinute = 0.0,
                periodAmountEgp = 0.0,
                cycleDurationMinutes = cycleDurationMinutes,
            )
        }
        if (rate.status != VehicleRentalAllocationStatus.READY) {
            return VehicleRentalAllocationAssessment(
                status = rate.status,
                periodAmountEgp = rate.periodAmountEgp,
                coverageMinutes = rate.coverageMinutes,
                reason = rate.reason,
            )
        }

        val duration = cycleDurationMinutes
            ?: return VehicleRentalAllocationAssessment(
                status = VehicleRentalAllocationStatus.NEEDS_DATA,
                rateEgpPerMinute = rate.rateEgpPerMinute,
                periodAmountEgp = rate.periodAmountEgp,
                coverageMinutes = rate.coverageMinutes,
                reason = "Complete ride and empty-return duration before allocating rental.",
            )
        val coverage = requireNotNull(rate.coverageMinutes)
        if (!duration.isFinite() || duration <= 0.0 || duration > coverage) {
            return VehicleRentalAllocationAssessment(
                status = VehicleRentalAllocationStatus.INVALID_INPUT,
                rateEgpPerMinute = rate.rateEgpPerMinute,
                periodAmountEgp = rate.periodAmountEgp,
                coverageMinutes = coverage,
                cycleDurationMinutes = duration,
                reason = "Cycle duration must be positive and no longer than the selected rental period.",
            )
        }

        val allocation = requireNotNull(rate.rateEgpPerMinute) * duration
        val amount = requireNotNull(rate.periodAmountEgp)
        if (!allocation.isFinite() || allocation !in 0.0..amount) {
            return VehicleRentalAllocationAssessment(
                status = VehicleRentalAllocationStatus.INVALID_INPUT,
                rateEgpPerMinute = rate.rateEgpPerMinute,
                periodAmountEgp = amount,
                coverageMinutes = coverage,
                cycleDurationMinutes = duration,
                reason = "Rental allocation exceeded the selected period amount.",
            )
        }

        return VehicleRentalAllocationAssessment(
            status = VehicleRentalAllocationStatus.READY,
            allocatedCostEgp = allocation,
            rateEgpPerMinute = rate.rateEgpPerMinute,
            periodAmountEgp = amount,
            coverageMinutes = coverage,
            cycleDurationMinutes = duration,
        )
    }
}
