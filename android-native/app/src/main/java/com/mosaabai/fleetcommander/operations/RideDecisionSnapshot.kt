package com.mosaabai.fleetcommander.operations

import java.util.Locale

import com.mosaabai.fleetcommander.shift.ShiftDecisionAssessment
import com.mosaabai.fleetcommander.shift.ShiftDecisionInput
import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.ShiftRecommendation

/**
 * Immutable, local-only record of the exact decision inputs and result shown for one offer.
 *
 * This is a domain contract for the next persistence layer. It intentionally contains
 * structured facts only: never notification text, addresses, raw coordinates, or LLM output.
 */
data class RideDecisionSnapshot(
    val offerId: String,
    val provider: String,
    val capturedAtEpochMillis: Long,
    val recommendation: ShiftRecommendation,
    val estimatedNetEgp: Double?,
    val estimatedNetPerHourEgp: Double?,
    val estimatedNetPerKmEgp: Double?,
    val totalDistanceKm: Double?,
    val fareEgp: Double?,
    val fareBasis: String?,
    val commissionPercent: Double?,
    val pickupDistanceKm: Double?,
    val tripDistanceKm: Double?,
    val emptyReturnDistanceKm: Double?,
    val durationMinutes: Double?,
    val fuelConsumptionLitersPer100Km: Double?,
    val fuelPriceEgpPerLiter: Double?,
    val maintenanceCostEgpPerKm: Double?,
    val otherCostEgp: Double?,
    val inputSources: Map<String, ShiftInputSource>,
    val zoneId: String? = null,
    val waitBeforeRideMinutes: Double? = null,
) {
    companion object {
        fun capture(
            offerId: String,
            provider: String,
            capturedAtEpochMillis: Long,
            input: ShiftDecisionInput,
            assessment: ShiftDecisionAssessment,
            zoneId: String? = null,
            waitBeforeRideMinutes: Double? = null,
        ): RideDecisionSnapshot {
            val snapshot = RideDecisionSnapshot(
                offerId = offerId,
                provider = provider,
                capturedAtEpochMillis = capturedAtEpochMillis,
                recommendation = assessment.recommendation,
                estimatedNetEgp = assessment.netEgp,
                estimatedNetPerHourEgp = assessment.netPerHourEgp,
                estimatedNetPerKmEgp = assessment.netPerKmEgp,
                totalDistanceKm = assessment.totalDistanceKm,
                fareEgp = input.fareEgp.value,
                fareBasis = input.fareBasis.value?.name,
                commissionPercent = input.commissionPercent.value,
                pickupDistanceKm = input.pickupDistanceKm.value,
                tripDistanceKm = input.tripDistanceKm.value,
                emptyReturnDistanceKm = input.emptyReturnDistanceKm.value,
                durationMinutes = input.totalDurationMinutes.value,
                fuelConsumptionLitersPer100Km = input.fuelConsumptionLitersPer100Km.value,
                fuelPriceEgpPerLiter = input.fuelPriceEgpPerLiter.value,
                maintenanceCostEgpPerKm = input.maintenanceCostEgpPerKm.value,
                otherCostEgp = input.otherCostEgp.value,
                inputSources = assessment.provenance.toMap(),
                zoneId = zoneId,
                waitBeforeRideMinutes = waitBeforeRideMinutes,
            )
            RideDecisionSnapshotRules.validate(snapshot)
            return snapshot
        }
    }
}

object RideDecisionSnapshotRules {
    const val MAX_OFFER_ID_LENGTH = 128
    const val MAX_PROVIDER_LENGTH = 32

    /** Offer identifiers are scoped to a provider; IDs may collide across platforms. */
    fun identityKey(provider: String, offerId: String): Pair<String, String> =
        provider.trim().uppercase(Locale.ROOT) to offerId

    fun identityKey(snapshot: RideDecisionSnapshot): Pair<String, String> =
        identityKey(snapshot.provider, snapshot.offerId)

