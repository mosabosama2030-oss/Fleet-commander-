package com.mosaabai.fleetcommander.intelligence

/**
 * Pure, offline decision layer for the cost and time that may occur AFTER drop-off.
 *
 * The baseline net value must already include the accepted trip's pickup and trip costs
 * from the local economics engine. This layer adds only explicitly supplied return-empty
 * and post-trip waiting costs; it never interprets missing values as zero.
 */
enum class EvidenceSource {
    LOCAL_ECONOMICS_ENGINE,
    VEHICLE_PROFILE,
    NOTIFICATION,
    DRIVER_INPUT,
    UNKNOWN
}

data class NumericEvidence(
    val value: Double?,
    val source: EvidenceSource,
    val capturedAtEpochMillis: Long? = null
) {
    fun isKnown(): Boolean = value != null &&
        value.isFinite() &&
        source != EvidenceSource.UNKNOWN
}

data class LiveShiftPolicy(
    val minimumNetEgp: Double,
    val minimumNetPerHourEgp: Double,
    val minimumNetPerKmEgp: Double,
    val maxOfferAgeMillis: Long = 120_000L
)

data class LiveShiftDecisionInput(
    val offerCapturedAtEpochMillis: Long,
    val evaluatedAtEpochMillis: Long,

    // From the local economics engine; excludes post-drop-off return and waiting costs.
    val baselineNetEgp: NumericEvidence,

    // Trip values include the approach/pickup leg wherever the economics engine included it.
    val tripDurationMinutes: NumericEvidence,
    val tripDistanceKm: NumericEvidence,

    // These are post-drop-off assumptions. Zero must be entered explicitly when appropriate.
    val returnEmptyDistanceKm: NumericEvidence,
    val returnEmptyDurationMinutes: NumericEvidence,
    val fuelCostPerKmEgp: NumericEvidence,
    val maintenanceCostPerKmEgp: NumericEvidence,
    val postTripWaitMinutes: NumericEvidence,
    val idleCostPerHourEgp: NumericEvidence,

    val policy: LiveShiftPolicy
)

enum class LiveShiftRecommendation {
    ACCEPT,
    WAIT,
    SKIP,
    NEEDS_DATA,
    STALE_OFFER
}

enum class LiveShiftTarget {
    MINIMUM_NET,
    MINIMUM_NET_PER_HOUR,
    MINIMUM_NET_PER_KM
}

data class LiveShiftDecisionAssessment(
    val recommendation: LiveShiftRecommendation,
    val reasonCode: String,
    val missingFields: List<String> = emptyList(),
    val invalidFields: List<String> = emptyList(),
    val failedTargets: List<LiveShiftTarget> = emptyList(),
    val postDropoffCostEgp: Double? = null,
    val adjustedNetEgp: Double? = null,
    val effectiveNetPerHourEgp: Double? = null,
    val effectiveNetPerKmEgp: Double? = null,
    val effectiveDurationMinutes: Double? = null,
    val effectiveDistanceKm: Double? = null
)

object LiveShiftDecisionEngine {
    private data class Field(
        val name: String,
        val evidence: NumericEvidence,
        val allowNegative: Boolean = false,
        val mustBePositive: Boolean = false
    )

