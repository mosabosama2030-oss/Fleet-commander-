package com.mosaabai.fleetcommander.core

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

    @Test
    fun appArchiveRoundTripPreservesMessagesAndShiftSessions() {
        val original = FleetAppState(
            messages = listOf(message),
            shiftSessions = listOf(shift),
        )
        assertEquals(original, FleetAppArchiveCodec.decode(FleetAppArchiveCodec.encode(original)))
    }

    @Test
    fun legacyConversationArchiveMigratesWithEmptyShiftHistory() {
        val legacy = ConversationArchiveCodec.encode(listOf(message))
        val upgraded = FleetAppArchiveCodec.decode(legacy)
        assertEquals(listOf(message), upgraded.messages)
        assertTrue(upgraded.shiftSessions.isEmpty())
    }

    @Test
    fun duplicateShiftIDsAndUnsupportedArchiveVersionAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            FleetAppArchiveCodec.encode(
                FleetAppState(messages = listOf(message), shiftSessions = listOf(shift, shift)),
            )
        }
        val bytes = FleetAppArchiveCodec.encode(FleetAppState(messages = listOf(message)))
        bytes[4] = 2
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
}
