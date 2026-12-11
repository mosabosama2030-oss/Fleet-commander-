package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.UUID

class ConversationArchiveCodecTest {
    private fun message(text: String, fromCaptain: Boolean, time: Long = 1_700_000_000_000L) =
        ChatMessage(UUID.randomUUID().toString(), text, fromCaptain, time)

    @Test
    fun roundTripPreservesArabicMessagesAndMetadata() {
        val original = listOf(
            message("صباح الخير يا قائد", true),
            message("صباح النور. البيانات الحية غير متصلة.", false, 1_700_000_001_000L),
        )
        assertEquals(original, ConversationArchiveCodec.decode(ConversationArchiveCodec.encode(original)))
    }

    @Test
    fun unsupportedVersionIsRejected() {
        val archive = ConversationArchiveCodec.encode(listOf(message("رسالة", true)))
        archive[4] = 2
        assertThrows(IllegalArgumentException::class.java) {
            ConversationArchiveCodec.decode(archive)
        }
    }

    @Test
    fun trailingBytesAreRejected() {
        val archive = ConversationArchiveCodec.encode(listOf(message("رسالة", true))) + byteArrayOf(0x01)
        assertThrows(IllegalArgumentException::class.java) {
            ConversationArchiveCodec.decode(archive)
        }
    }

    @Test
    fun duplicateIDsAndOversizedMessageSetsAreRejected() {
        val duplicate = message("رسالة مكررة", true)
        assertThrows(IllegalArgumentException::class.java) {
            ConversationArchiveCodec.encode(listOf(duplicate, duplicate))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConversationArchiveCodec.encode(
                List(ChatMessageRules.MAX_MESSAGES + 1) { message("رسالة", true) },
            )
        }
    }

    @Test
    fun invalidMessageIdentifierIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ConversationArchiveCodec.encode(
                listOf(ChatMessage("not-a-uuid", "رسالة", true, 1L)),
            )
        }
    }
}
