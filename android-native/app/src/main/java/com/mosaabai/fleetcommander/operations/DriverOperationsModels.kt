package com.mosaabai.fleetcommander.operations

import java.util.UUID
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Driver-entered local operating assumptions. Null means not configured, never zero.
 * Values are specific to the vehicle currently used by the driver.
 */
data class VehicleOperatingProfile(
    val fuelConsumptionLitersPer100Km: Double? = null,
    val fuelPriceEgpPerLiter: Double? = null,
    val maintenanceCostEgpPerKm: Double? = null,
    val minimumNetPerHourEgp: Double? = null,
    val minimumNetPerKmEgp: Double? = null,
    val updatedAtEpochMillis: Long,
)

enum class RideLogProvider {
    UBER,
    DIDI,
    INDRIVE,
    OTHER,
}

enum class RideLogStatus {
    ACCEPTED,
    COMPLETED,
    SKIPPED,
    CANCELLED,
    EXPIRED,
}

/**
 * One manually confirmed operational event. Completed rides keep actual driver payout
 * and actual costs distinct from the earlier estimated net shown by the offer calculator.
 */
data class RideHistoryRecord(
    val id: String,
    val provider: RideLogProvider,
    val status: RideLogStatus,
    val recordedAtEpochMillis: Long,
    val estimatedFareEgp: Double? = null,
    val estimatedNetEgp: Double? = null,
    val actualDriverPayoutEgp: Double? = null,
    val actualTotalDistanceKm: Double? = null,
    val actualDurationMinutes: Double? = null,
    val actualFuelCostEgp: Double? = null,
    val actualMaintenanceCostEgp: Double? = null,
    val actualOtherCostsEgp: Double? = null,
    /** Stable ID of the originating notification offer, when this outcome is linked to a live recommendation. */
    val sourceOfferId: String? = null,
    /** Coarse driver-entered area key; never a raw address or GPS coordinate. */
    val zoneId: String? = null,
    /** Search/wait time spent in this zone before accepting this completed ride. */
    val waitBeforeRideMinutes: Double? = null,
) {
    /** Null until every amount needed for an actual net calculation is supplied. */
    fun actualNetEgpOrNull(): Double? {
        val payout = actualDriverPayoutEgp ?: return null
        val fuel = actualFuelCostEgp ?: return null
        val maintenance = actualMaintenanceCostEgp ?: return null
        val other = actualOtherCostsEgp ?: return null
        return (payout - fuel - maintenance - other).takeIf { it.isFinite() }
    }
}

/**
 * A driver-confirmed, complete operating window in one coarse zone.
 * observedAtEpochMillis is the real end of the window; recordedAtEpochMillis is when
 * the driver entered it. They are intentionally separate to prevent backfilled data
 * from becoming falsely fresh.
 */
data class ZoneOperatingSample(
    val id: String,
    val zoneId: String,
    val recordedAtEpochMillis: Long,
    val observedAtEpochMillis: Long,
    val actualNetEgp: Double,
    val operatingMinutes: Double,
    val operatingKilometers: Double,
)

object ZoneOperatingSampleRules {
    const val MAX_ZONE_ID_LENGTH = 64
    const val MAX_OPERATING_SAMPLES = 500
    const val MAX_ABSOLUTE_NET_EGP = 1_000_000.0
    const val MAX_OPERATING_MINUTES = 24.0 * 60.0
    const val MAX_OPERATING_KILOMETERS = 10_000.0
    const val MAX_LOOKBACK_MILLIS = 6L * 60L * 60L * 1000L
    const val MAX_FRESHNESS_MILLIS = 15L * 60L * 1000L

