package com.mosaabai.fleetcommander.operations

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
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
 * Device-local encrypted persistence for the most recent decision snapshots.
 * The AES key is non-exportable Android Keystore material; no network or backup path is used.
 */
class RideDecisionSnapshotStore(context: Context) {
    private val atomicFile = AtomicFile(File(context.applicationContext.filesDir, FILE_NAME))

    @Synchronized
    fun load(): List<RideDecisionSnapshot> {
        val envelope = try {
            atomicFile.openRead().use { readBounded(it, MAX_ENVELOPE_BYTES) }
        } catch (_: FileNotFoundException) {
            return emptyList()
        }
        val plain = decrypt(envelope)
        return try {
            RideDecisionSnapshotCodec.decode(plain)
        } finally {
            plain.fill(0)
            envelope.fill(0)
        }
    }

    /** Idempotent by offer ID: a repeated notification cannot create duplicate decision history. */
    @Synchronized
    fun save(snapshot: RideDecisionSnapshot) {
        val updated = RideDecisionSnapshotCodec.upsert(load(), snapshot)
        write(updated)
    }

    @Synchronized
    fun clear() {
        atomicFile.delete()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun write(snapshots: List<RideDecisionSnapshot>) {
        val plain = RideDecisionSnapshotCodec.encode(snapshots)
        val envelope = try {
            encrypt(plain)
        } finally {
            plain.fill(0)
        }
        var output: java.io.FileOutputStream? = null
        try {
            output = atomicFile.startWrite()
            output.write(envelope)
            output.fd.sync()
            atomicFile.finishWrite(output)
        } catch (error: Exception) {
            output?.let(atomicFile::failWrite)
            throw IOException("Unable to persist encrypted decision memory", error)
        } finally {
            envelope.fill(0)
        }
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(java.security.SecureRandom()::nextBytes)
        val header = header()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(header)
        val encrypted = cipher.doFinal(plain)
        return ByteArrayOutputStream(header.size + nonce.size + encrypted.size).use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.write(header)
                out.write(nonce)
                out.write(encrypted)
            }
            bytes.toByteArray()
        }
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        if (envelope.size !in (HEADER_BYTES + NONCE_BYTES + TAG_BYTES)..MAX_ENVELOPE_BYTES) {
            throw IOException("Encrypted decision memory has an invalid size")
        }
        val header = envelope.copyOfRange(0, HEADER_BYTES)
        val headerMagic = DataInputStream(ByteArrayInputStream(header)).use { it.readInt() }
        val version = header[4].toInt() and 0xFF
        if (headerMagic != ENVELOPE_MAGIC || version != ENVELOPE_VERSION) {
            throw IOException("Unsupported encrypted decision memory envelope")
        }
        val nonce = envelope.copyOfRange(HEADER_BYTES, HEADER_BYTES + NONCE_BYTES)
        val ciphertext = envelope.copyOfRange(HEADER_BYTES + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            cipher.doFinal(ciphertext)
        } catch (error: AEADBadTagException) {
            throw IOException("Decision memory integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt decision memory", error)
        } finally {
            nonce.fill(0)
            ciphertext.fill(0)
            header.fill(0)
        }
    }

    private fun getOrCreateKey(): SecretKey {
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
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun header(): ByteArray =
        ByteArrayOutputStream(HEADER_BYTES).use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(ENVELOPE_MAGIC)
                out.writeByte(ENVELOPE_VERSION)
            }
            bytes.toByteArray()
        }

    private fun readBounded(input: InputStream, maximum: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > maximum) throw IOException("Decision memory file exceeds the size limit")
            output.write(buffer, 0, count)
        }
        buffer.fill(0)
        return output.toByteArray()
    }

    private companion object {
        const val FILE_NAME = "fleet_decision_memory.bin"
        const val KEY_ALIAS = "fleet_commander_decision_memory_v1"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val ENVELOPE_MAGIC = 0x46434445 // FCDE
        const val ENVELOPE_VERSION = 1
        const val HEADER_BYTES = 5
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
        const val TAG_BYTES = 16
        const val MAX_ENVELOPE_BYTES = RideDecisionSnapshotCodec.MAX_ENCODED_BYTES + HEADER_BYTES + NONCE_BYTES + TAG_BYTES
    }
}
