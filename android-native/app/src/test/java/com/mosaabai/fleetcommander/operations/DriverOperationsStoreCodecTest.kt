package com.mosaabai.fleetcommander.operations

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriverOperationsStoreCodecTest {
    private fun fixture(version: Int, trailingByte: Boolean = false): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(0x46434F50) // FCOP
                data.writeInt(version)
                data.writeBoolean(false) // No vehicle profile.
                data.writeInt(1) // One preserved ride record.
                data.writeUTF("00000000-0000-4000-8000-000000000001")
                data.writeUTF("DIDI")
                data.writeUTF("SKIPPED")
                data.writeLong(1_700_000_000_000L)
                repeat(8) { data.writeBoolean(false) } // All optional amounts are absent.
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
                if (version >= 3) data.writeInt(0) // No decision snapshots.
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
                if (trailingByte) data.writeByte(0x7F)
            }
            bytes.toByteArray()
        }

    @Test
    fun decodesEveryLegacyVersionWithoutDroppingRideHistory() {
        for (version in 1..5) {
            val decoded = decodeDriverOperationsData(fixture(version))
            val ride = decoded.rideHistory.single()

            assertEquals("00000000-0000-4000-8000-000000000001", ride.id)
            assertEquals(RideLogProvider.DIDI, ride.provider)
            assertEquals(RideLogStatus.SKIPPED, ride.status)
            assertEquals(1_700_000_000_000L, ride.recordedAtEpochMillis)
            assertEquals(if (version >= 2) "offer-v2" else null, ride.sourceOfferId)
            assertEquals(if (version >= 4) "nasr-city" else null, ride.zoneId)
            assertEquals(if (version >= 4) 12.5, ride.waitBeforeRideMinutes)
            assertTrue(decoded.decisionSnapshots.isEmpty())
            assertTrue(decoded.zoneOperatingSamples.isEmpty())
        }
    }

    @Test
    fun decodesV6ZoneEvidenceAfterExistingSnapshotSection() {
        val decoded = decodeDriverOperationsData(fixture(6))
        val sample = decoded.zoneOperatingSamples.single()

        assertEquals("nasr-city", sample.zoneId)
        assertEquals(1_699_999_000_000L, sample.observedAtEpochMillis)
        assertEquals(1_699_999_100_000L, sample.recordedAtEpochMillis)
        assertEquals(85.0, sample.actualNetEgp, 0.0001)
        assertEquals(45.0, sample.operatingMinutes, 0.0001)
        assertEquals(18.0, sample.operatingKilometers, 0.0001)
    }

    @Test
    fun rejectsUnsupportedVersionAndTrailingBytes() {
        assertTrue(runCatching { decodeDriverOperationsData(fixture(7)) }.exceptionOrNull() is IOException)
        assertTrue(runCatching { decodeDriverOperationsData(fixture(6, trailingByte = true)) }.exceptionOrNull() is IOException)
    }
}
