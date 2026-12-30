package com.mosaabai.fleetcommander.intelligence

import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import com.mosaabai.fleetcommander.operations.ZoneOperatingSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mapper is where fabricated data would sneak in, so these tests assert the
 * exclusions as hard as the inclusions: a skipped ride is not a trip, an
 * incomplete cost stack is not a net, and a loss stays a loss.
 */
class IntelligenceSnapshotMapperTest {
    private val now = 1_700_000_000_000L

    private fun ride(
        id: String,
        status: RideLogStatus = RideLogStatus.COMPLETED,
        recordedAt: Long = now - 600_000L,
        payout: Double? = 100.0,
        fuel: Double? = 20.0,
        maintenance: Double? = 5.0,
        other: Double? = 5.0,
        distanceKm: Double? = 10.0,
        durationMinutes: Double? = 30.0,
        zoneId: String? = "nasr-city",
    ) = RideHistoryRecord(
        id = id,
        provider = RideLogProvider.UBER,
        status = status,
        recordedAtEpochMillis = recordedAt,
        actualDriverPayoutEgp = payout,
        actualFuelCostEgp = fuel,
        actualMaintenanceCostEgp = maintenance,
        actualOtherCostsEgp = other,
        actualTotalDistanceKm = distanceKm,
        actualDurationMinutes = durationMinutes,
        zoneId = zoneId,
        waitBeforeRideMinutes = 5.0,
    )

    @Test
    fun keepsOnlyCompletedRidesWithAComputableActualNet() {
        val snapshot = IntelligenceSnapshotMapper.fromRideHistory(
            rides = listOf(
                ride(id = "completed"),
                ride(id = "skipped", status = RideLogStatus.SKIPPED),
                ride(id = "missing-fuel", fuel = null),
                ride(id = "cancelled", status = RideLogStatus.CANCELLED),
            ),
            nowEpochMillis = now,
        )
        assertEquals(listOf("completed"), snapshot.trips.map { it.id })
        assertEquals(70.0, snapshot.trips.single().netEgp, 1e-9)
    }

    @Test
    fun keepsANegativeNetAsRealLossEvidence() {
        val snapshot = IntelligenceSnapshotMapper.fromRideHistory(
            rides = listOf(ride(id = "loss", payout = 50.0, fuel = 60.0)),
            nowEpochMillis = now,
        )
        assertEquals(-20.0, snapshot.trips.single().netEgp, 1e-9)
    }

    @Test
    fun ordersTripsChronologicallyAndUsesTheNewestAsLastActivity() {
        val snapshot = IntelligenceSnapshotMapper.fromRideHistory(
            rides = listOf(
                ride(id = "second", recordedAt = now - 300_000L),
                ride(id = "first", recordedAt = now - 900_000L),
                ride(id = "third", recordedAt = now - 60_000L),
            ),
            nowEpochMillis = now,
        )
        assertEquals(listOf("first", "second", "third"), snapshot.trips.map { it.id })
        assertEquals(now - 60_000L, snapshot.lastActivityAtEpochMillis)
        assertEquals(1.0, snapshot.idleMinutes!!, 1e-9)
    }

    @Test
    fun dropsNonPositiveDistanceInsteadOfInventingOne() {
        val snapshot = IntelligenceSnapshotMapper.fromRideHistory(
            rides = listOf(ride(id = "no-distance", distanceKm = 0.0)),
            nowEpochMillis = now,
        )
        assertNull(snapshot.trips.single().kilometers)
    }

    @Test
    fun blankZoneBecomesNullSoEntropyAsksForData() {
        val snapshot = IntelligenceSnapshotMapper.fromRideHistory(
            rides = listOf(ride(id = "no-zone", zoneId = "   ")),
            nowEpochMillis = now,
        )
        assertNull(snapshot.trips.single().zoneId)
    }

    @Test
    fun aggregatesOperatingWindowsPerZone() {
        val samples = listOf(
            ZoneOperatingSample(
                id = "11111111-1111-1111-1111-111111111111",
                zoneId = "nasr-city",
                observedAtEpochMillis = now - 3_600_000L,
                recordedAtEpochMillis = now - 3_500_000L,
                actualNetEgp = 100.0,
                operatingMinutes = 60.0,
                operatingKilometers = 20.0,
            ),
            ZoneOperatingSample(
                id = "22222222-2222-2222-2222-222222222222",
                zoneId = "nasr-city",
                observedAtEpochMillis = now - 1_800_000L,
                recordedAtEpochMillis = now - 1_700_000L,
                actualNetEgp = 60.0,
                operatingMinutes = 30.0,
                operatingKilometers = 10.0,
            ),
            ZoneOperatingSample(
                id = "33333333-3333-3333-3333-333333333333",
                zoneId = "maadi",
                observedAtEpochMillis = now - 1_000_000L,
                recordedAtEpochMillis = now - 900_000L,
                actualNetEgp = 40.0,
                operatingMinutes = 60.0,
                operatingKilometers = 10.0,
            ),
        )
        val zones = IntelligenceSnapshotMapper.summarizeZones(samples)
        assertEquals(listOf("maadi", "nasr-city"), zones.map { it.zoneId })
        val nasrCity = zones.first { it.zoneId == "nasr-city" }
        assertEquals(160.0, nasrCity.netEgp, 1e-9)
        assertEquals(30.0, nasrCity.kilometers, 1e-9)
        assertEquals(90.0, nasrCity.minutes, 1e-9)
        assertEquals(2, nasrCity.sampleCount)
        assertEquals(160.0 / 30.0, nasrCity.netPerKilometerEgp!!, 1e-9)
        assertEquals(160.0 / 1.5, nasrCity.netPerHourEgp!!, 1e-9)
    }

    @Test
    fun carriesShiftBoundsAndLayerScoresUntouched() {
        val shift = IntelligenceShiftBounds(
            targetNetEgp = 1_000.0,
            actualNetEgp = 400.0,
            remainingMinutes = 180.0,
            remainingKilometers = 120.0,
            fuelBudgetEgp = 300.0,
            fuelSpentEgp = 120.0,
            minimumNetPerKilometerEgp = 10.0,
            minimumNetPerHourEgp = 82.3,
            shiftActive = true,
        )
        val snapshot = IntelligenceSnapshotMapper.fromRideHistory(
            rides = emptyList(),
            shift = shift,
            nowEpochMillis = now,
            layerScores = mapOf(IntelligenceFamily.SENSING to 62.0),
        )
        assertEquals(180.0, snapshot.shift.fuelRemainingEgp!!, 1e-9)
        assertEquals(62.0, snapshot.layerScores[IntelligenceFamily.SENSING]!!, 1e-9)
        assertTrue(snapshot.trips.isEmpty())
        assertNull(snapshot.idleMinutes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsANonPositiveSnapshotTime() {
        IntelligenceSnapshotMapper.fromRideHistory(rides = emptyList(), nowEpochMillis = 0L)
    }
}
