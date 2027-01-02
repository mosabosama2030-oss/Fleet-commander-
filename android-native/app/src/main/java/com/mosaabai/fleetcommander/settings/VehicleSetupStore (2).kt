package com.mosaabai.fleetcommander.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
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
 * Device-local storage for the captain's vehicle setup.
 *
 * The file is encrypted with its own Android Keystore key, like the rest of the
 * app's operating data: it never leaves the phone and is not part of the chat
 * backup. Its own file and key keep it independent of the operations ledger.
 */
class VehicleSetupStore(context: Context) {
    private val atomicFile = AtomicFile(File(context.applicationContext.filesDir, FILE_NAME))

    /** Null when nothing has been saved yet; throws when a saved file is unreadable. */
    @Synchronized
    fun load(): VehicleSetupDocument? {
        val envelope = try {
            atomicFile.openRead().use { readBounded(it, MAX_ENVELOPE_BYTES) }
        } catch (_: FileNotFoundException) {
            return null
        }
        val plain = decrypt(envelope)
        val text = try {
            String(plain, Charsets.UTF_8)
        } finally {
            plain.fill(0)
            envelope.fill(0)
        }
        return VehicleSetupCodec.decode(text)
            ?: throw IOException("Vehicle setup file is not readable")
    }

    @Synchronized
    fun save(document: VehicleSetupDocument) {
        val plain = VehicleSetupCodec.encode(document).toByteArray(Charsets.UTF_8)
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
            throw IOException("Unable to write the vehicle setup", error)
        } finally {
            envelope.fill(0)
        }
    }

    @Synchronized
    fun clear() {
        atomicFile.delete()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(java.security.SecureRandom()::nextBytes)
        val header = header()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(header)
        val cipherText = cipher.doFinal(plain)
        return ByteArrayOutputStream(header.size + nonce.size + cipherText.size).use { bytes ->
            bytes.write(header)
            bytes.write(nonce)
            bytes.write(cipherText)
            bytes.toByteArray()
        }
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        if (envelope.size !in (HEADER_BYTES + NONCE_BYTES + MIN_TAG_BYTES)..MAX_ENVELOPE_BYTES) {
            throw IOException("Vehicle setup file has an invalid size")
        }
        val header = envelope.copyOfRange(0, HEADER_BYTES)
        if (!header.copyOfRange(0, 4).contentEquals(MAGIC_BYTES) ||
            (header[4].toInt() and 0xFF) != FORMAT_VERSION
        ) {
            throw IOException("Unsupported vehicle setup envelope")
        }
        val nonce = envelope.copyOfRange(HEADER_BYTES, HEADER_BYTES + NONCE_BYTES)
        val encrypted = envelope.copyOfRange(HEADER_BYTES + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IOException("Vehicle setup integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt the vehicle setup", error)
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
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            if (output.size() + count > maxBytes) {
                throw IOException("Vehicle setup file is too large")
            }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun header(): ByteArray = byteArrayOf(0x46, 0x43, 0x56, 0x53, FORMAT_VERSION.toByte()) // FCVS

    private companion object {
        private const val FILE_NAME = "fleet-commander-vehicle-setup.enc"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleet_commander_vehicle_setup_aes_v1"
        private const val FORMAT_VERSION = 1
        private val MAGIC_BYTES = byteArrayOf(0x46, 0x43, 0x56, 0x53) // FCVS
        private const val HEADER_BYTES = 5
        private const val NONCE_BYTES = 12
        private const val MIN_TAG_BYTES = 16
        private const val TAG_BITS = 128
        private const val MAX_PLAIN_BYTES = 16 * 1024
        private const val MAX_ENVELOPE_BYTES = MAX_PLAIN_BYTES + 64
    }
}
