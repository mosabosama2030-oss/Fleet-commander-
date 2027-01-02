package com.mosaabai.fleetcommander.calibration

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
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
 * The reference samples on the device, encrypted at rest like the ride-offer
 * inbox: the driver's corrections say where he drives and what he earns.
 *
 * The byte layout lives in [OfferCalibrationCodec] so it is tested without an
 * Android runtime; this class only adds the file and the key.
 */
class OfferCalibrationStore(context: Context) : OfferCalibrationRepository {

    private val appContext = context.applicationContext
    private val atomicFile = AtomicFile(File(appContext.filesDir, FILE_NAME))

    override fun load(): List<OfferCalibrationSample> = synchronized(LOCK) {
        val envelope = try {
            atomicFile.openRead().use(::readBounded)
        } catch (_: FileNotFoundException) {
            return emptyList()
        }
        val plain = try {
            decrypt(envelope)
        } catch (_: IOException) {
            // A file the current build cannot read is dropped: samples are a
            // calibration aid, and a half-read one would mislead the next parser change.
            envelope.fill(0)
            return emptyList()
        }
        try {
            OfferCalibrationCodec.decode(plain)
        } catch (_: IOException) {
            emptyList()
        } finally {
            plain.fill(0)
            envelope.fill(0)
        }
    }

    override fun append(sample: OfferCalibrationSample): List<OfferCalibrationSample> = synchronized(LOCK) {
        val updated = (load().filterNot { it.sampleId == sample.sampleId } + sample)
            .sortedBy { it.savedAtEpochMillis }
            .takeLast(OfferCalibrationCodec.MAX_SAMPLES)
        write(updated)
        updated
    }

    fun clear() = synchronized(LOCK) {
        atomicFile.delete()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun write(samples: List<OfferCalibrationSample>) {
        val plain = OfferCalibrationCodec.encode(samples)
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
            throw IOException("Unable to persist the offer calibration samples", error)
        } finally {
            envelope.fill(0)
        }
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(java.security.SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(HEADER)
        val encrypted = cipher.doFinal(plain)
        return ByteArrayOutputStream(HEADER.size + nonce.size + encrypted.size).use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.write(HEADER)
                data.write(nonce)
                data.write(encrypted)
            }
            bytes.toByteArray()
        }.also { encrypted.fill(0) }
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        if (envelope.size < HEADER.size + NONCE_BYTES + 16 || envelope.size > MAX_FILE_BYTES) {
            throw IOException("Offer calibration file has an invalid size")
        }
        val storedHeader = envelope.copyOfRange(0, HEADER.size)
        if (!storedHeader.contentEquals(HEADER)) {
            throw IOException("Offer calibration file format is unsupported")
        }
        val nonce = envelope.copyOfRange(HEADER.size, HEADER.size + NONCE_BYTES)
        val encrypted = envelope.copyOfRange(HEADER.size + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(HEADER)
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IOException("Offer calibration integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt the offer calibration file", error)
        } finally {
            storedHeader.fill(0)
            nonce.fill(0)
            encrypted.fill(0)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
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

    private fun readBounded(input: InputStream): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(4 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            if (bytes.size() + count > MAX_FILE_BYTES) {
                throw IOException("Offer calibration file exceeds the size limit")
            }
            bytes.write(buffer, 0, count)
        }
        return bytes.toByteArray()
    }

    companion object {
        private const val FILE_NAME = "fleet-commander-offer-calibration-v1.enc"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleet_commander_offer_calibration_aes_v1"
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val MAX_FILE_BYTES = 512 * 1024
        private val HEADER = byteArrayOf(0x46, 0x43, 0x4F, 0x43, 0x01) // FCOC v1
        private val LOCK = Any()
    }
}