    /** Strict local Cairo clock input: yyyy-MM-dd HH:mm. */
    fun parseObservedAtEpochMillis(value: String): Long? {
        val input = value.trim()
        if (!Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}").matches(input)) return null
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("Africa/Cairo")
        }
        val position = ParsePosition(0)
        val parsed = formatter.parse(input, position) ?: return null
        if (position.index != input.length || formatter.format(parsed) != input) return null
        return parsed.time
    }

    fun validate(sample: ZoneOperatingSample) {
        val parsedId = try {
            UUID.fromString(sample.id)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Zone operating sample ID must be a canonical UUID")
        }
        require(parsedId.toString() == sample.id) { "Zone operating sample ID must be a canonical UUID" }
        require(sample.zoneId == sample.zoneId.trim() &&
            sample.zoneId.isNotBlank() &&
            sample.zoneId.length <= MAX_ZONE_ID_LENGTH
        ) { "Zone ID must be a non-blank trimmed label of at most $MAX_ZONE_ID_LENGTH characters" }
        require(sample.recordedAtEpochMillis > 0L && sample.observedAtEpochMillis > 0L) {
            "Zone sample timestamps must be positive"
        }
        require(sample.observedAtEpochMillis <= sample.recordedAtEpochMillis) {
            "Zone window end cannot be later than the time it was recorded"
        }
        require(sample.actualNetEgp.isFinite() &&
            kotlin.math.abs(sample.actualNetEgp) <= MAX_ABSOLUTE_NET_EGP
        ) { "Zone sample net must be finite and within the supported range" }
        require(sample.operatingMinutes.isFinite() &&
            sample.operatingMinutes in 1.0..MAX_OPERATING_MINUTES
        ) { "Zone operating time must be between 1 minute and 24 hours" }
        require(sample.operatingKilometers.isFinite() &&
            sample.operatingKilometers > 0.0 &&
            sample.operatingKilometers <= MAX_OPERATING_KILOMETERS
        ) { "Zone operating distance must be greater than zero and within the supported range" }
    }

    fun key(zoneId: String): String = zoneId.trim().lowercase(Locale.ROOT)
}

data class DriverOperationsState(
    val vehicleProfile: VehicleOperatingProfile? = null,
    val rideHistory: List<RideHistoryRecord> = emptyList(),
    val decisionSnapshots: List<RideDecisionSnapshot> = emptyList(),
    val zoneOperatingSamples: List<ZoneOperatingSample> = emptyList(),
)

object DriverOperationsRules {
    const val MAX_RIDE_RECORDS = 500
    const val MAX_DECISION_SNAPSHOTS = 500
    const val MAX_ZONE_OPERATING_SAMPLES = ZoneOperatingSampleRules.MAX_OPERATING_SAMPLES
    private const val MAX_RIDE_AMOUNT_EGP = 1_000_000.0
    private const val MAX_RIDE_DISTANCE_KM = 10_000.0
    private const val MAX_RIDE_DURATION_MINUTES = 10_080.0

    fun validateProfile(profile: VehicleOperatingProfile) {
        require(profile.updatedAtEpochMillis >= 0L) { "Profile timestamp cannot be negative" }
        require(listOf(
            profile.fuelConsumptionLitersPer100Km,
            profile.fuelPriceEgpPerLiter,
            profile.maintenanceCostEgpPerKm,
            profile.minimumNetPerHourEgp,
            profile.minimumNetPerKmEgp,
        ).any { it != null }) { "At least one vehicle setting must be provided" }
        profile.fuelConsumptionLitersPer100Km?.let {
            require(it.isFinite() && it in 1.0..50.0) { "Fuel consumption must be between 1 and 50 L/100 km" }
        }
        profile.fuelPriceEgpPerLiter?.let {
            require(it.isFinite() && it > 0.0 && it <= 10_000.0) { "Fuel price must be greater than zero and no more than 10,000 EGP/litre" }
        }
        profile.maintenanceCostEgpPerKm?.let {
            require(it.isFinite() && it in 0.0..1_000.0) { "Maintenance cost per km is outside the supported range" }
        }
        profile.minimumNetPerHourEgp?.let {
            require(it.isFinite() && it in 0.0..100_000.0) { "Hourly target is outside the supported range" }
        }
        profile.minimumNetPerKmEgp?.let {
            require(it.isFinite() && it in 0.0..10_000.0) { "Per-km target is outside the supported range" }
        }
    }

