package com.mosaabai.fleetcommander.economics

/**
 * FC-ASST-06: offline mirror of the captain-confirmed platform commission inputs.
 *
 * Source: Human Director in-app chat, 14 Dec 2026 at 23:19 (Africa/Cairo).
 * All money is integer EGP minor units (piastres). No clock, network, Android API,
 * provider SDK, or java.time dependency is used. Completion time is supplied by
 * the caller; the UNKNOWN DiDi time-band mapping is never inferred here.
 */
object PlatformCommissionSchedule {
    const val UBER_RIDES_PER_CHARGE: Long = 10L
    const val UBER_CHARGE_MINOR: Long = 10_000L
    const val DIDI_PERCENTAGE_BASIS_POINTS: Long = 800L
    const val DIDI_FIXED_FEE_MIN_MINOR: Long = 800L
    const val DIDI_FIXED_FEE_MAX_MINOR: Long = 1_600L

    /** Captain-confirmed minimum net contribution per total operating kilometre. */
    const val CAPTAIN_MIN_NET_PER_OPERATING_KM_MINOR: Long = 1_000L

    enum class Platform {
        UBER,
        DIDI,
        CAREEM,
        INDRIVE,
        OTHER,
    }

    enum class SettlementScope {
        DRIVER_ACCOUNT,
        VEHICLE,
    }

    enum class Status {
        CALCULATED,
        NEEDS_INPUT,
        INVALID_INPUT,
    }

    enum class Evidence {
        VERIFIED,
        PROPOSED,
        UNKNOWN,
    }

    enum class Reason {
        COMPLETED_AT_REQUIRED,
        COMPLETED_AT_INVALID,
        UBER_SETTLEMENT_SCOPE_REQUIRED,
        UBER_COMPLETED_RIDE_ORDINAL_REQUIRED,
        UBER_COMPLETED_RIDE_ORDINAL_INVALID,
        DIDI_GROSS_FARE_REQUIRED,
        DIDI_GROSS_FARE_INVALID,
        DIDI_FIXED_FEE_REQUIRED,
        DIDI_FIXED_FEE_EVIDENCE_REQUIRED,
        DIDI_FIXED_FEE_OUT_OF_RANGE,
        UNSUPPORTED_PLATFORM_POLICY,
        CALCULATION_OVERFLOW,
    }

    data class CommissionInput(
        val platform: Platform?,
        /** Explicit instant in epoch milliseconds; this class never reads the device clock. */
        val completedAtEpochMillis: Long?,
        /** Number of the just-completed ride within the stated settlement cycle (1-based). */
        val completedRideOrdinal: Long? = null,
        val settlementScope: SettlementScope? = null,
        /** DiDi gross fare in piastres before the percentage fee. */
        val grossFareMinor: Long? = null,
        /** DiDi fixed fee actually observed for this offer/settlement, in piastres. */
        val didiFixedFeeMinor: Long? = null,
        /** Opaque reference to the source that states the selected DiDi fixed fee. */
        val didiFixedFeeEvidenceRef: String? = null,
    )

    data class CommissionResult(
        val status: Status,
        val reason: Reason? = null,
        val platform: Platform? = null,
        val commissionMinor: Long? = null,
        val percentageMinor: Long? = null,
        val fixedFeeMinor: Long? = null,
        val settlementScope: SettlementScope? = null,
        val completedAtEpochMillis: Long? = null,
        val evidenceRef: String? = null,
        val evidence: Evidence = Evidence.UNKNOWN,
        /** True only on the tenth, twentieth, etc. completed Uber ride in the supplied cycle. */
        val uberChargeEvent: Boolean? = null,
    )

    data class OperatingDistanceInput(
        /** Empty approach from current position to pickup. */
        val pickupApproachMeters: Long?,
        /** Passenger-carrying trip distance. */
        val passengerTripMeters: Long?,
        /** Expected/recorded empty return after drop-off; null is unknown, not zero. */
        val emptyReturnMeters: Long?,
    )

