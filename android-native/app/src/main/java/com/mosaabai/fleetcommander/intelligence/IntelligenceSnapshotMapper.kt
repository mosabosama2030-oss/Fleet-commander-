package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogStatus
import com.mosaabai.fleetcommander.operations.ZoneOperatingSample

/**
 * Builds the kernel snapshot from evidence the app already stores.
 *
 * Nothing is invented here:
 * - only COMPLETED rides whose actual net is fully computable become trips;
 * - a ride without a positive actual distance keeps its net but carries no
 *   kilometre figure, so kilometre algorithms skip it instead of dividing by zero;
 * - zones come only from driver-confirmed operating windows.
 *
 * The artifact's twelve-district grid and its demand-heat column are deliberately
 * absent: the app has no measured demand source, so heat stays unknown and any
 * algorithm that needs it reports NEEDS_DATA.
 */
object IntelligenceSnapshotMapper {
    fun fromRideHistory(
        rides: List<RideHistoryRecord>,
        zoneSamples: List<ZoneOperatingSample> = emptyList(),
        shift: IntelligenceShiftBounds = IntelligenceShiftBounds(),
        nowEpochMillis: Long,
        layerScores: Map<IntelligenceFamily, Double> = emptyMap(),
    ): IntelligenceSnapshot {
        require(nowEpochMillis > 0L) { "Snapshot time must be positive" }

        val trips = rides
            .asSequence()
            .filter { it.status == RideLogStatus.COMPLETED }
            .mapNotNull { ride -> ride.toIntelligenceTripOrNull() }
            .sortedWith(compareBy({ it.recordedAtEpochMillis }, { it.id }))
            .toList()

        return IntelligenceSnapshot(
            nowEpochMillis = nowEpochMillis,
            trips = trips,
            zones = summarizeZones(zoneSamples),
            shift = shift,
            lastActivityAtEpochMillis = trips.lastOrNull()?.recordedAtEpochMillis,
            layerScores = layerScores,
        )
    }

    fun summarizeZones(zoneSamples: List<ZoneOperatingSample>): List<IntelligenceZoneStats> =
        zoneSamples
            .filter { it.zoneId.isNotBlank() }
            .groupBy { it.zoneId }
            .map { (zoneId, samples) ->
                IntelligenceZoneStats(
                    zoneId = zoneId,
                    netEgp = samples.sumOf { it.actualNetEgp },
                    kilometers = samples.sumOf { it.operatingKilometers },
                    minutes = samples.sumOf { it.operatingMinutes },
                    sampleCount = samples.size,
                )
            }
            .sortedBy { it.zoneId }

    private fun RideHistoryRecord.toIntelligenceTripOrNull(): IntelligenceTrip? {
        val net = actualNetEgpOrNull() ?: return null
        if (!net.isFinite()) return null
        return IntelligenceTrip(
            id = id,
            recordedAtEpochMillis = recordedAtEpochMillis,
            netEgp = net,
            kilometers = actualTotalDistanceKm?.takeIf { it.isFinite() && it > 0.0 },
            durationMinutes = actualDurationMinutes?.takeIf { it.isFinite() && it > 0.0 },
            zoneId = zoneId?.trim()?.takeIf { it.isNotEmpty() },
            provider = provider.name,
            waitBeforeRideMinutes = waitBeforeRideMinutes?.takeIf { it.isFinite() && it >= 0.0 },
        )
    }
}
