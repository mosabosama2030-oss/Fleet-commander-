package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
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
    fun encryptedAppBackupRoundTripPreservesTripOutcomes() {
        val shift = ShiftSession(
            id = "00000000-0000-0000-0000-000000000601",
            startedAtEpochMillis = 1_700_000_000_000L,
            endedAtEpochMillis = null,
            accumulatedPauseMillis = 0L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = 1_700_000_000_000L,
        )
        val outcome = RideOutcome(
            id = "00000000-0000-0000-0000-000000000602",
            shiftId = shift.id,
            provider = RideProvider.DIDI,
            completedAtEpochMillis = 1_700_000_060_000L,
            driverPayoutEgp = 175.5,
            actualDistanceKm = 11.2,
            actualDurationMinutes = 27.0,
            additionalExpenseEgp = 4.0,
        )
        val state = FleetAppState(
            messages = listOf(
                ChatMessage(
                    id = "00000000-0000-0000-0000-000000000603",
                    text = "رحلة محفوظة",
                    fromCaptain = true,
                    createdAtEpochMillis = shift.startedAtEpochMillis,
                ),
            ),
            shiftSessions = listOf(shift),
            rideOutcomes = listOf(outcome),
        )
        val plainArchive = FleetAppArchiveCodec.encode(state)
        try {
            val encrypted = ConversationBackupCrypto.encrypt(plainArchive, phrase)
            val decrypted = ConversationBackupCrypto.decrypt(encrypted, phrase)
            try {
                assertEquals(state, FleetAppArchiveCodec.decode(decrypted))
            } finally {
                encrypted.fill(0)
                decrypted.fill(0)
            }
        } finally {
            plainArchive.fill(0)
        }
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
