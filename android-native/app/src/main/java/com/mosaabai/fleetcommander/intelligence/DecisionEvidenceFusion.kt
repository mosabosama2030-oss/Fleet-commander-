package com.mosaabai.fleetcommander.intelligence

/** Decision facts that must be supported by an identified local producer. */
enum class DecisionEvidenceDimension {
    OFFER,
    GPS_TELEMETRY,
    SHIFT_STATE,
    VEHICLE_PROFILE,
    ZONE_HISTORY,
    CONFIRMED_ROUTE,
}

/**
 * Producers currently represented by the app's local architecture.
 *
 * This is a provenance contract, not a claim that every producer is enabled on every device.
 * No live Maps, traffic, market-demand, or LLM provider is an evidence source here.
 */
enum class DecisionEvidenceSource {
    ACCESSIBILITY_READER,
    NOTIFICATION_LISTENER,
    GPS_FOREGROUND_SERVICE,
    DRIVER_INPUT,
    ENCRYPTED_LOCAL_STORE,
    DRIVER_CONFIRMED_ROUTE,
    /** Normalized in-app offer feed; the upstream notification/accessibility producer may vary. */
    LOCAL_OFFER_PIPELINE,
    /** Current local shift and vehicle state assembled from encrypted records plus driver inputs. */
    LOCAL_OPERATIONAL_CONTEXT;

    fun supports(dimension: DecisionEvidenceDimension): Boolean = when (this) {
        ACCESSIBILITY_READER,
        NOTIFICATION_LISTENER,
        LOCAL_OFFER_PIPELINE -> dimension == DecisionEvidenceDimension.OFFER

        GPS_FOREGROUND_SERVICE -> dimension == DecisionEvidenceDimension.GPS_TELEMETRY

        DRIVER_INPUT -> dimension in setOf(
            DecisionEvidenceDimension.OFFER,
            DecisionEvidenceDimension.SHIFT_STATE,
            DecisionEvidenceDimension.VEHICLE_PROFILE,
        )

        ENCRYPTED_LOCAL_STORE -> dimension in setOf(
            DecisionEvidenceDimension.SHIFT_STATE,
            DecisionEvidenceDimension.VEHICLE_PROFILE,
            DecisionEvidenceDimension.ZONE_HISTORY,
        )

        LOCAL_OPERATIONAL_CONTEXT -> dimension in setOf(
            DecisionEvidenceDimension.SHIFT_STATE,
            DecisionEvidenceDimension.VEHICLE_PROFILE,
        )

        DRIVER_CONFIRMED_ROUTE -> dimension == DecisionEvidenceDimension.CONFIRMED_ROUTE
    }
}

/** One bounded observation emitted by an adapter at the edge of the domain layer. */
data class DecisionEvidenceObservation(
    val dimension: DecisionEvidenceDimension,
    val source: DecisionEvidenceSource,
    val observedAtEpochMillis: Long,
    /** Ratio of required fields known and valid, in [0, 1]. This is coverage, not truth probability. */
    val completeness: Double,
    /** Number of independent observations behind this evidence item. Must be positive. */
    val sampleCount: Int = 1,
)

/** Explicit per-decision evidence requirements; no hidden thresholds are applied by the scorer. */
data class DecisionEvidenceRequirement(
    val dimension: DecisionEvidenceDimension,
    val maximumAgeMillis: Long,
    val minimumSamples: Int = 1,
    val weight: Double = 1.0,
    val required: Boolean = true,
)

enum class DecisionEvidenceReadiness {
    BLOCKED_REQUIRED_EVIDENCE,
    LIMITED_EVIDENCE,
    READY_FOR_DRIVER_REVIEW,
}

enum class DecisionEvidenceDimensionStatus {
    AVAILABLE,
    MISSING,
    INVALID,
    FUTURE,
    STALE,
}

/**
 * Score for one evidence dimension. Only the best valid observation is selected;
 * repeated or correlated observations never increase the dimension's weight.
 */
data class DecisionEvidenceDimensionResult(
    val dimension: DecisionEvidenceDimension,
    val required: Boolean,
    val status: DecisionEvidenceDimensionStatus,
    val selectedSource: DecisionEvidenceSource?,
    val selectedObservedAtEpochMillis: Long?,
    val ageMillis: Long?,
    val score: Double,
    val candidateCount: Int,
)