    fun validateRecord(record: RideHistoryRecord) {
        val parsedId = try {
            UUID.fromString(record.id)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Ride record ID must be a canonical UUID")
        }
        require(parsedId.toString() == record.id) { "Ride record ID must be a canonical UUID" }
        require(record.recordedAtEpochMillis >= 0L) { "Ride record timestamp cannot be negative" }

        fun checkOptional(
            name: String,
            value: Double?,
            allowZero: Boolean = true,
            maximum: Double = MAX_RIDE_AMOUNT_EGP,
        ) {
            value ?: return
            require(value.isFinite()) { "$name must be finite" }
            require(if (allowZero) value >= 0.0 else value > 0.0) { "$name is outside the supported range" }
            require(value <= maximum) { "$name exceeds the supported maximum" }
        }

        checkOptional("estimatedFareEgp", record.estimatedFareEgp)
        record.estimatedNetEgp?.let {
            require(it.isFinite() && kotlin.math.abs(it) <= MAX_RIDE_AMOUNT_EGP) {
                "estimatedNetEgp is outside the supported range"
            }
        }
        checkOptional("actualDriverPayoutEgp", record.actualDriverPayoutEgp)
        checkOptional("actualTotalDistanceKm", record.actualTotalDistanceKm, allowZero = false, maximum = MAX_RIDE_DISTANCE_KM)
        checkOptional("actualDurationMinutes", record.actualDurationMinutes, allowZero = false, maximum = MAX_RIDE_DURATION_MINUTES)
        checkOptional("actualFuelCostEgp", record.actualFuelCostEgp)
        checkOptional("actualMaintenanceCostEgp", record.actualMaintenanceCostEgp)
        checkOptional("actualOtherCostsEgp", record.actualOtherCostsEgp)
        record.sourceOfferId?.let {
            require(it.isNotBlank() && it.length <= 128 && it == it.trim()) {
                "sourceOfferId must be a non-blank stable identifier of at most 128 characters"
            }
        }
        record.zoneId?.let {
            require(record.status == RideLogStatus.COMPLETED) {
                "Zone outcomes can be attached only to completed rides"
            }
            require(it.length <= 64 && it.matches(Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}:_-]{0,63}"))) {
                "zoneId must be a short stable area key without spaces, addresses, or coordinates"
            }
        }
        record.waitBeforeRideMinutes?.let {
            require(record.zoneId != null) { "Waiting time requires a zoneId" }
            require(it.isFinite() && it in 0.0..1_440.0) {
                "waitBeforeRideMinutes must be between 0 and 1,440"
            }
        }
        require((record.zoneId == null) == (record.waitBeforeRideMinutes == null)) {
            "Zone ID and pre-ride waiting time must be supplied together"
        }

