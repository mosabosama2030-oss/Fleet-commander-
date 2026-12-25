package com.mosaabai.fleetcommander.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.mosaabai.fleetcommander.core.ChatMessage
import com.mosaabai.fleetcommander.core.FleetAppArchiveCodec
import com.mosaabai.fleetcommander.core.FleetAppState
import com.mosaabai.fleetcommander.core.FleetAppStateMergePolicy
import com.mosaabai.fleetcommander.core.ConversationBackupCrypto
import com.mosaabai.fleetcommander.core.ConversationMergePolicy
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * App-private conversation and shift-state persistence.
 *
 * The local file is encrypted with a non-exportable Android Keystore key.
 * Portable backups use a separate passphrase-derived key and are created only on user request.
 */
class LocalConversationRepository(context: Context) {
    private val appContext = context.applicationContext
    private val backingFile = File(appContext.filesDir, FILE_NAME)
    private val atomicFile = AtomicFile(backingFile)

    private fun <T> locked(block: () -> T): T =
        AtomicFileLockRegistry.withLock(backingFile, block)

    fun load(): List<ChatMessage> = loadState().messages

    /**
     * Decodes both the current app-state archive and legacy conversation-only FCMS files.
     */
    fun loadState(): FleetAppState = locked {
        if (!backingFile.exists() && !File(backingFile.path + ".bak").exists()) {
            return@locked FleetAppState()
        }

        val envelope = atomicFile.openRead().use {
            readBounded(it, LOCAL_ENVELOPE_MAX_BYTES)
        }
        val plainText = decryptLocal(envelope)
        try {
            FleetAppArchiveCodec.decode(plainText)
        } finally {
            plainText.fill(0)
            envelope.fill(0)
        }
    }

    /** Compatibility helper; preserves any existing shift history. */
    fun save(messages: List<ChatMessage>) = locked {
        saveState(loadState().copy(messages = messages))
    }

    fun saveState(state: FleetAppState) = locked {
        val plainText = FleetAppArchiveCodec.encode(state)
        val envelope = try {
            encryptLocal(plainText)
        } finally {
            plainText.fill(0)
        }

        val stream = atomicFile.startWrite()
        try {
            stream.write(envelope)
            stream.fd.sync()
            atomicFile.finishWrite(stream)
        } catch (error: Throwable) {
            atomicFile.failWrite(stream)
            throw error
        } finally {
            envelope.fill(0)
        }
    }

    /**
     * Deletes the encrypted local app state and its device-bound key.
     * Portable backup files created by the user are outside app storage and are not deleted.
     */
    fun clear() = locked {
        atomicFile.delete()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    fun createBackup(messages: List<ChatMessage>, passphrase: CharArray): ByteArray =
        createBackup(FleetAppState(messages = messages), passphrase)

    fun createBackup(state: FleetAppState, passphrase: CharArray): ByteArray {
        val plainText = FleetAppArchiveCodec.encode(state)
        return try {
            ConversationBackupCrypto.encrypt(plainText, passphrase)
        } finally {
            plainText.fill(0)
        }
    }

    /**
     * Validates and decrypts the complete app backup before touching local state.
     * Legacy FCMS backups are accepted as a conversation with no shift history.
     */
    fun restoreAppBackup(backup: ByteArray, passphrase: CharArray): FleetAppState = locked {
        val plainText = ConversationBackupCrypto.decrypt(backup, passphrase)
        val imported = try {
            FleetAppArchiveCodec.decode(plainText)
        } finally {
            plainText.fill(0)
            backup.fill(0)
        }
        val merged = FleetAppStateMergePolicy.merge(loadState(), imported)
        saveState(merged)
        merged
    }

    /** Compatibility helper for callers that only need the conversation. */
    fun restoreBackup(backup: ByteArray, passphrase: CharArray): List<ChatMessage> =
        restoreAppBackup(backup, passphrase).messages

    private fun encryptLocal(plainText: ByteArray): ByteArray {
        val header = localHeader()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Android Keystore must generate the GCM IV when randomized encryption is required.
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateLocalKey())
        val nonce = cipher.iv
            ?: throw GeneralSecurityException("Android Keystore did not provide a GCM IV")
        if (nonce.size != NONCE_BYTES) {
            throw GeneralSecurityException("Android Keystore returned an invalid GCM IV")
        }
        cipher.updateAAD(header)
        val cipherText = cipher.doFinal(plainText)

        return ByteArrayOutputStream(header.size + nonce.size + cipherText.size).use { output ->
            DataOutputStream(output).use { data ->
                data.write(header)
                data.write(nonce)
                data.write(cipherText)
            }
            output.toByteArray()
        }
    }

    private fun decryptLocal(envelope: ByteArray): ByteArray {
        if (envelope.size < LOCAL_HEADER_BYTES + NONCE_BYTES + 16 ||
            envelope.size > LOCAL_ENVELOPE_MAX_BYTES
        ) {
            throw IOException("Local conversation file has an invalid size")
        }

        val header = envelope.copyOfRange(0, LOCAL_HEADER_BYTES)
        if (!header.contentEquals(localHeader())) {
            throw IOException("Local conversation file has an unsupported format")
        }
        val nonceStart = LOCAL_HEADER_BYTES
        val nonce = envelope.copyOfRange(nonceStart, nonceStart + NONCE_BYTES)
        val cipherText = envelope.copyOfRange(nonceStart + NONCE_BYTES, envelope.size)

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateLocalKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            cipher.doFinal(cipherText)
        } catch (error: AEADBadTagException) {
            throw IOException("Local conversation integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt local conversation", error)
        }
    }

    private fun getOrCreateLocalKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun localHeader(): ByteArray = byteArrayOf(0x46, 0x43, 0x4C, 0x56, LOCAL_VERSION.toByte()) // FCLV

    private fun readBounded(input: InputStream, maximumBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            if (output.size() + count > maximumBytes) {
                throw IOException("Local conversation file exceeds the size limit")
            }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    companion object {
        private const val FILE_NAME = "fleet-commander-conversation-v1.enc"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleet_commander_conversation_aes_v1"
        private const val LOCAL_VERSION = 1
        private const val LOCAL_HEADER_BYTES = 5
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val LOCAL_ENVELOPE_MAX_BYTES = FleetAppArchiveCodec.MAX_ARCHIVE_BYTES + 64
    }
}
