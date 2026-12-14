package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus

enum class ZoneEvidenceMaturity { EXPLORATORY, LIMITED, PROVISIONAL }

data class ZonePerformanceEstimate(
    val zoneId: String,
    val rideCount: Int,
    val providers: Map<RideLogProvider, Int>,
    val totalActualNetEgp: Double,
    val totalOperatingKilometers: Double,
    val totalOnlineMinutes: Double,
    val realizedNetPerHourEgp: Double,
    val realizedNetPerKmEgp: Double,
    val latestObservedAtEpochMillis: Long,
    val maturity: ZoneEvidenceMaturity,
) {
    fun toInMotionEstimate(
        nowEpochMillis: Long,
        maximumAgeMillis: Long = 15L * 60L * 1000L,
        minimumSamples: Int = 5,
    ): InMotionZoneEstimate? {
        if (nowEpochMillis < 0L || maximumAgeMillis <= 0L || minimumSamples <= 0) return null
        if (rideCount < minimumSamples || nowEpochMillis < latestObservedAtEpochMillis) return null
        if (nowEpochMillis - latestObservedAtEpochMillis > maximumAgeMillis) return null
        if (!realizedNetPerHourEgp.isFinite() || realizedNetPerHourEgp < 0.0) return null
        if (!realizedNetPerKmEgp.isFinite() || realizedNetPerKmEgp < 0.0) return null
        return InMotionZoneEstimate(
            zoneId = zoneId,
            realizedNetPerHourEgp = realizedNetPerHourEgp,
            realizedNetPerKmEgp = realizedNetPerKmEgp,
            sampleCount = rideCount,
            observedAtEpochMillis = latestObservedAtEpochMillis,
        )
    }
}

data class ZoneOutcomeIntelligenceReport(
    val totalRideRecords: Int,
    val completedRecordsInWindow: Int,
    val eligibleRideCount: Int,
    val missingZoneIdCount: Int,
    val missingWaitTimeCount: Int,
    val incompleteActualMetricsCount: Int,
    val outsideWindowCount: Int,
    val zones: List<ZonePerformanceEstimate>,
)

/**
 * Retrospective local zone aggregation:
 * net/hour = sum(actual net) / sum(pre-offer wait + ride duration) * 60
 * net/km = sum(actual net) / sum(actual operating kilometres)
 *
 * Skipped offers are not zero-revenue rides. Missing zone, search-wait, or actual metrics
 * exclude the record instead of silently inserting zero. This is not live demand.
 */
object ZoneOutcomeIntelligenceEngine {
    const val LIMITED_SAMPLE_MINIMUM = 5
    const val PROVISIONAL_SAMPLE_MINIMUM = 20
    const val DEFAULT_MAX_AGE_MILLIS = 30L * 24L * 60L * 60L * 1000L

    private data class EligibleRide(
        val record: RideHistoryRecord,
        val netEgp: Double,
        val distanceKm: Double,
        val onlineMinutes: Double,
    )

    fun analyze(
        records: List<RideHistoryRecord>,
        nowEpochMillis: Long,
        maximumAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS,
    ): ZoneOutcomeIntelligenceReport {
        require(nowEpochMillis >= 0L) { "nowEpochMillis cannot be negative" }
        require(maximumAgeMillis > 0L) { "maximumAgeMillis must be positive" }
        records.forEach(DriverOperationsRules::validateRecord)

        val completed = records.filter { it.status == RideLogStatus.COMPLETED }
        val cutoff = (nowEpochMillis - maximumAgeMillis).coerceAtLeast(0L)
        var outsideWindow = 0
        var missingZone = 0
        var missingWait = 0
        var incompleteActual = 0
        val eligible = mutableListOf<EligibleRide>()

        completed.forEach { record ->
            if (record.recordedAtEpochMillis !in cutoff..nowEpochMillis) {
                outsideWindow++
                return@forEach
            }
            if (record.originZoneId.isNullOrBlank()) {
                missingZone++
                return@forEach
            }
            val waitMinutes = record.preOfferWaitMinutes
            if (waitMinutes == null) {
                missingWait++
                return@forEach
            }
            val net = record.actualNetEgpOrNull()
            val distance = record.actualTotalDistanceKm
            val rideMinutes = record.actualDurationMinutes
            if (net == null || distance == null || rideMinutes == null ||
                !net.isFinite() || !distance.isFinite() || distance <= 0.0 ||
                !rideMinutes.isFinite() || rideMinutes <= 0.0
            ) {
                incompleteActual++
                return@forEach
            }
            val onlineMinutes = waitMinutes + rideMinutes
            if (!onlineMinutes.isFinite() || onlineMinutes <= 0.0) {
                incompleteActual++
                return@forEach
            }
            eligible += EligibleRide(record, net, distance, onlineMinutes)
        }

        val estimates = eligible.groupBy { requireNotNull(it.record.originZoneId) }
            .map { (zoneId, cohort) ->
                val net = cohort.sumOf { it.netEgp }
                val distance = cohort.sumOf { it.distanceKm }
                val minutes = cohort.sumOf { it.onlineMinutes }
                val perHour = net / (minutes / 60.0)
                val perKm = net / distance
                ZonePerformanceEstimate(
                    zoneId = zoneId,
                    rideCount = cohort.size,
                    providers = cohort.groupingBy { it.record.provider }.eachCount(),
                    totalActualNetEgp = net,
                    totalOperatingKilometers = distance,
                    totalOnlineMinutes = minutes,
                    realizedNetPerHourEgp = perHour,
                    realizedNetPerKmEgp = perKm,
                    latestObservedAtEpochMillis = cohort.maxOf { it.record.recordedAtEpochMillis },
                    maturity = when {
                        cohort.size >= PROVISIONAL_SAMPLE_MINIMUM -> ZoneEvidenceMaturity.PROVISIONAL
                        cohort.size >= LIMITED_SAMPLE_MINIMUM -> ZoneEvidenceMaturity.LIMITED
                        else -> ZoneEvidenceMaturity.EXPLORATORY
                    },
                )
            }
            .filter {
                it.totalActualNetEgp.isFinite() &&
                    it.totalOperatingKilometers.isFinite() &&
                    it.totalOnlineMinutes.isFinite() &&
                    it.realizedNetPerHourEgp.isFinite() &&
                    it.realizedNetPerKmEgp.isFinite()
            }
            .sortedWith(
                compareByDescending<ZonePerformanceEstimate> { it.realizedNetPerHourEgp }
                    .thenByDescending { it.rideCount }
                    .thenBy { it.zoneId }
            )

        return ZoneOutcomeIntelligenceReport(
            totalRideRecords = records.size,
            completedRecordsInWindow = completed.size - outsideWindow,
            eligibleRideCount = eligible.size,
            missingZoneIdCount = missingZone,
            missingWaitTimeCount = missingWait,
            incompleteActualMetricsCount = incompleteActual,
            outsideWindowCount = outsideWindow,
            zones = estimates,
        )
    }
}
