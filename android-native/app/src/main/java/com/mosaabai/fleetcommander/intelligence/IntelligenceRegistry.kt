package com.mosaabai.fleetcommander.intelligence

/** One family's roll-up for the dashboard card. */
data class FamilySummary(
    val family: IntelligenceFamily,
    val activeCount: Int,
    val needsDataCount: Int,
    val invalidCount: Int,
    val averageScore: Double?,
)

/**
 * The single entry point the UI and the later layers use.
 *
 * The registry grows one family per layer: this build registers families 1 and 2, so
 * the dashboard shows twenty live algorithms and the remaining five families stay
 * visibly empty until their layer lands instead of pretending to compute.
 */
object IntelligenceRegistry {
    val definitions: List<AlgorithmDefinition> =
        SensingAlgorithms.definitions + EconomicsAlgorithms.definitions

    fun definitionsOf(family: IntelligenceFamily): List<AlgorithmDefinition> =
        definitions.filter { it.family == family }

    fun coverageByFamily(): Map<IntelligenceFamily, Int> =
        IntelligenceFamily.entries.associateWith { family -> definitionsOf(family).size }

    fun run(definition: AlgorithmDefinition, snapshot: IntelligenceSnapshot): AlgorithmSignal =
        toSignal(definition, definition.run(snapshot))

    fun runAll(
        snapshot: IntelligenceSnapshot,
        family: IntelligenceFamily? = null,
    ): List<AlgorithmSignal> =
        definitions
            .filter { family == null || it.family == family }
            .map { run(it, snapshot) }

    fun summarize(signals: List<AlgorithmSignal>): List<FamilySummary> =
        IntelligenceFamily.entries.map { family ->
            val familySignals = signals.filter { it.family == family }
            val scores = familySignals.mapNotNull { it.score }
            FamilySummary(
                family = family,
                activeCount = familySignals.count { it.status == AlgorithmRunStatus.ACTIVE },
                needsDataCount = familySignals.count { it.status == AlgorithmRunStatus.NEEDS_DATA },
                invalidCount = familySignals.count { it.status == AlgorithmRunStatus.INVALID_INPUT },
                averageScore = if (scores.isEmpty()) null else scores.sum() / scores.size,
            )
        }

    /** Family averages, the input the meta layer will consume in a later layer. */
    fun familyScores(signals: List<AlgorithmSignal>): Map<IntelligenceFamily, Double> =
        summarize(signals)
            .mapNotNull { summary -> summary.averageScore?.let { summary.family to it } }
            .toMap()

    private fun toSignal(definition: AlgorithmDefinition, outcome: AlgorithmOutcome): AlgorithmSignal =
        when (outcome) {
            is AlgorithmOutcome.Computed -> AlgorithmSignal(
                algorithmId = definition.id,
                arabicName = definition.arabicName,
                englishName = definition.englishName,
                family = definition.family,
                status = AlgorithmRunStatus.ACTIVE,
                score = IntelligenceMath.clampScore(outcome.score),
                valueArabic = outcome.valueArabic,
                confidencePercent = IntelligenceMath.clampScore(outcome.confidencePercent),
                evidenceCount = outcome.evidenceCount,
                missingInputs = emptyList(),
                inputArabic = definition.inputArabic,
                explainArabic = definition.explainArabic,
            )

            is AlgorithmOutcome.Missing -> AlgorithmSignal(
                algorithmId = definition.id,
                arabicName = definition.arabicName,
                englishName = definition.englishName,
                family = definition.family,
                status = AlgorithmRunStatus.NEEDS_DATA,
                score = null,
                valueArabic = "NEEDS_DATA — بانتظار: " + outcome.missingInputs.joinToString("، "),
                confidencePercent = 0.0,
                evidenceCount = 0,
                missingInputs = outcome.missingInputs,
                inputArabic = definition.inputArabic,
                explainArabic = definition.explainArabic,
            )

            is AlgorithmOutcome.Invalid -> AlgorithmSignal(
                algorithmId = definition.id,
                arabicName = definition.arabicName,
                englishName = definition.englishName,
                family = definition.family,
                status = AlgorithmRunStatus.INVALID_INPUT,
                score = null,
                valueArabic = outcome.reasonArabic,
                confidencePercent = 0.0,
                evidenceCount = 0,
                missingInputs = emptyList(),
                inputArabic = definition.inputArabic,
                explainArabic = definition.explainArabic,
            )
        }
}