    /**
     * The pending, not-yet-saved decision that [next] is about to replace because it belongs to a
     * different offer or provider. The caller must persist it first or that offer is lost.
     */
    fun displacedBy(
        pending: RideDecisionSnapshot?,
        next: RideDecisionSnapshot,
    ): RideDecisionSnapshot? = pending?.takeIf { identityKey(it) != identityKey(next) }

    fun validate(snapshot: RideDecisionSnapshot) {
        require(snapshot.offerId.isNotBlank() &&
            snapshot.offerId.length <= MAX_OFFER_ID_LENGTH &&
            snapshot.offerId == snapshot.offerId.trim()
        ) { "Snapshot offer ID must be a bounded, non-blank stable identifier" }
        require(snapshot.provider.isNotBlank() && snapshot.provider.length <= MAX_PROVIDER_LENGTH) {
            "Snapshot provider is required"
        }
        require(snapshot.fareBasis == null || snapshot.fareBasis.length <= 64) {
            "Snapshot fare basis is too long"
        }
        require(snapshot.inputSources.size <= 32) { "Snapshot has too many provenance fields" }
        require(snapshot.capturedAtEpochMillis >= 0L) { "Snapshot timestamp cannot be negative" }
        val numericValues = listOf(
            snapshot.estimatedNetEgp,
            snapshot.estimatedNetPerHourEgp,
            snapshot.estimatedNetPerKmEgp,
            snapshot.totalDistanceKm,
            snapshot.fareEgp,
            snapshot.commissionPercent,
            snapshot.pickupDistanceKm,
            snapshot.tripDistanceKm,
            snapshot.emptyReturnDistanceKm,
            snapshot.durationMinutes,
            snapshot.fuelConsumptionLitersPer100Km,
            snapshot.fuelPriceEgpPerLiter,
            snapshot.maintenanceCostEgpPerKm,
            snapshot.otherCostEgp,
        )
        require(numericValues.all { it == null || it.isFinite() }) {
            "Snapshot numeric values must be finite"
        }
        require(snapshot.inputSources.keys.all { it.length <= 64 }) {
            "Snapshot source field names are too long"
        }
        snapshot.zoneId?.let {
            require(it.length <= 64 && it.matches(Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}:_-]{0,63}"))) {
                "Snapshot zone ID must be a short stable cell key"
            }
        }
        snapshot.waitBeforeRideMinutes?.let {
            require(it.isFinite() && it in 0.0..1_440.0) {
                "Snapshot search wait must be between 0 and 1,440 minutes"
            }
        }
        require((snapshot.zoneId == null) == (snapshot.waitBeforeRideMinutes == null)) {
            "Snapshot zone ID and search wait must be supplied together"
        }
    }
}

/** A comparison exists only for a completed outcome with one unambiguous exact offer link. */
data class RideOutcomeSnapshotComparison(
    val offerId: String,
    val estimatedNetEgp: Double,
    val actualNetEgp: Double,
    /** Positive means actual net exceeded the estimate. */
    val actualMinusEstimatedNetEgp: Double,
)

object RideDecisionSnapshotAnalytics {
    fun compare(
        outcome: RideHistoryRecord,
        snapshots: List<RideDecisionSnapshot>,
    ): RideOutcomeSnapshotComparison? {
        if (outcome.status != RideLogStatus.COMPLETED) return null
        val offerId = outcome.sourceOfferId ?: return null
        val expectedIdentity = RideDecisionSnapshotRules.identityKey(outcome.provider.name, offerId)
        val snapshotMatches = snapshots.filter {
            RideDecisionSnapshotRules.identityKey(it) == expectedIdentity
        }
        if (snapshotMatches.size != 1) return null
        val estimate = snapshotMatches.single().estimatedNetEgp ?: return null
        val actual = outcome.actualNetEgpOrNull() ?: return null
        val delta = actual - estimate
        if (!delta.isFinite()) return null
        return RideOutcomeSnapshotComparison(
            offerId = offerId,
            estimatedNetEgp = estimate,
            actualNetEgp = actual,
            actualMinusEstimatedNetEgp = delta,
        )
    }
}