    fun assess(input: LiveShiftDecisionInput): LiveShiftDecisionAssessment {
        val policy = input.policy
        if (
            !policy.minimumNetEgp.isFinite() || policy.minimumNetEgp < 0.0 ||
            !policy.minimumNetPerHourEgp.isFinite() || policy.minimumNetPerHourEgp < 0.0 ||
            !policy.minimumNetPerKmEgp.isFinite() || policy.minimumNetPerKmEgp < 0.0 ||
            policy.maxOfferAgeMillis <= 0L
        ) {
            return LiveShiftDecisionAssessment(
                recommendation = LiveShiftRecommendation.NEEDS_DATA,
                reasonCode = "INVALID_POLICY",
                invalidFields = listOf("policy")
            )
        }

        if (
            input.offerCapturedAtEpochMillis <= 0L ||
            input.evaluatedAtEpochMillis < input.offerCapturedAtEpochMillis
        ) {
            return LiveShiftDecisionAssessment(
                recommendation = LiveShiftRecommendation.STALE_OFFER,
                reasonCode = "INVALID_OFFER_TIMESTAMP"
            )
        }

        val offerAge = input.evaluatedAtEpochMillis - input.offerCapturedAtEpochMillis
        if (offerAge > policy.maxOfferAgeMillis) {
            return LiveShiftDecisionAssessment(
                recommendation = LiveShiftRecommendation.STALE_OFFER,
                reasonCode = "OFFER_EXPIRED"
            )
        }

        val fields = listOf(
            Field("baselineNetEgp", input.baselineNetEgp, allowNegative = true),
            Field("tripDurationMinutes", input.tripDurationMinutes, mustBePositive = true),
            Field("tripDistanceKm", input.tripDistanceKm, mustBePositive = true),
            Field("returnEmptyDistanceKm", input.returnEmptyDistanceKm),
            Field("returnEmptyDurationMinutes", input.returnEmptyDurationMinutes),
            Field("fuelCostPerKmEgp", input.fuelCostPerKmEgp),
            Field("maintenanceCostPerKmEgp", input.maintenanceCostPerKmEgp),
            Field("postTripWaitMinutes", input.postTripWaitMinutes),
            Field("idleCostPerHourEgp", input.idleCostPerHourEgp)
        )

        val missing = fields.filterNot { it.evidence.isKnown() }.map { it.name }
        val invalid = fields.filter { field ->
            val value = field.evidence.value
            value != null && value.isFinite() && (
                (!field.allowNegative && value < 0.0) ||
                (field.mustBePositive && value <= 0.0)
            )
        }.map { it.name }

        if (missing.isNotEmpty() || invalid.isNotEmpty()) {
            return LiveShiftDecisionAssessment(
                recommendation = LiveShiftRecommendation.NEEDS_DATA,
                reasonCode = if (invalid.isNotEmpty()) "INVALID_OR_INCOMPLETE_INPUT" else "MISSING_EVIDENCE",
                missingFields = missing,
                invalidFields = invalid
            )
        }

        val baselineNet = input.baselineNetEgp.value!!
        val tripMinutes = input.tripDurationMinutes.value!!
        val tripKm = input.tripDistanceKm.value!!
        val returnKm = input.returnEmptyDistanceKm.value!!
        val returnMinutes = input.returnEmptyDurationMinutes.value!!
        val fuelCostPerKm = input.fuelCostPerKmEgp.value!!
        val maintenancePerKm = input.maintenanceCostPerKmEgp.value!!
        val waitMinutes = input.postTripWaitMinutes.value!!
        val idleCostPerHour = input.idleCostPerHourEgp.value!!

        val postDropoffCost = (
            returnKm * (fuelCostPerKm + maintenancePerKm)
        ) + (waitMinutes / 60.0 * idleCostPerHour)

        val adjustedNet = baselineNet - postDropoffCost
        val effectiveMinutes = tripMinutes + returnMinutes + waitMinutes
        val effectiveKm = tripKm + returnKm

        if (
            !postDropoffCost.isFinite() || !adjustedNet.isFinite() ||
            !effectiveMinutes.isFinite() || effectiveMinutes <= 0.0 ||
            !effectiveKm.isFinite() || effectiveKm <= 0.0
        ) {
            return LiveShiftDecisionAssessment(
                recommendation = LiveShiftRecommendation.NEEDS_DATA,
                reasonCode = "CALCULATION_OUT_OF_RANGE",
                invalidFields = listOf("calculated_metrics")
            )
        }

        val netPerHour = adjustedNet / (effectiveMinutes / 60.0)
        val netPerKm = adjustedNet / effectiveKm
        if (!netPerHour.isFinite() || !netPerKm.isFinite()) {
            return LiveShiftDecisionAssessment(
                recommendation = LiveShiftRecommendation.NEEDS_DATA,
                reasonCode = "CALCULATION_OUT_OF_RANGE",
                invalidFields = listOf("calculated_metrics")
            )
        }

        val failedTargets = buildList {
            if (adjustedNet < policy.minimumNetEgp) add(LiveShiftTarget.MINIMUM_NET)
            if (netPerHour < policy.minimumNetPerHourEgp) add(LiveShiftTarget.MINIMUM_NET_PER_HOUR)
            if (netPerKm < policy.minimumNetPerKmEgp) add(LiveShiftTarget.MINIMUM_NET_PER_KM)
        }

        val recommendation = when {
            adjustedNet <= 0.0 -> LiveShiftRecommendation.SKIP
            failedTargets.isEmpty() -> LiveShiftRecommendation.ACCEPT
            else -> LiveShiftRecommendation.WAIT
        }

        val reason = when (recommendation) {
            LiveShiftRecommendation.ACCEPT -> "ALL_CONFIGURED_TARGETS_MET"
            LiveShiftRecommendation.WAIT -> "POSITIVE_NET_BELOW_ONE_OR_MORE_TARGETS"
            LiveShiftRecommendation.SKIP -> "NON_POSITIVE_ADJUSTED_NET"
            else -> "UNEXPECTED_DECISION_STATE"
        }

        return LiveShiftDecisionAssessment(
            recommendation = recommendation,
            reasonCode = reason,
            failedTargets = failedTargets,
            postDropoffCostEgp = postDropoffCost,
            adjustedNetEgp = adjustedNet,
            effectiveNetPerHourEgp = netPerHour,
            effectiveNetPerKmEgp = netPerKm,
            effectiveDurationMinutes = effectiveMinutes,
            effectiveDistanceKm = effectiveKm
        )
    }
}