        if (record.status == RideLogStatus.COMPLETED) {
            require(record.actualDriverPayoutEgp != null) { "A completed ride needs its actual driver payout" }
            require(record.actualTotalDistanceKm != null) { "A completed ride needs its actual distance" }
            require(record.actualDurationMinutes != null) { "A completed ride needs its actual duration" }
            require(record.actualFuelCostEgp != null) { "A completed ride needs its actual fuel cost" }
            require(record.actualMaintenanceCostEgp != null) { "A completed ride needs its actual maintenance cost" }
            require(record.actualOtherCostsEgp != null) { "A completed ride needs its other actual costs (use zero when none)" }
            require(record.actualNetEgpOrNull() != null) { "Actual net calculation is invalid" }
        } else {
            require(
                record.actualDriverPayoutEgp == null &&
                    record.actualTotalDistanceKm == null &&
                    record.actualDurationMinutes == null &&
                    record.actualFuelCostEgp == null &&
                    record.actualMaintenanceCostEgp == null &&
                    record.actualOtherCostsEgp == null,
            ) {
                "Non-completed outcomes must not contain actual-trip financial values"
            }
        }
    }

    fun validateState(state: DriverOperationsState) {
        require(state.rideHistory.size <= MAX_RIDE_RECORDS) { "Too many ride-history records" }
        require(state.decisionSnapshots.size <= MAX_DECISION_SNAPSHOTS) { "Too many decision snapshots" }
        require(state.zoneOperatingSamples.size <= MAX_ZONE_OPERATING_SAMPLES) { "Too many zone operating samples" }
        state.vehicleProfile?.let(::validateProfile)
        val ids = HashSet<String>(state.rideHistory.size)
        state.rideHistory.forEach {
            validateRecord(it)
            require(ids.add(it.id)) { "Duplicate ride-history record ID" }
        }
        val offerIdentities = HashSet<Pair<String, String>>(state.decisionSnapshots.size)
        state.decisionSnapshots.forEach {
            RideDecisionSnapshotRules.validate(it)
            require(offerIdentities.add(RideDecisionSnapshotRules.identityKey(it))) {
                "Duplicate decision snapshot provider/offer identity"
            }
        }
        val sampleIds = HashSet<String>(state.zoneOperatingSamples.size)
        state.zoneOperatingSamples.forEach {
            ZoneOperatingSampleRules.validate(it)
            require(sampleIds.add(it.id)) { "Duplicate zone operating sample ID" }
        }
    }

    /** Preserve the first decision captured for an offer; repeated delivery is idempotent. */
    fun appendSnapshot(
        state: DriverOperationsState,
        snapshot: RideDecisionSnapshot,
    ): DriverOperationsState {
        validateState(state)
        RideDecisionSnapshotRules.validate(snapshot)
        val identity = RideDecisionSnapshotRules.identityKey(snapshot)
        val existing = state.decisionSnapshots.firstOrNull {
            RideDecisionSnapshotRules.identityKey(it) == identity
        }
        if (existing != null) {
            // Preserve the first recommendation and economics. A later fresh GPS signal
            // may enrich only missing coarse-zone metadata; it cannot rewrite the decision.
            if (existing.zoneId == null && snapshot.zoneId != null) {
                val enriched = existing.copy(
                    zoneId = snapshot.zoneId,
                    waitBeforeRideMinutes = snapshot.waitBeforeRideMinutes,
                )
                val updated = state.decisionSnapshots.map {
                    if (RideDecisionSnapshotRules.identityKey(it) == identity) enriched else it
                }
                return state.copy(decisionSnapshots = updated).also(::validateState)
            }
            return state
        }
        check(state.decisionSnapshots.size < MAX_DECISION_SNAPSHOTS) {
            "سجل قرارات العروض ممتلئ (500). أوقفنا حفظ قرارات جديدة لحماية السجل الحالي؛ لم تُحذف أي لقطات سابقة، ولا تتوفر أداة أرشفة داخل التطبيق حاليًا."
        }
        val updated = (state.decisionSnapshots + snapshot)
            .sortedBy { it.capturedAtEpochMillis }
        return state.copy(decisionSnapshots = updated).also(::validateState)
    }

 
    /**
     * Keep every driver-confirmed window for auditability. At capacity, reject explicitly;
     * never evict evidence that may have informed earlier recommendations.
     */
    fun appendZoneOperatingSample(
        state: DriverOperationsState,
        sample: ZoneOperatingSample,
    ): DriverOperationsState {
        validateState(state)
        ZoneOperatingSampleRules.validate(sample)
        require(state.zoneOperatingSamples.none { it.id == sample.id }) {
            "Duplicate zone operating sample ID"
        }
        check(state.zoneOperatingSamples.size < MAX_ZONE_OPERATING_SAMPLES) {
            "سجل نوافذ التشغيل ممتلئ (500). لم تُحذف أي عينة؛ احذف السجلات يدويًا قبل الإضافة."
        }
        return state.copy(
            zoneOperatingSamples = (state.zoneOperatingSamples + sample)
                .sortedBy { it.observedAtEpochMillis }
        ).also(::validateState)
    }

    fun append(
        state: DriverOperationsState,
        record: RideHistoryRecord,
    ): DriverOperationsState {
        validateState(state)
        validateRecord(record)
        val existingIndex = state.rideHistory.indexOfFirst { it.id == record.id }
        if (existingIndex >= 0) {
            val updated = state.rideHistory.toMutableList().apply {
                set(existingIndex, record)
            }.sortedBy { it.recordedAtEpochMillis }
            return state.copy(rideHistory = updated).also(::validateState)
        }
        check(state.rideHistory.size < MAX_RIDE_RECORDS) {
            "دفتر الرحلات ممتلئ (500). أوقفنا إضافة رحلات جديدة لحماية السجل الحالي؛ لم تُحذف أي سجلات سابقة، ولا تتوفر أداة أرشفة داخل التطبيق حاليًا."
        }
        val updated = (state.rideHistory + record).sortedBy { it.recordedAtEpochMillis }
        return state.copy(rideHistory = updated).also(::validateState)
    }
}

