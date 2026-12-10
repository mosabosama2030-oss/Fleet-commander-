package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.UUID

class ConversationMergePolicyTest {
    @Test
    fun importAddsNewMessagesAndPreservesExistingOnIDConflict() {
        val existing = ChatMessage(
            id = "00000000-0000-0000-0000-000000000001",
            text = "النص المحلي",
            fromCaptain = true,
            createdAtEpochMillis = 20L,
        )
        val importedConflict = existing.copy(text = "نص مختلف من النسخة")
        val importedNew = ChatMessage(
            id = UUID.randomUUID().toString(),
            text = "رسالة مستوردة",
            fromCaptain = false,
            createdAtEpochMillis = 10L,
        )

        val merged = ConversationMergePolicy.merge(
            existing = listOf(existing),
            imported = listOf(importedConflict, importedNew),
        )

        assertEquals(2, merged.size)
        assertEquals(importedNew.id, merged.first().id)
        assertEquals("النص المحلي", merged.single { it.id == existing.id }.text)
        assertTrue(merged.any { it.id == existing.id })
    }

    @Test
    fun duplicateIDsInsideLocalSnapshotAreRejected() {
        val item = ChatMessage(
            id = "00000000-0000-0000-0000-000000000002",
            text = "رسالة",
            fromCaptain = true,
            createdAtEpochMillis = 1L,
        )
        assertThrows(IllegalArgumentException::class.java) {
            ConversationMergePolicy.merge(listOf(item, item), emptyList())
        }
    }


    @Test
    fun duplicateIDsInsideImportedSnapshotAreRejected() {
        val item = ChatMessage(
            id = "00000000-0000-0000-0000-000000000003",
            text = "رسالة مستوردة",
            fromCaptain = false,
            createdAtEpochMillis = 2L,
        )
        assertThrows(IllegalArgumentException::class.java) {
            ConversationMergePolicy.merge(emptyList(), listOf(item, item))
        }
    }

    @Test
    fun mergedCountCannotExceedArchiveLimit() {
        val existing = List(ChatMessageRules.MAX_MESSAGES) { index ->
            ChatMessage(
                id = UUID.randomUUID().toString(),
                text = "محلي",
                fromCaptain = true,
                createdAtEpochMillis = index.toLong(),
            )
        }
        val additional = ChatMessage(
            id = UUID.randomUUID().toString(),
            text = "إضافي",
            fromCaptain = false,
            createdAtEpochMillis = 10_000L,
        )
        assertThrows(IllegalArgumentException::class.java) {
            ConversationMergePolicy.merge(existing, listOf(additional))
        }
    }
}
