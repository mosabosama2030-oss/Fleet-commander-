package com.mosaabai.fleetcommander.operations

enum class MaintenanceCalibrationStatus {
    INSUFFICIENT_DATA,
    READY,
}

data class MaintenanceCalibrationAssessment(
    val status: MaintenanceCalibrationStatus,
    val sampleCount: Int,
    val requiredSampleCount: Int,
    val medianEgpPerKm: Double? = null,
    val meanEgpPerKm: Double? = null,
    val lowerQuartileEgpPerKm: Double? = null,
    val upperQuartileEgpPerKm: Double? = null,
    val minimumEgpPerKm: Double? = null,
    val maximumEgpPerKm: Double? = null,
)

/**
 * Read-only calibration from completed rides with actual maintenance cost and distance.
 * The five-sample minimum is a conservative product guard, not a statistical confidence claim.
 * This engine never writes the suggested value back to the vehicle profile.
 */
object MaintenanceCalibrationEngine {
    const val REQUIRED_SAMPLE_COUNT = 5

    fun assess(records: List<RideHistoryRecord>): MaintenanceCalibrationAssessment {
        records.forEach(DriverOperationsRules::validateRecord)
        val samples = records.asSequence()
            .filter { it.status == RideLogStatus.COMPLETED }
            .mapNotNull { record ->
                val maintenance = record.actualMaintenanceCostEgp ?: return@mapNotNull null
                val distance = record.actualTotalDistanceKm
                    ?.takeIf { it.isFinite() && it > 0.0 }
                    ?: return@mapNotNull null
                (maintenance / distance).takeIf { it.isFinite() && it >= 0.0 }
            }
            .sorted()
            .toList()

        if (samples.size < REQUIRED_SAMPLE_COUNT) {
            return MaintenanceCalibrationAssessment(
                status = MaintenanceCalibrationStatus.INSUFFICIENT_DATA,
                sampleCount = samples.size,
                requiredSampleCount = REQUIRED_SAMPLE_COUNT,
            )
        }

        val mean = samples.average()
        val median = quantile(samples, 0.50)
        val lower = quantile(samples, 0.25)
        val upper = quantile(samples, 0.75)
        return MaintenanceCalibrationAssessment(
            status = MaintenanceCalibrationStatus.READY,
            sampleCount = samples.size,
            requiredSampleCount = REQUIRED_SAMPLE_COUNT,
            medianEgpPerKm = median,
            meanEgpPerKm = mean.takeIf { it.isFinite() },
            lowerQuartileEgpPerKm = lower,
            upperQuartileEgpPerKm = upper,
            minimumEgpPerKm = samples.first(),
            maximumEgpPerKm = samples.last(),
        )
    }

    private fun quantile(sorted: List<Double>, probability: Double): Double {
        val position = (sorted.size - 1) * probability
        val lowerIndex = kotlin.math.floor(position).toInt()
        val upperIndex = kotlin.math.ceil(position).toInt()
        val fraction = position - lowerIndex
        val lower = sorted[lowerIndex]
        val upper = sorted[upperIndex]
        return (lower + (upper - lower) * fraction).takeIf { it.isFinite() }
            ?: throw IllegalArgumentException("Maintenance calibration quantile is not finite")
    }
}
