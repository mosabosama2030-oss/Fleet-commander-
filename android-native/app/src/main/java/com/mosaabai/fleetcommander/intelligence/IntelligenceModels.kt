package com.mosaabai.fleetcommander.intelligence

/**
 * Shared vocabulary of the Fleet Commander intelligence kernel.
 *
 * The kernel ports the seven families of the driver's React artifact into
 * deterministic Kotlin that runs offline on the phone. Every algorithm reads one
 * immutable [IntelligenceSnapshot] and returns one [AlgorithmOutcome].
 *
 * Rule that governs this whole package: a value the app never measured is never
 * replaced by a default, a guess, or a sample number. When an input is absent the
 * algorithm returns [AlgorithmOutcome.Missing] and the UI shows NEEDS_DATA with
 * the Arabic name of what is missing.
 */
enum class IntelligenceFamily(
    val order: Int,
    val arabicName: String,
    val englishName: String,
) {
    SENSING(1, "الاستشعار والتنظيف", "Sensing & Cleaning"),
    ECONOMICS(2, "الاقتصاد", "Economics"),
    FORECASTING(3, "التنبؤ", "Forecasting"),
    OPTIMIZATION(4, "التحسين", "Optimization"),
    DECISION(5, "القرار والاستكشاف", "Decision & Exploration"),
    LEARNING(6, "التعلم والتشابه", "Learning & Similarity"),
    META(7, "الذكاء الفوقي", "Meta Intelligence"),
}

/** Whether an algorithm actually ran, or why it did not. */
enum class AlgorithmRunStatus {
    ACTIVE,
    NEEDS_DATA,
    INVALID_INPUT,
}

/**
 * One confirmed, completed trip as the kernel sees it.
 *
 * Only driver-confirmed outcomes reach this type. An offer that was merely shown
 * or skipped is not a trip, and a trip without a fully computed actual net is
 * excluded by [IntelligenceSnapshotMapper] rather than estimated here.
 */
data class IntelligenceTrip(
    val id: String,
    val recordedAtEpochMillis: Long,
    val netEgp: Double,
    val kilometers: Double? = null,
    val durationMinutes: Double? = null,
    val zoneId: String? = null,
    val provider: String? = null,
    val waitBeforeRideMinutes: Double? = null,
    /** Gross fare before commission, when the driver recorded it. Null means unrecorded, never zero. */
    val grossEgp: Double? = null,
    /** Fuel the driver recorded for this trip. Null means unrecorded, never zero. */
    val fuelEgp: Double? = null,
)

/** Driver-confirmed operating evidence for one coarse zone key. */
data class IntelligenceZoneStats(
    val zoneId: String,
    val netEgp: Double,
    val kilometers: Double,
    val minutes: Double,
    val sampleCount: Int,
) {
    val netPerKilometerEgp: Double?
        get() = if (kilometers > 0.0 && netEgp.isFinite()) netEgp / kilometers else null

    val netPerHourEgp: Double?
        get() = if (minutes > 0.0 && netEgp.isFinite()) netEgp / (minutes / 60.0) else null
}

/**
 * The shift envelope the algorithms judge against.
 *
 * Every field is nullable because the driver may not have configured it yet.
 * A null field is unknown, never zero.
 */
data class IntelligenceShiftBounds(
    val targetNetEgp: Double? = null,
    val actualNetEgp: Double? = null,
    val remainingMinutes: Double? = null,
    val remainingKilometers: Double? = null,
    val fuelBudgetEgp: Double? = null,
    val fuelSpentEgp: Double? = null,
    /** Everything spent today other than fuel: rent, maintenance, commission, parking. */
    val otherExpensesEgp: Double? = null,
    /** Hours of the shift already behind the driver; null until the shift is configured. */
    val elapsedShiftHours: Double? = null,
    val minimumNetPerKilometerEgp: Double? = null,
    val minimumNetPerHourEgp: Double? = null,
    val shiftActive: Boolean = false,
) {
    val fuelRemainingEgp: Double?
        get() {
            val budget = fuelBudgetEgp ?: return null
            val spent = fuelSpentEgp ?: return null
            if (!budget.isFinite() || !spent.isFinite()) return null
            return budget - spent
        }
}

/**
 * One immutable read of everything the kernel is allowed to look at.
 *
 * [trips] is chronological (oldest first) so time-series algorithms read it
 * without re-sorting. [zones] carries only driver-confirmed operating evidence.
 * [layerScores] holds the family averages produced by earlier layers; it is empty
 * until the meta layer is reached, which is why meta algorithms report NEEDS_DATA
 * on the first layers.
 */
data class IntelligenceSnapshot(
    val nowEpochMillis: Long,
    val trips: List<IntelligenceTrip> = emptyList(),
    val zones: List<IntelligenceZoneStats> = emptyList(),
    val shift: IntelligenceShiftBounds = IntelligenceShiftBounds(),
    val lastActivityAtEpochMillis: Long? = null,
    val layerScores: Map<IntelligenceFamily, Double> = emptyMap(),
) {
    init {
        require(nowEpochMillis > 0L) { "Snapshot time must be positive" }
    }

    val nets: List<Double>
        get() = trips.map { it.netEgp }

    val completedTripCount: Int
        get() = trips.size

    /** Minutes since the newest confirmed trip, or null when nothing is recorded. */
    val idleMinutes: Double?
        get() {
            val last = lastActivityAtEpochMillis ?: return null
            val elapsed = nowEpochMillis - last
            if (elapsed < 0L) return null
            return elapsed / 60_000.0
        }

    val averageNetPerTripEgp: Double?
        get() = if (trips.isEmpty()) null else nets.sum() / trips.size

    val distinctZones: List<String>
        get() = trips.mapNotNull { it.zoneId }.distinct().sorted()
}

/** What one algorithm produced. */
sealed interface AlgorithmOutcome {
    data class Computed(
        val score: Double,
        val valueArabic: String,
        val confidencePercent: Double,
        val evidenceCount: Int,
    ) : AlgorithmOutcome

    data class Missing(val missingInputs: List<String>) : AlgorithmOutcome

    data class Invalid(val reasonArabic: String) : AlgorithmOutcome
}

/**
 * One algorithm as the registry stores it. [run] is pure: same snapshot, same
 * result, no clock reads, no I/O, no network.
 */
data class AlgorithmDefinition(
    val id: String,
    val arabicName: String,
    val englishName: String,
    val family: IntelligenceFamily,
    val inputArabic: String,
    val explainArabic: String,
    val run: (IntelligenceSnapshot) -> AlgorithmOutcome,
)

/** The presentation-safe result of running one definition. */
data class AlgorithmSignal(
    val algorithmId: String,
    val arabicName: String,
    val englishName: String,
    val family: IntelligenceFamily,
    val status: AlgorithmRunStatus,
    val score: Double?,
    val valueArabic: String,
    val confidencePercent: Double,
    val evidenceCount: Int,
    val missingInputs: List<String>,
    val inputArabic: String,
    val explainArabic: String,
)
