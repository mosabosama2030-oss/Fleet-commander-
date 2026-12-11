package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideProvider
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class FleetAppArchiveCodecTest {
    private val message = ChatMessage(
        id = "00000000-0000-0000-0000-000000000201",
        text = "محادثة الشيفت",
        fromCaptain = true,
        createdAtEpochMillis = 1_700_000_000_000L,
    )

    private val shift = ShiftSession(
        id = "00000000-0000-0000-0000-000000000202",
        startedAtEpochMillis = 1_700_000_000_000L,
        endedAtEpochMillis = null,
        accumulatedPauseMillis = 0L,
        pauseStartedAtEpochMillis = null,
        lastTransitionAtEpochMillis = 1_700_000_000_000L,
    )

    private val outcome = RideOutcome(
        id = "00000000-0000-0000-0000-000000000203",
        shiftId = shift.id,
        provider = RideProvider.UBER,
        completedAtEpochMillis = 1_700_000_060_000L,
        driverPayoutEgp = 240.0,
        actualDistanceKm = 15.0,
        actualDurationMinutes = 40.0,
        additionalExpenseEgp = 10.0,
    )

    @Test
    fun appArchiveRoundTripPreservesMessagesShiftsAndRideOutcomes() {
        val original = FleetAppState(
            messages = listOf(message),
            shiftSessions = listOf(shift),
            rideOutcomes = listOf(outcome),
        )
        assertEquals(original, FleetAppArchiveCodec.decode(FleetAppArchiveCodec.encode(original)))
    }

    @Test
    fun legacyConversationArchiveMigratesWithEmptyShiftAndOutcomeHistory() {
        val legacy = ConversationArchiveCodec.encode(listOf(message))
        val upgraded = FleetAppArchiveCodec.decode(legacy)
        assertEquals(listOf(message), upgraded.messages)
        assertTrue(upgraded.shiftSessions.isEmpty())
        assertTrue(upgraded.rideOutcomes.isEmpty())
    }

    @Test
    fun v1AppArchiveMigratesShiftsWithoutLosingThemOrInventingOutcomes() {
        val v1 = encodeVersionOne(listOf(message), listOf(shift))
        val migrated = FleetAppArchiveCodec.decode(v1)
        assertEquals(listOf(message), migrated.messages)
        assertEquals(listOf(shift), migrated.shiftSessions)
        assertTrue(migrated.rideOutcomes.isEmpty())
    }

    @Test
    fun duplicateShiftIDsUnknownOutcomeShiftsAndUnsupportedVersionsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            FleetAppArchiveCodec.encode(
                FleetAppState(messages = listOf(message), shiftSessions = listOf(shift, shift)),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            FleetAppArchiveCodec.encode(
                FleetAppState(messages = listOf(message), rideOutcomes = listOf(outcome)),
            )
        }
        val bytes = FleetAppArchiveCodec.encode(FleetAppState(messages = listOf(message)))
        bytes[4] = 3
        assertThrows(IllegalArgumentException::class.java) {
            FleetAppArchiveCodec.decode(bytes)
        }
    }

    @Test
    fun malformedAndTrailingArchiveDataAreRejected() {
        val bytes = FleetAppArchiveCodec.encode(FleetAppState(messages = listOf(message)))
        val withTrailingByte = bytes + byteArrayOf(0x01)
        assertThrows(IllegalArgumentException::class.java) {
            FleetAppArchiveCodec.decode(withTrailingByte)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FleetAppArchiveCodec.decode(byteArrayOf(0x01, 0x02))
        }
    }

    private fun encodeVersionOne(
        messages: List<ChatMessage>,
        shifts: List<ShiftSession>,
    ): ByteArray {
        val messageBytes = ConversationArchiveCodec.encode(messages)
        return ByteArrayOutputStream().use { output ->
            DataOutputStream(output).use { data ->
                data.write(byteArrayOf(0x46, 0x43, 0x41, 0x53))
                data.writeByte(1)
                data.writeInt(messageBytes.size)
                data.write(messageBytes)
                data.writeInt(shifts.size)
                shifts.forEach { session ->
                    data.write(session.id.toByteArray(StandardCharsets.US_ASCII))
                    data.writeLong(session.startedAtEpochMillis)
                    data.writeBoolean(session.endedAtEpochMillis != null)
                    session.endedAtEpochMillis?.let(data::writeLong)
                    data.writeLong(session.accumulatedPauseMillis)
                    data.writeBoolean(session.pauseStartedAtEpochMillis != null)
                    session.pauseStartedAtEpochMillis?.let(data::writeLong)
                    data.writeLong(session.lastTransitionAtEpochMillis)
                }
            }
            output.toByteArray().also { messageBytes.fill(0) }
        }
    }
}