/**
 * A transparent evidence-coverage report. [evidenceScore] is a deterministic heuristic,
 * not a calibrated probability, model confidence, forecast accuracy, or profit guarantee.
 */
data class DecisionEvidenceFusionReport(
    val readiness: DecisionEvidenceReadiness,
    val evidenceScore: Double,
    val minimumScoreForDriverReview: Double,
    val dimensions: List<DecisionEvidenceDimensionResult>,
    val missingRequiredDimensions: List<DecisionEvidenceDimension>,
    val ignoredObservationCount: Int,
)

/**
 * Cross-feature evidence gate for Fleet Commander's deterministic engines.
 *
 * Per observation:
 *   freshness = clamp(1 - age / maximumAge, 0, 1)
 *   sampleMaturity = min(sampleCount / minimumSamples, 1)
 *   dimensionScore = freshness * completeness * sampleMaturity
 *
 * Overall score:
 *   sum(dimensionScore * dimensionWeight) / sum(dimensionWeight)
 *
 * Any absent, invalid, future-dated, or stale required dimension blocks driver review,
 * regardless of the aggregate score. This class does not make ride or movement decisions.
 */
object DecisionEvidenceFusionEngine {
    fun evaluate(
        nowEpochMillis: Long,
        observations: List<DecisionEvidenceObservation>,
        requirements: List<DecisionEvidenceRequirement>,
        minimumScoreForDriverReview: Double = DEFAULT_MINIMUM_SCORE_FOR_DRIVER_REVIEW,
    ): DecisionEvidenceFusionReport {
        require(nowEpochMillis > 0L) { "nowEpochMillis must be positive" }
        require(requirements.isNotEmpty()) { "At least one evidence requirement is needed" }
        require(
            minimumScoreForDriverReview.isFinite() &&
                minimumScoreForDriverReview in 0.0..1.0
        ) { "minimumScoreForDriverReview must be between zero and one" }

        require(requirements.map { it.dimension }.distinct().size == requirements.size) {
            "Evidence requirements must contain each dimension only once"
        }
        requirements.forEach { requirement ->
            require(requirement.maximumAgeMillis > 0L) {
                "maximumAgeMillis must be positive for ${requirement.dimension}"
            }
            require(requirement.minimumSamples > 0) {
                "minimumSamples must be positive for ${requirement.dimension}"
            }
            require(requirement.weight.isFinite() && requirement.weight > 0.0) {
                "weight must be finite and positive for ${requirement.dimension}"
            }
        }

        val totalWeight = requirements.sumOf { it.weight }
        require(totalWeight.isFinite() && totalWeight > 0.0) {
            "Total evidence weight must be finite and positive"
        }

        val dimensionResults = requirements.map { requirement ->
            assessDimension(
                nowEpochMillis = nowEpochMillis,
                observations = observations.filter { it.dimension == requirement.dimension },
                requirement = requirement,
            )
        }

        val weightedScore = dimensionResults.zip(requirements).sumOf { (result, requirement) ->
            result.score * requirement.weight
        }
        val overallScore = (weightedScore / totalWeight).coerceIn(0.0, 1.0)
        val missingRequired = dimensionResults
            .filter { it.required && it.status != DecisionEvidenceDimensionStatus.AVAILABLE }
            .map { it.dimension }

        val readiness = when {
            missingRequired.isNotEmpty() -> DecisionEvidenceReadiness.BLOCKED_REQUIRED_EVIDENCE
            overallScore < minimumScoreForDriverReview -> DecisionEvidenceReadiness.LIMITED_EVIDENCE
            else -> DecisionEvidenceReadiness.READY_FOR_DRIVER_REVIEW
        }

        val selectedCount = dimensionResults.count { it.selectedSource != null }
        return DecisionEvidenceFusionReport(
            readiness = readiness,
            evidenceScore = overallScore,
            minimumScoreForDriverReview = minimumScoreForDriverReview,
            dimensions = dimensionResults,
            missingRequiredDimensions = missingRequired,
            ignoredObservationCount = (observations.size - selectedCount).coerceAtLeast(0),
        )
    }