    enum class DistanceStatus {
        COMPLETE,
        NEEDS_DATA,
        INVALID_INPUT,
    }

    enum class DistanceReason {
        PICKUP_APPROACH_REQUIRED,
        PASSENGER_TRIP_REQUIRED,
        EMPTY_RETURN_REQUIRED,
        DISTANCE_MUST_BE_NON_NEGATIVE,
        TOTAL_DISTANCE_OVERFLOW,
        TOTAL_DISTANCE_MUST_BE_POSITIVE,
    }

    data class OperatingDistanceResult(
        val status: DistanceStatus,
        val totalOperatingMeters: Long? = null,
        val emptyReturnMeters: Long? = null,
        val reason: DistanceReason? = null,
        val missingInputs: List<String> = emptyList(),
    )

    fun calculate(input: CommissionInput): CommissionResult {
        val platform = input.platform
            ?: return needs(Reason.UNSUPPORTED_PLATFORM_POLICY)

        val completionTime = input.completedAtEpochMillis
            ?: return needs(Reason.COMPLETED_AT_REQUIRED, platform)
        if (completionTime < 0L) {
            return invalid(Reason.COMPLETED_AT_INVALID, platform)
        }

        return when (platform) {
            Platform.UBER -> calculateUber(input, completionTime)
            Platform.DIDI -> calculateDidi(input, completionTime)
            Platform.CAREEM,
            Platform.INDRIVE,
            Platform.OTHER -> needs(
                reason = Reason.UNSUPPORTED_PLATFORM_POLICY,
                platform = platform,
            )
        }
    }

    private fun calculateUber(
        input: CommissionInput,
        completionTime: Long,
    ): CommissionResult {
        val scope = input.settlementScope
            ?: return needs(Reason.UBER_SETTLEMENT_SCOPE_REQUIRED, Platform.UBER)
        val ordinal = input.completedRideOrdinal
            ?: return needs(Reason.UBER_COMPLETED_RIDE_ORDINAL_REQUIRED, Platform.UBER)
        if (ordinal <= 0L) {
            return invalid(Reason.UBER_COMPLETED_RIDE_ORDINAL_INVALID, Platform.UBER)
        }

        val due = ordinal % UBER_RIDES_PER_CHARGE == 0L
        return CommissionResult(
            status = Status.CALCULATED,
            platform = Platform.UBER,
            commissionMinor = if (due) UBER_CHARGE_MINOR else 0L,
            settlementScope = scope,
            completedAtEpochMillis = completionTime,
            evidence = Evidence.VERIFIED,
            uberChargeEvent = due,
        )
    }

    private fun calculateDidi(
        input: CommissionInput,
        completionTime: Long,
    ): CommissionResult {
        val grossFare = input.grossFareMinor
            ?: return needs(Reason.DIDI_GROSS_FARE_REQUIRED, Platform.DIDI)
        if (grossFare <= 0L) {
            return invalid(Reason.DIDI_GROSS_FARE_INVALID, Platform.DIDI)
        }

        val fixedFee = input.didiFixedFeeMinor
            ?: return needs(Reason.DIDI_FIXED_FEE_REQUIRED, Platform.DIDI)
        val evidenceRef = input.didiFixedFeeEvidenceRef?.trim()
        if (evidenceRef.isNullOrEmpty() || evidenceRef.length > 128) {
            return needs(Reason.DIDI_FIXED_FEE_EVIDENCE_REQUIRED, Platform.DIDI)
        }
        if (fixedFee !in DIDI_FIXED_FEE_MIN_MINOR..DIDI_FIXED_FEE_MAX_MINOR) {
            return CommissionResult(
                status = Status.NEEDS_INPUT,
                reason = Reason.DIDI_FIXED_FEE_OUT_OF_RANGE,
                platform = Platform.DIDI,
                completedAtEpochMillis = completionTime,
                evidence = Evidence.PROPOSED,
            )
        }

        val percentage = try {
            // Half-up rounding to the nearest piastre, using checked Long arithmetic.
            Math.addExact(
                Math.multiplyExact(grossFare, DIDI_PERCENTAGE_BASIS_POINTS),
                5_000L,
            ) / 10_000L
        } catch (_: ArithmeticException) {
            return needs(Reason.CALCULATION_OVERFLOW, Platform.DIDI)
        }
        val total = try {
            Math.addExact(percentage, fixedFee)
        } catch (_: ArithmeticException) {
            return needs(Reason.CALCULATION_OVERFLOW, Platform.DIDI)
        }

        return CommissionResult(
            status = Status.CALCULATED,
            platform = Platform.DIDI,
            commissionMinor = total,
            percentageMinor = percentage,
            fixedFeeMinor = fixedFee,
            completedAtEpochMillis = completionTime,
            evidenceRef = evidenceRef,
            evidence = Evidence.VERIFIED,
        )
    }

