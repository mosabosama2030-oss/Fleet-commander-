package com.mosaabai.fleetcommander.operations

import java.util.UUID

/**
 * Driver-entered local operating assumptions. Null means not configured, never zero.
 * Values are specific to the vehicle currently used by the driver.
 *
 * blendedFuelCostEgpPerKm is a direct combined cost override for vehicles whose
 * fuel mix (for example CNG + petrol) cannot be represented by the legacy liquid-fuel pair.
 */
enum class VehicleRentalMode {
    PER_SHIFT,
    FULL_DAY,
}

data class VehicleOperatingProfile(
    val fuelConsumptionLitersPer100Km: Double? = null,
    val fuelPriceEgpPerLiter: Double? = null,
    val maintenanceCostEgpPerKm: Double? = null,
    val minimumNetPerHourEgp: Double? = null,
    val minimumNetPerKmEgp: Double? = null,
    val updatedAtEpochMillis: Long,
    val blendedFuelCostEgpPerKm: Double? = null,
    val rentalPerShiftEgp: Double? = null,
    val rentalFullDayEgp: Double? = null,
    val rentalMode: VehicleRentalMode? = null,
    val shiftCoverageMinutes: Double? = null,
    val fullDayCoverageMinutes: Double? = null,
) {
    fun selectedRentalAmountEgp(): Double? = when (rentalMode) {
        VehicleRentalMode.PER_SHIFT -> rentalPerShiftEgp
        VehicleRentalMode.FULL_DAY -> rentalFullDayEgp
        null -> 0.0
    }

    fun selectedRentalCoverageMinutes(): Double? = when (rentalMode) {
        VehicleRentalMode.PER_SHIFT -> shiftCoverageMinutes
        VehicleRentalMode.FULL_DAY -> fullDayCoverageMinutes
        null -> null
    }
}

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

data class DriverOperationsState(
    val vehicleProfile: VehicleOperatingProfile? = null,
    val rideHistory: List<RideHistoryRecord> = emptyList(),
    val decisionSnapshots: List<RideDecisionSnapshot> = emptyList(),
    val zoneOperatingSamples: List<ZoneOperatingSample> = emptyList(),
)

object DriverOperationsRules {
    const val MAX_RIDE_RECORDS = 500
    const val MAX_DECISION_SNAPSHOTS = 500
    const val MAX_ZONE_OPERATING_SAMPLES = 500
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
            profile.blendedFuelCostEgpPerKm,
            profile.rentalPerShiftEgp,
            profile.rentalFullDayEgp,
            profile.rentalMode,
            profile.shiftCoverageMinutes,
            profile.fullDayCoverageMinutes,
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
        profile.blendedFuelCostEgpPerKm?.let {
            require(it.isFinite() && it in 0.0..10_000.0) {
                "Blended fuel cost must be between 0 and 10,000 EGP/km"
            }
        }
        profile.rentalPerShiftEgp?.let {
            require(it.isFinite() && it in 0.0..1_000_000.0) {
                "Per-shift rental must be between 0 and 1,000,000 EGP"
            }
        }
        profile.rentalFullDayEgp?.let {
            require(it.isFinite() && it in 0.0..1_000_000.0) {
                "Full-day rental must be between 0 and 1,000,000 EGP"
            }
        }
        profile.shiftCoverageMinutes?.let {
            require(it.isFinite() && it in 1.0..10_080.0) {
                "Shift rental coverage must be between 1 and 10,080 minutes"
            }
        }
        profile.fullDayCoverageMinutes?.let {
            require(it.isFinite() && it in 1.0..10_080.0) {
                "Full-day rental coverage must be between 1 and 10,080 minutes"
            }
        }
        when (profile.rentalMode) {
            VehicleRentalMode.PER_SHIFT -> require(profile.rentalPerShiftEgp != null) {
                "Per-shift rental mode requires a configured per-shift amount"
            }
            VehicleRentalMode.FULL_DAY -> require(profile.rentalFullDayEgp != null) {
                "Full-day rental mode requires a configured full-day amount"
            }
            null -> Unit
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
        val zoneSampleIds = HashSet<String>(state.zoneOperatingSamples.size)
        state.zoneOperatingSamples.forEach {
            ZoneOperatingSampleRules.validate(it)
            require(zoneSampleIds.add(it.id)) { "Duplicate zone operating sample ID" }
        }
    }

    /** Preserve all observations; refuse overflow instead of silently evicting evidence. */
    fun appendZoneOperatingSample(
        state: DriverOperationsState,
        sample: ZoneOperatingSample,
    ): DriverOperationsState {
        validateState(state)
        ZoneOperatingSampleRules.validate(sample)
        require(state.zoneOperatingSamples.none { it.id == sample.id }) {
            "Duplicate zone operating sample ID"
        }
        require(state.zoneOperatingSamples.none { ZoneOperatingSampleRules.overlaps(it, sample) }) {
            "Operating window overlaps an existing sample; do not double count time or distance"
        }
        require(state.zoneOperatingSamples.size < MAX_ZONE_OPERATING_SAMPLES) {
            "Zone operating sample history is full; explicitly archive records before adding more"
        }
        return state.copy(
            zoneOperatingSamples = (state.zoneOperatingSamples + sample)
                .sortedBy { it.observedAtEpochMillis },
        ).also(::validateState)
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