    private fun assessDimension(
        nowEpochMillis: Long,
        observations: List<DecisionEvidenceObservation>,
        requirement: DecisionEvidenceRequirement,
    ): DecisionEvidenceDimensionResult {
        if (observations.isEmpty()) {
            return emptyResult(requirement, DecisionEvidenceDimensionStatus.MISSING)
        }

        val assessed = observations.map { observation ->
            assessObservation(nowEpochMillis, observation, requirement)
        }
        val usable = assessed.filter { it.status == CandidateStatus.AVAILABLE }
            .sortedWith(
                compareByDescending<AssessedObservation> { it.score }
                    .thenByDescending { it.observation.observedAtEpochMillis }
                    .thenBy { it.observation.source.name }
            )
        val selected = usable.firstOrNull()

        if (selected != null) {
            return DecisionEvidenceDimensionResult(
                dimension = requirement.dimension,
                required = requirement.required,
                status = DecisionEvidenceDimensionStatus.AVAILABLE,
                selectedSource = selected.observation.source,
                selectedObservedAtEpochMillis = selected.observation.observedAtEpochMillis,
                ageMillis = selected.ageMillis,
                score = selected.score,
                candidateCount = observations.size,
            )
        }

        val dimensionStatus = when {
            assessed.any { it.status == CandidateStatus.STALE } ->
                DecisionEvidenceDimensionStatus.STALE

            assessed.any { it.status == CandidateStatus.FUTURE } ->
                DecisionEvidenceDimensionStatus.FUTURE

            else -> DecisionEvidenceDimensionStatus.INVALID
        }
        return emptyResult(requirement, dimensionStatus, observations.size)
    }

    private fun assessObservation(
        nowEpochMillis: Long,
        observation: DecisionEvidenceObservation,
        requirement: DecisionEvidenceRequirement,
    ): AssessedObservation {
        if (!observation.source.supports(observation.dimension)) {
            return AssessedObservation(observation, CandidateStatus.INVALID)
        }
        if (observation.observedAtEpochMillis <= 0L) {
            return AssessedObservation(observation, CandidateStatus.INVALID)
        }
        if (observation.observedAtEpochMillis > nowEpochMillis) {
            return AssessedObservation(observation, CandidateStatus.FUTURE)
        }
        if (!observation.completeness.isFinite() || observation.completeness !in 0.0..1.0) {
            return AssessedObservation(observation, CandidateStatus.INVALID)
        }
        if (observation.sampleCount <= 0) {
            return AssessedObservation(observation, CandidateStatus.INVALID)
        }

        val ageMillis = nowEpochMillis - observation.observedAtEpochMillis
        if (ageMillis > requirement.maximumAgeMillis) {
            return AssessedObservation(observation, CandidateStatus.STALE, ageMillis = ageMillis)
        }

        val freshness = (1.0 - ageMillis.toDouble() / requirement.maximumAgeMillis.toDouble())
            .coerceIn(0.0, 1.0)
        val sampleMaturity = (
            observation.sampleCount.toDouble() / requirement.minimumSamples.toDouble()
        ).coerceIn(0.0, 1.0)
        val score = (freshness * observation.completeness * sampleMaturity)
            .takeIf { it.isFinite() }
            ?.coerceIn(0.0, 1.0)
            ?: 0.0

        return AssessedObservation(
            observation = observation,
            status = CandidateStatus.AVAILABLE,
            ageMillis = ageMillis,
            score = score,
        )
    }

    private fun emptyResult(
        requirement: DecisionEvidenceRequirement,
        status: DecisionEvidenceDimensionStatus,
        candidateCount: Int = 0,
    ) = DecisionEvidenceDimensionResult(
        dimension = requirement.dimension,
        required = requirement.required,
        status = status,
        selectedSource = null,
        selectedObservedAtEpochMillis = null,
        ageMillis = null,
        score = 0.0,
        candidateCount = candidateCount,
    )

    private enum class CandidateStatus { AVAILABLE, INVALID, FUTURE, STALE }

    private data class AssessedObservation(
        val observation: DecisionEvidenceObservation,
        val status: CandidateStatus,
        val ageMillis: Long? = null,
        val score: Double = 0.0,
    )

    const val DEFAULT_MINIMUM_SCORE_FOR_DRIVER_REVIEW = 0.60
}