/** Summaries are based only on manually logged completed rides with actual net available. */
data class RideHistorySummary(
    val completedCount: Int,
    val acceptedCount: Int,
    val skippedCount: Int,
    val cancelledCount: Int,
    val expiredCount: Int,
    val actualNetTotalEgp: Double?,
    val actualDistanceTotalKm: Double,
    val actualTimeTotalMinutes: Double,
    val averageActualNetPerHourEgp: Double?,
    val comparedEstimateCount: Int,
    /** Positive means actual net exceeded the earlier estimate; negative means it was overestimated. */
    val averageActualMinusEstimatedNetEgp: Double?,
)

object RideHistoryAnalytics {
    fun summarize(records: List<RideHistoryRecord>): RideHistorySummary {
        records.forEach(DriverOperationsRules::validateRecord)
        val completed = records.filter { it.status == RideLogStatus.COMPLETED }
        val actualNets = completed.mapNotNull(RideHistoryRecord::actualNetEgpOrNull)
        val allHaveNet = completed.isNotEmpty() && actualNets.size == completed.size
        val totalNet = actualNets.sum().takeIf { allHaveNet && it.isFinite() }
        val estimateDeltas = completed.mapNotNull { record ->
            val actual = record.actualNetEgpOrNull() ?: return@mapNotNull null
            val estimate = record.estimatedNetEgp ?: return@mapNotNull null
            (actual - estimate).takeIf { it.isFinite() }
        }
        val averageEstimateDelta = estimateDeltas.average().takeIf { estimateDeltas.isNotEmpty() && it.isFinite() }
        val totalMinutes = completed.mapNotNull { it.actualDurationMinutes }.sum()
        val averagePerHour = if (totalNet != null && totalMinutes > 0.0) {
            totalNet / (totalMinutes / 60.0)
        } else null
        return RideHistorySummary(
            completedCount = completed.size,
            acceptedCount = records.count { it.status == RideLogStatus.ACCEPTED },
            skippedCount = records.count { it.status == RideLogStatus.SKIPPED },
            cancelledCount = records.count { it.status == RideLogStatus.CANCELLED },
            expiredCount = records.count { it.status == RideLogStatus.EXPIRED },
            actualNetTotalEgp = totalNet,
            actualDistanceTotalKm = completed.mapNotNull { it.actualTotalDistanceKm }.sum(),
            actualTimeTotalMinutes = totalMinutes,
            averageActualNetPerHourEgp = averagePerHour?.takeIf { it.isFinite() },
            comparedEstimateCount = estimateDeltas.size,
            averageActualMinusEstimatedNetEgp = averageEstimateDelta,
        )
    }
}
