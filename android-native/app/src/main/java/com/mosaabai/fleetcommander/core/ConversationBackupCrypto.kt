package com.mosaabai.fleetcommander.core

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupFormatException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

/**
 * Portable backup envelope: PBKDF2-HMAC-SHA256 derives an AES-256 key;
 * AES-GCM authenticates the header and payload. The passphrase is never stored.
 */
object ConversationBackupCrypto {
    private val magic = byteArrayOf(0x46, 0x43, 0x42, 0x4B) // FCBK
    const val VERSION = 1
    const val MIN_PASSPHRASE_LENGTH = 12
    const val MAX_PASSPHRASE_LENGTH = 128
    const val MAX_BACKUP_BYTES = ConversationArchiveCodec.MAX_ARCHIVE_BYTES + 128
    private const val PBKDF2_ITERATIONS = 600_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val HEADER_BYTES = 4 + 1 + 4 + SALT_BYTES + NONCE_BYTES

    fun encrypt(plainText: ByteArray, passphrase: CharArray): ByteArray {
        require(plainText.isNotEmpty() && plainText.size <= ConversationArchiveCodec.MAX_ARCHIVE_BYTES) {
            "Invalid backup payload size"
        }
        validatePassphrase(passphrase)
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(SecureRandom()::nextBytes)
        val header = createHeader(salt, nonce)
        val key = deriveKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            val cipherText = cipher.doFinal(plainText)
            if (header.size + cipherText.size > MAX_BACKUP_BYTES) {
                throw BackupFormatException("Backup exceeds the size limit")
            }
            ByteArrayOutputStream(header.size + cipherText.size).use { output ->
                output.write(header)
                output.write(cipherText)
                output.toByteArray()
            }
        } catch (error: GeneralSecurityException) {
            throw BackupFormatException("Unable to encrypt backup", error)
        }
    }

    fun decrypt(backup: ByteArray, passphrase: CharArray): ByteArray {
        validatePassphrase(passphrase)
        if (backup.size < HEADER_BYTES + 16 || backup.size > MAX_BACKUP_BYTES) {
            throw BackupFormatException("Invalid backup size")
        }
        val header = backup.copyOfRange(0, HEADER_BYTES)
        val buffer = ByteBuffer.wrap(header)
        val foundMagic = ByteArray(magic.size)
        buffer.get(foundMagic)
        if (!foundMagic.contentEquals(magic)) throw BackupFormatException("Invalid backup header")
        val version = buffer.get().toInt() and 0xFF
        if (version != VERSION) throw BackupFormatException("Unsupported backup version")
        val iterations = buffer.int
        if (iterations != PBKDF2_ITERATIONS) throw BackupFormatException("Unsupported backup KDF parameters")
        val salt = ByteArray(SALT_BYTES)
        buffer.get(salt)
        val nonce = ByteArray(NONCE_BYTES)
        buffer.get(nonce)
        val cipherText = backup.copyOfRange(HEADER_BYTES, backup.size)
        val key = deriveKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            cipher.doFinal(cipherText)
        } catch (error: AEADBadTagException) {
            throw BackupFormatException("Backup password is incorrect or the file is damaged", error)
        } catch (error: GeneralSecurityException) {
            throw BackupFormatException("Unable to decrypt backup", error)
        }
    }

    private fun createHeader(salt: ByteArray, nonce: ByteArray): ByteArray {
        return ByteArrayOutputStream(HEADER_BYTES).use { output ->
            DataOutputStream(output).use { data ->
                data.write(magic)
                data.writeByte(VERSION)
                data.writeInt(PBKDF2_ITERATIONS)
                data.write(salt)
                data.write(nonce)
            }
            output.toByteArray()
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
            try {
                SecretKeySpec(keyBytes, "AES")
            } finally {
                keyBytes.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }

    private fun validatePassphrase(passphrase: CharArray) {
        if (passphrase.size !in MIN_PASSPHRASE_LENGTH..MAX_PASSPHRASE_LENGTH) {
            throw BackupFormatException(
                "Backup passphrase must be between 12 and 128 characters",
            )
        }
    }
}