    /**
     * Adds pickup approach + passenger trip + empty return.
     * Every leg is explicit; callers must pass 0 only when a zero leg is confirmed.
     * This helper reports distance only. It invents no empty-return estimate or threshold.
     */
    fun totalOperatingDistance(input: OperatingDistanceInput): OperatingDistanceResult {
        val missing = buildList {
            if (input.pickupApproachMeters == null) add("pickupApproachMeters")
            if (input.passengerTripMeters == null) add("passengerTripMeters")
            if (input.emptyReturnMeters == null) add("emptyReturnMeters")
        }
        if (missing.isNotEmpty()) {
            val reason = when (missing.first()) {
                "pickupApproachMeters" -> DistanceReason.PICKUP_APPROACH_REQUIRED
                "passengerTripMeters" -> DistanceReason.PASSENGER_TRIP_REQUIRED
                else -> DistanceReason.EMPTY_RETURN_REQUIRED
            }
            return OperatingDistanceResult(
                status = DistanceStatus.NEEDS_DATA,
                reason = reason,
                missingInputs = missing,
            )
        }

        val pickup = requireNotNull(input.pickupApproachMeters)
        val passenger = requireNotNull(input.passengerTripMeters)
        val emptyReturn = requireNotNull(input.emptyReturnMeters)
        if (pickup < 0L || passenger < 0L || emptyReturn < 0L) {
            return OperatingDistanceResult(
                status = DistanceStatus.INVALID_INPUT,
                reason = DistanceReason.DISTANCE_MUST_BE_NON_NEGATIVE,
            )
        }

        val total = try {
            Math.addExact(Math.addExact(pickup, passenger), emptyReturn)
        } catch (_: ArithmeticException) {
            return OperatingDistanceResult(
                status = DistanceStatus.INVALID_INPUT,
                reason = DistanceReason.TOTAL_DISTANCE_OVERFLOW,
            )
        }
        if (total <= 0L) {
            return OperatingDistanceResult(
                status = DistanceStatus.INVALID_INPUT,
                reason = DistanceReason.TOTAL_DISTANCE_MUST_BE_POSITIVE,
            )
        }

        return OperatingDistanceResult(
            status = DistanceStatus.COMPLETE,
            totalOperatingMeters = total,
            emptyReturnMeters = emptyReturn,
        )
    }

    private fun needs(
        reason: Reason,
        platform: Platform? = null,
    ) = CommissionResult(
        status = Status.NEEDS_INPUT,
        reason = reason,
        platform = platform,
        evidence = Evidence.UNKNOWN,
    )

    private fun invalid(
        reason: Reason,
        platform: Platform? = null,
    ) = CommissionResult(
        status = Status.INVALID_INPUT,
        reason = reason,
        platform = platform,
        evidence = Evidence.UNKNOWN,
    )
}
