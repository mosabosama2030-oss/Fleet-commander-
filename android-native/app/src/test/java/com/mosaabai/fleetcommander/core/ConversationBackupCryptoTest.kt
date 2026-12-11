package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ConversationBackupCryptoTest {
    private val phrase = "Captain-Backup-2026!".toCharArray()

    @Test
    fun encryptedBackupRoundTripPreservesPayload() {
        val plainText = "FC backup — بيانات محادثة عربية".toByteArray(Charsets.UTF_8)
        val encrypted = ConversationBackupCrypto.encrypt(plainText, phrase)
        assertArrayEquals(plainText, ConversationBackupCrypto.decrypt(encrypted, phrase))
    }

    @Test
    fun wrongPassphraseFailsAuthentication() {
        val encrypted = ConversationBackupCrypto.encrypt(byteArrayOf(1, 2, 3, 4), phrase)
        assertThrows(BackupFormatException::class.java) {
            ConversationBackupCrypto.decrypt(encrypted, "Wrong-Backup-Phrase!".toCharArray())
        }
    }

    @Test
    fun tamperedCiphertextFailsAuthentication() {
        val encrypted = ConversationBackupCrypto.encrypt(byteArrayOf(5, 6, 7, 8), phrase)
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 0x01).toByte()
        assertThrows(BackupFormatException::class.java) {
            ConversationBackupCrypto.decrypt(encrypted, phrase)
        }
    }

    @Test
    fun unsupportedVersionAndShortPassphraseAreRejected() {
        val encrypted = ConversationBackupCrypto.encrypt(byteArrayOf(9, 8, 7), phrase)
        encrypted[4] = 2
        assertThrows(BackupFormatException::class.java) {
            ConversationBackupCrypto.decrypt(encrypted, phrase)
        }
        assertThrows(BackupFormatException::class.java) {
            ConversationBackupCrypto.encrypt(byteArrayOf(1), "short".toCharArray())
        }
    }
}
