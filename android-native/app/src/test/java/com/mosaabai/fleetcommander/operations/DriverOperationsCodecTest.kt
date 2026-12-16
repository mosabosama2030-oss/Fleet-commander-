package com.mosaabai.fleetcommander.operations

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriverOperationsCodecTest {
    @Test
    fun v6RoundTripsOperatingWindowsAlongsideExistingState() {
        val sample = ZoneOperatingSample(
            id = UUID.randomUUID().toString(),
            zoneId = "Nasr-City",
            recordedAtEpochMillis = 1_800_000_600_000L,
            observedAtEpochMillis = 1_800_000_000_000L,
            actualNetEgp = -35.0,
            operatingMinutes = 55.0,
            operatingKilometers = 14.5,
        )
        val state = DriverOperationsState(zoneOperatingSamples = listOf(sample))

        val decoded = DriverOperationsCodec.decode(DriverOperationsCodec.encode(state))

        assertEquals(state, decoded)
        assertEquals(6, DriverOperationsCodec.FORMAT_VERSION)
    }

    @Test
    fun v1ThroughV5EmptyFilesRemainReadableWithoutInventingSamples() {
        (1..5).forEach { version ->
            val decoded = DriverOperationsCodec.decode(legacyEmptyFile(version))
            assertEquals(DriverOperationsState(), decoded)
        }
    }

    @Test
    fun v6RejectsTrailingBytesAndMalformedSampleCounts() {
        val state = DriverOperationsState()
        val encoded = DriverOperationsCodec.encode(state)
        assertTrue(runCatching {
            DriverOperationsCodec.decode(encoded + byteArrayOf(1))
        }.isFailure)

        val malformed = encoded.copyOf(encoded.size - 4) + byteArrayOf(0x7f, 0x7f, 0x7f, 0x7f)
        assertTrue(runCatching {
            DriverOperationsCodec.decode(malformed)
        }.isFailure)
    }

    private fun legacyEmptyFile(version: Int): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(DriverOperationsCodec.MAGIC)
                data.writeInt(version)
                data.writeBoolean(false)
                data.writeInt(0) // ride history
                if (version >= 3) data.writeInt(0) // decision snapshots
            }
            bytes.toByteArray()
        }
}
