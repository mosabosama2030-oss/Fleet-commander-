package com.mosaabai.fleetcommander.operations

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriverOperationsStoreCodecTest {
    private fun fixture(
        version: Int,
        trailingByte: Boolean = false,
        includeProfile: Boolean = false,
    ): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(0x46434F50) // FCOP
                data.writeInt(version)
                data.writeBoolean(includeProfile)
                if (includeProfile) {
                    listOf(8.5, 17.0, 1.25, 140.0, 6.5).forEach { value ->
                        data.writeBoolean(true)
                        data.writeDouble(value)
                    }
                    data.writeLong(1_700_000_000_000L)
                }
                data.writeInt(1) // One preserved ride record.
                data.writeUTF("00000000-0000-4000-8000-000000000001")
                data.writeUTF("DIDI")
                data.writeUTF(if (version >= 4) "COMPLETED" else "SKIPPED")
                data.writeLong(1_700_000_000_000L)
                if (version >= 4) {
                    // Completed-ride data must satisfy the current domain contract.
                    data.writeBoolean(true); data.writeDouble(100.0) // Estimated fare.
                    data.writeBoolean(true); data.writeDouble(75.0) // Estimated net.
                    data.writeBoolean(true); data.writeDouble(90.0) // Actual payout.
                    data.writeBoolean(true); data.writeDouble(8.0) // Actual distance.
                    data.writeBoolean(true); data.writeDouble(30.0) // Actual duration.
                    data.writeBoolean(true); data.writeDouble(12.0) // Fuel.
                    data.writeBoolean(true); data.writeDouble(5.0) // Maintenance.
                    data.writeBoolean(true); data.writeDouble(0.0) // Other costs.
                } else {
                    repeat(8) { data.writeBoolean(false) } // No actual-trip values on skipped records.
                }
                if (version >= 2) {
                    data.writeBoolean(true)
                    data.writeUTF("offer-v2")
                }
                if (version >= 4) {
                    data.writeBoolean(true)
                    data.writeUTF("nasr-city")
                    data.writeBoolean(true)
                    data.writeDouble(12.5)
                }
                if (version >= 3) {
                    data.writeInt(1) // One preserved decision snapshot.
                    data.writeUTF("offer-snapshot")
                    data.writeUTF("DIDI")
                    data.writeLong(1_700_000_000_000L)
                    data.writeUTF("NEEDS_DATA")
                    repeat(5) { data.writeBoolean(false) } // Estimated net/rates, distance, fare.
                    data.writeBoolean(false) // Fare basis.
                    repeat(9) { data.writeBoolean(false) } // Commission through other cost.
                    data.writeInt(0) // No provenance fields.
                    if (version >= 5) {
                        data.writeBoolean(true)
                        data.writeUTF("nasr-city")
                        data.writeBoolean(true)
                        data.writeDouble(7.5)
                    }
                }
                if (version >= 6) {
                    data.writeInt(1)
                    data.writeUTF("00000000-0000-4000-8000-000000000002")
                    data.writeUTF("nasr-city")
                    data.writeLong(1_699_999_000_000L) // Window end.
                    data.writeLong(1_699_999_100_000L) // Manual entry.
                    data.writeDouble(85.0)
                    data.writeDouble(45.0)
                    data.writeDouble(18.0)
                }
                if (version >= 7) {
                    data.writeBoolean(includeProfile)
                    if (includeProfile) {
                        data.writeBoolean(true); data.writeDouble(1.50) // Blended fuel EGP/km.
                        data.writeBoolean(true); data.writeDouble(500.0) // Per-shift rent.
                        data.writeBoolean(true); data.writeDouble(800.0) // Full-day rent.
                        data.writeBoolean(true); data.writeUTF("PER_SHIFT")
                        data.writeBoolean(true); data.writeDouble(600.0) // Shift coverage.
                        data.writeBoolean(true); data.writeDouble(1_440.0) // Full-day coverage.
                    }
                    data.writeInt(if (version >= 3) 1 else 0)
                    if (version >= 3) {
                        data.writeBoolean(true); data.writeDouble(1.50) // Snapshot blended fuel.
                        data.writeBoolean(true); data.writeDouble(25.0) // Snapshot rent allocation.
                    }
                }
                if (version >= 8) {
                    data.writeInt(1) // One reconciled rental period.
                    data.writeUTF("00000000-0000-4000-8000-000000000010")
                    data.writeUTF("PER_SHIFT")
                    data.writeDouble(500.0)
                    data.writeDouble(600.0)
                    data.writeLong(1_700_000_000_000L)
                    data.writeBoolean(true)
                    data.writeLong(if (version >= 9) 1_700_036_000_000L else 1_700_000_600_000L)
                    data.writeInt(3)
                    data.writeUTF("00000000-0000-4000-8000-000000000011")
                    data.writeUTF("PASSENGER_RIDE")
                    data.writeDouble(240.0)
                    data.writeLong(if (version >= 9) 1_700_014_400_000L else 1_700_000_100_000L)
                    if (version >= 9) {
                        data.writeBoolean(true); data.writeLong(1_700_000_000_000L)
                        data.writeBoolean(true); data.writeLong(1_700_014_400_000L)
                    }
                    data.writeUTF("00000000-0000-4000-8000-000000000012")
                    data.writeUTF("SEARCH_WAIT")
                    data.writeDouble(120.0)
                    data.writeLong(if (version >= 9) 1_700_021_600_000L else 1_700_000_340_000L)
                    if (version >= 9) {
                        data.writeBoolean(true); data.writeLong(1_700_014_400_000L)
                        data.writeBoolean(true); data.writeLong(1_700_021_600_000L)
                    }
                    data.writeUTF("00000000-0000-4000-8000-000000000013")
                    data.writeUTF("IDLE_OR_UNUSED")
                    data.writeDouble(240.0)
                    data.writeLong(if (version >= 9) 1_700_036_000_000L else 1_700_000_460_000L)
                    if (version >= 9) {
                        data.writeBoolean(true); data.writeLong(1_700_021_600_000L)
                        data.writeBoolean(true); data.writeLong(1_700_036_000_000L)
                    }
                }
                if (trailingByte) data.writeByte(0x7F)
                Unit
            }
            bytes.toByteArray()
        }

    @Test
    fun decodesEveryLegacyVersionWithoutDroppingHistoryOrSnapshots() {
        for (version in 1..5) {
            val decoded = decodeDriverOperationsData(fixture(version))
            DriverOperationsRules.validateState(decoded)

            val ride = decoded.rideHistory.single()
            assertEquals("00000000-0000-4000-8000-000000000001", ride.id)
            assertEquals(RideLogProvider.DIDI, ride.provider)
            assertEquals(if (version >= 4) RideLogStatus.COMPLETED else RideLogStatus.SKIPPED, ride.status)
            assertEquals(1_700_000_000_000L, ride.recordedAtEpochMillis)
            assertEquals(if (version >= 2) "offer-v2" else null, ride.sourceOfferId)
            assertEquals(if (version >= 4) "nasr-city" else null, ride.zoneId)
            assertEquals(if (version >= 4) 12.5 else null, ride.waitBeforeRideMinutes)

            if (version < 3) {
                assertTrue(decoded.decisionSnapshots.isEmpty())
            } else {
                val snapshot = decoded.decisionSnapshots.single()
                assertEquals("offer-snapshot", snapshot.offerId)
                assertEquals(if (version >= 5) "nasr-city" else null, snapshot.zoneId)
                if (version >= 5) assertEquals(7.5, snapshot.waitBeforeRideMinutes!!, 0.0001)
                else assertNull(snapshot.waitBeforeRideMinutes)
            }
            assertTrue(decoded.zoneOperatingSamples.isEmpty())
        }
    }

    @Test
    fun decodesV6ZoneEvidenceAfterExistingSnapshotSection() {
        val decoded = decodeDriverOperationsData(fixture(6))
        DriverOperationsRules.validateState(decoded)
        val sample = decoded.zoneOperatingSamples.single()

        assertEquals("nasr-city", sample.zoneId)
        assertEquals(1_699_999_000_000L, sample.observedAtEpochMillis)
        assertEquals(1_699_999_100_000L, sample.recordedAtEpochMillis)
        assertEquals(85.0, sample.actualNetEgp, 0.0001)
        assertEquals(45.0, sample.operatingMinutes, 0.0001)
        assertEquals(18.0, sample.operatingKilometers, 0.0001)
    }

    @Test
    fun v6LegacyVehicleProfileRemainsReadableWithoutInventingNewSettings() {
        val decoded = decodeDriverOperationsData(
            fixture(version = 6, includeProfile = true)
        )
        DriverOperationsRules.validateState(decoded)

        val profile = decoded.vehicleProfile!!
        assertEquals(8.5, profile.fuelConsumptionLitersPer100Km!!, 0.0001)
        assertEquals(17.0, profile.fuelPriceEgpPerLiter!!, 0.0001)
        assertEquals(1.25, profile.maintenanceCostEgpPerKm!!, 0.0001)
        assertNull(profile.blendedFuelCostEgpPerKm)
        assertNull(profile.rentalPerShiftEgp)
        assertNull(profile.rentalFullDayEgp)
        assertNull(profile.rentalMode)
        assertNull(profile.shiftCoverageMinutes)
        assertNull(profile.fullDayCoverageMinutes)
    }

    @Test
    fun decodesV7VehicleEconomicsAndSnapshotExtension() {
        val decoded = decodeDriverOperationsData(
            fixture(version = 7, includeProfile = true)
        )
        DriverOperationsRules.validateState(decoded)

        val profile = decoded.vehicleProfile!!
        assertEquals(8.5, profile.fuelConsumptionLitersPer100Km!!, 0.0001)
        assertEquals(17.0, profile.fuelPriceEgpPerLiter!!, 0.0001)
        assertEquals(1.25, profile.maintenanceCostEgpPerKm!!, 0.0001)
        assertEquals(1.50, profile.blendedFuelCostEgpPerKm!!, 0.0001)
        assertEquals(500.0, profile.rentalPerShiftEgp!!, 0.0001)
        assertEquals(800.0, profile.rentalFullDayEgp!!, 0.0001)
        assertEquals(VehicleRentalMode.PER_SHIFT, profile.rentalMode)
        assertEquals(600.0, profile.shiftCoverageMinutes!!, 0.0001)
        assertEquals(1_440.0, profile.fullDayCoverageMinutes!!, 0.0001)

        val snapshot = decoded.decisionSnapshots.single()
        assertEquals(1.50, snapshot.blendedFuelCostEgpPerKm!!, 0.0001)
        assertEquals(25.0, snapshot.allocatedRentalCostEgp!!, 0.0001)
        assertEquals(85.0, decoded.zoneOperatingSamples.single().actualNetEgp, 0.0001)
    }

    @Test
    fun decodesV8ReconciledRentalPeriodAndPreservesItsActivities() {
        val decoded = decodeDriverOperationsData(fixture(version = 8, includeProfile = true))
        DriverOperationsRules.validateState(decoded)
        val period = decoded.rentalPeriods.single()
        assertEquals("00000000-0000-4000-8000-000000000010", period.id)
        assertEquals(VehicleRentalMode.PER_SHIFT, period.mode)
        assertEquals(500.0, period.amountEgp, 0.0001)
        assertEquals(600.0, period.coverageMinutes, 0.0001)
        assertEquals(RentalPeriodStatus.CLOSED, period.status)
        assertEquals(600.0, period.recordedMinutes, 0.0001)
        assertEquals(0.0, period.remainingMinutes, 0.0001)
        assertEquals(500.0, period.allocatedCostEgp!!, 0.0001)
        assertEquals(
            listOf(RentalActivityType.PASSENGER_RIDE, RentalActivityType.SEARCH_WAIT, RentalActivityType.IDLE_OR_UNUSED),
            period.activities.map { it.type },
        )
    }

    @Test
    fun decodesV9TimedRentalActivitiesAndPreservesV8DurationOnlyRecords() {
        val legacy = decodeDriverOperationsData(fixture(version = 8, includeProfile = true))
        val legacyActivities = legacy.rentalPeriods.single().activities
        assertTrue(legacyActivities.all { it.startedAtEpochMillis == null && it.endedAtEpochMillis == null })

        val decoded = decodeDriverOperationsData(fixture(version = 9, includeProfile = true))
        DriverOperationsRules.validateState(decoded)
        val period = decoded.rentalPeriods.single()
        val activities = period.activities
        assertEquals(3, activities.size)
        assertEquals(1_700_000_000_000L, activities[0].startedAtEpochMillis)
        assertEquals(1_700_014_400_000L, activities[0].endedAtEpochMillis)
        assertEquals(1_700_014_400_000L, activities[1].startedAtEpochMillis)
        assertEquals(1_700_021_600_000L, activities[1].endedAtEpochMillis)
        assertEquals(1_700_021_600_000L, activities[2].startedAtEpochMillis)
        assertEquals(1_700_036_000_000L, activities[2].endedAtEpochMillis)
        assertEquals(600.0, period.recordedMinutes, 0.0001)
        assertEquals(500.0, period.allocatedCostEgp!!, 0.0001)
    }

    @Test
    fun rejectsUnsupportedVersionAndTrailingBytes() {
        assertTrue(runCatching { decodeDriverOperationsData(fixture(10)) }.exceptionOrNull() is IOException)
        assertTrue(runCatching { decodeDriverOperationsData(fixture(9, trailingByte = true)) }.exceptionOrNull() is IOException)
    }
}
