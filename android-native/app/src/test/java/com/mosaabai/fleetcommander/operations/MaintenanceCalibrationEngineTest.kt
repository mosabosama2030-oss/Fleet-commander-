package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class MaintenanceCalibrationEngineTest {
    private fun ride(
        status: RideLogStatus = RideLogStatus.COMPLETED,
        distance: Double = 10.0,
        maintenance: Double = 20.0,
        timestamp: Long = 100L,
    ) = RideHistoryRecord(
        id = UUID.randomUUID().toString(),
        provider = RideLogProvider.UBER,
        status = status,
        recordedAtEpochMillis = timestamp,
        actualDriverPayoutEgp = if (status == RideLogStatus.COMPLETED) 250.0 else null,
        actualTotalDistanceKm = if (status == RideLogStatus.COMPLETED) distance else null,
        actualDurationMinutes = if (status == RideLogStatus.COMPLETED) 40.0 else null,
        actualFuelCostEgp = if (status == RideLogStatus.COMPLETED) 30.0 else null,
        actualMaintenanceCostEgp = if (status == RideLogStatus.COMPLETED) maintenance else null,
        actualOtherCostsEgp = if (status == RideLogStatus.COMPLETED) 5.0 else null,
    )

    @Test
    fun fewerThanFiveCompletedActualRidesDoesNotProduceCalibration() {
        val assessment = MaintenanceCalibrationEngine.assess(
            listOf(ride(), ride(timestamp = 200L), ride(timestamp = 300L), ride(status = RideLogStatus.SKIPPED)),
        )
        assertEquals(MaintenanceCalibrationStatus.INSUFFICIENT_DATA, assessment.status)
        assertEquals(3, assessment.sampleCount)
        assertEquals(5, assessment.requiredSampleCount)
        assertNull(assessment.medianEgpPerKm)
    }

    @Test
    fun medianAndQuartilesResistOneLargeMaintenanceOutlier() {
        val records = listOf(
            ride(maintenance = 10.0, timestamp = 100L),
            ride(maintenance = 20.0, timestamp = 200L),
            ride(maintenance = 30.0, timestamp = 300L),
            ride(maintenance = 40.0, timestamp = 400L),
            ride(maintenance = 1_000.0, timestamp = 500L),
        )
        val assessment = MaintenanceCalibrationEngine.assess(records)
        assertEquals(MaintenanceCalibrationStatus.READY, assessment.status)
        assertEquals(5, assessment.sampleCount)
        assertEquals(3.0, assessment.medianEgpPerKm!!, 0.0001)
        assertEquals(22.0, assessment.meanEgpPerKm!!, 0.0001)
        assertEquals(2.0, assessment.lowerQuartileEgpPerKm!!, 0.0001)
        assertEquals(4.0, assessment.upperQuartileEgpPerKm!!, 0.0001)
        assertEquals(1.0, assessment.minimumEgpPerKm!!, 0.0001)
        assertEquals(100.0, assessment.maximumEgpPerKm!!, 0.0001)
    }

    @Test
    fun onlyCompletedActualCostPerDistanceSamplesAreIncluded() {
        val records = listOf(
            ride(maintenance = 15.0, timestamp = 100L),
            ride(maintenance = 20.0, timestamp = 200L),
            ride(maintenance = 25.0, timestamp = 300L),
            ride(maintenance = 30.0, timestamp = 400L),
            ride(maintenance = 35.0, timestamp = 500L),
            ride(status = RideLogStatus.SKIPPED, timestamp = 600L),
        )
        val assessment = MaintenanceCalibrationEngine.assess(records)
        assertEquals(5, assessment.sampleCount)
        assertEquals(2.5, assessment.medianEgpPerKm!!, 0.0001)
    }

    @Test
    fun calibrationIsReadOnlyAndDoesNotChangeVehicleProfile() {
        val profile = VehicleOperatingProfile(
            updatedAtEpochMillis = 1L,
            maintenanceCostEgpPerKm = 2.26,
        )
        val assessment = MaintenanceCalibrationEngine.assess(
            (1..5).map { ride(maintenance = it * 10.0, timestamp = it * 100L) },
        )
        assertTrue(assessment.medianEgpPerKm != null)
        assertEquals(2.26, profile.maintenanceCostEgpPerKm!!, 0.0001)
    }
}
