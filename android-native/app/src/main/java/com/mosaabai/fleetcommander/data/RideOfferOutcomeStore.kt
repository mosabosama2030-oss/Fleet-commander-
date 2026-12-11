package com.mosaabai.fleetcommander.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.mosaabai.fleetcommander.core.RideOfferOutcomePolicy
import com.mosaabai.fleetcommander.notifications.RideOfferOutcome
import com.mosaabai.fleetcommander.notifications.RideOfferOutcomeStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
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

/** Local-only encrypted store for manually recorded ride outcomes. */
class RideOfferOutcomeStore(context: Context) {
    private val appContext = context.applicationContext
    private val atomicFile = AtomicFile(File(appContext.filesDir, FILE_NAME))
    private val legacyAtomicFile = AtomicFile(File(appContext.filesDir, LEGACY_FILE_NAME))

    @Synchronized
    fun load(): List<RideOfferOutcome> {
        if (hasAtomicFile(atomicFile)) {
            val envelope = atomicFile.openRead().use { readBounded(it) }
            val plain = decrypt(envelope)
            return try {
                decode(plain)
            } finally {
                plain.fill(0)
                envelope.fill(0)
            }
        }

        if (!hasAtomicFile(legacyAtomicFile)) return emptyList()

        val legacyEnvelope = legacyAtomicFile.openRead().use { readBounded(it) }
        val legacyPlain = decryptLegacy(legacyEnvelope)
        val migrated = try {
            decodeLegacy(legacyPlain)
        } finally {
            legacyPlain.fill(0)
            legacyEnvelope.fill(0)
        }

        // Keep the old file/key until the v2 file is durably written.
        write(migrated)
        legacyAtomicFile.delete()
        deleteKey(LEGACY_KEY_ALIAS)
        return migrated
    }

    /** Upserts by offer ID so a corrected result replaces, rather than duplicates, the record. */
    @Synchronized
    fun save(outcome: RideOfferOutcome) {
        RideOfferOutcomePolicy.validate(outcome)
        val updated = (load().filterNot { it.offerId == outcome.offerId } + outcome)
            .sortedBy { it.recordedAtEpochMillis }
            .takeLast(MAX_OUTCOMES)
        write(updated)
    }

    @Synchronized
    fun clear() {
        atomicFile.delete()
        legacyAtomicFile.delete()
        deleteKey(KEY_ALIAS)
        deleteKey(LEGACY_KEY_ALIAS)
    }

    private fun hasAtomicFile(file: AtomicFile): Boolean {
        val base = File(appContext.filesDir, if (file === atomicFile) FILE_NAME else LEGACY_FILE_NAME)
        return base.exists() || File(base.path + ".bak").exists()
    }

    private fun deleteKey(alias: String) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    private fun write(outcomes: List<RideOfferOutcome>) {
        val plain = encode(outcomes)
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
            throw IOException("Unable to persist encrypted ride outcomes", error)
        } finally {
            envelope.fill(0)
        }
    }

    private fun encode(outcomes: List<RideOfferOutcome>): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(outcomes.size)
                outcomes.forEach { outcome ->
                    data.writeUTF(outcome.offerId.take(MAX_ID_CHARS))
                    data.writeUTF(outcome.provider.name)
                    data.writeLong(outcome.offerReceivedAtEpochMillis)
                    data.writeUTF(outcome.status.name)
                    data.writeLong(outcome.recordedAtEpochMillis)
                    writeNullableDouble(data, outcome.actualDriverPayoutEgp)
                    writeNullableDouble(data, outcome.actualTotalDistanceKm)
                    writeNullableDouble(data, outcome.actualDurationMinutes)
                    writeNullableDouble(data, outcome.actualOtherCostsEgp)
                    writeNullableDouble(data, outcome.fuelPriceEgpPerLiterSnapshot)
                    writeNullableDouble(data, outcome.fuelEfficiencyKmPerLiterSnapshot)
                    writeNullableDouble(data, outcome.vehicleReserveEgpPerKmSnapshot)
                    writeNullableDouble(data, outcome.estimatedNetEgp)
                    writeNullableDouble(data, outcome.estimatedNetPerHourEgp)
                }
            }
            bytes.toByteArray()
        }

    private fun decode(plain: ByteArray): List<RideOfferOutcome> =
        DataInputStream(ByteArrayInputStream(plain)).use { data ->
            val count = data.readInt()
            if (count !in 0..MAX_OUTCOMES) {
                throw IOException("Ride-outcome store has an invalid record count")
            }
            buildList(count) {
                repeat(count) {
                    val offerId = data.readUTF().take(MAX_ID_CHARS)
                    val provider = enumValue<RideProvider>(data.readUTF())
                    val offerReceivedAt = data.readLong()
                    val status = enumValue<RideOfferOutcomeStatus>(data.readUTF())
                    val recordedAt = data.readLong()
                    val outcome = RideOfferOutcome(
                        offerId = offerId,
                        provider = provider,
                        offerReceivedAtEpochMillis = offerReceivedAt,
                        status = status,
                        recordedAtEpochMillis = recordedAt,
                        actualDriverPayoutEgp = readNullableDouble(data),
                        actualTotalDistanceKm = readNullableDouble(data),
                        actualDurationMinutes = readNullableDouble(data),
                        actualOtherCostsEgp = readNullableDouble(data),
                        fuelPriceEgpPerLiterSnapshot = readNullableDouble(data),
                        fuelEfficiencyKmPerLiterSnapshot = readNullableDouble(data),
                        vehicleReserveEgpPerKmSnapshot = readNullableDouble(data),
                        estimatedNetEgp = readNullableDouble(data),
                        estimatedNetPerHourEgp = readNullableDouble(data),
                    )
                    try {
                        RideOfferOutcomePolicy.validate(outcome)
                    } catch (error: IllegalArgumentException) {
                        throw IOException("Ride-outcome store contains an invalid record", error)
                    }
                    add(outcome)
                }
                if (data.available() != 0) {
                    throw IOException("Ride-outcome store contains trailing data")
                }
                if (map { it.offerId }.toSet().size != size) {
                    throw IOException("Ride-outcome store contains duplicate offer IDs")
                }
            }
        }

    /** Decodes FCOU v1 records, which predate immutable cost-assumption snapshots. */
    private fun decodeLegacy(plain: ByteArray): List<RideOfferOutcome> =
        DataInputStream(ByteArrayInputStream(plain)).use { data ->
            val count = data.readInt()
            if (count !in 0..MAX_OUTCOMES) {
                throw IOException("Legacy ride-outcome store has an invalid record count")
            }
            buildList(count) {
                repeat(count) {
                    val outcome = RideOfferOutcome(
                        offerId = data.readUTF().take(MAX_ID_CHARS),
                        provider = enumValue<RideProvider>(data.readUTF()),
                        offerReceivedAtEpochMillis = data.readLong(),
                        status = enumValue<RideOfferOutcomeStatus>(data.readUTF()),
                        recordedAtEpochMillis = data.readLong(),
                        actualDriverPayoutEgp = readNullableDouble(data),
                        actualTotalDistanceKm = readNullableDouble(data),
                        actualDurationMinutes = readNullableDouble(data),
                        actualOtherCostsEgp = readNullableDouble(data),
                        fuelPriceEgpPerLiterSnapshot = null,
                        fuelEfficiencyKmPerLiterSnapshot = null,
                        vehicleReserveEgpPerKmSnapshot = null,
                        estimatedNetEgp = readNullableDouble(data),
                        estimatedNetPerHourEgp = readNullableDouble(data),
                    )
                    try {
                        RideOfferOutcomePolicy.validate(outcome)
                    } catch (error: IllegalArgumentException) {
                        throw IOException("Legacy ride-outcome store contains an invalid record", error)
                    }
                    add(outcome)
                }
                if (data.available() != 0) {
                    throw IOException("Legacy ride-outcome store contains trailing data")
                }
                if (map { it.offerId }.toSet().size != size) {
                    throw IOException("Legacy ride-outcome store contains duplicate offer IDs")
                }
            }
        }

    private fun decryptLegacy(envelope: ByteArray): ByteArray {
        if (envelope.size < LEGACY_HEADER.size + NONCE_BYTES + 16 ||
            envelope.size > MAX_FILE_BYTES
        ) {
            throw IOException("Legacy ride-outcome store has an invalid size")
        }
        val storedHeader = envelope.copyOfRange(0, LEGACY_HEADER.size)
        if (!storedHeader.contentEquals(LEGACY_HEADER)) {
            throw IOException("Legacy ride-outcome store format is unsupported")
        }
        val nonce = envelope.copyOfRange(LEGACY_HEADER.size, LEGACY_HEADER.size + NONCE_BYTES)
        val encrypted = envelope.copyOfRange(LEGACY_HEADER.size + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                getExistingKey(LEGACY_KEY_ALIAS),
                GCMParameterSpec(TAG_BITS, nonce),
            )
            cipher.updateAAD(LEGACY_HEADER)
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IOException("Legacy ride-outcome store integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt legacy ride-outcome store", error)
        } finally {
            storedHeader.fill(0)
            nonce.fill(0)
            encrypted.fill(0)
        }
    }

    private fun getExistingKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(alias, null) as? SecretKey
            ?: throw IOException("Legacy ride-outcome encryption key is unavailable")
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
        }.also { encrypted.fill(0); nonce.fill(0) }
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        if (envelope.size < HEADER.size + NONCE_BYTES + 16 || envelope.size > MAX_FILE_BYTES) {
            throw IOException("Ride-outcome store has an invalid size")
        }
        val storedHeader = envelope.copyOfRange(0, HEADER.size)
        if (!storedHeader.contentEquals(HEADER)) {
            throw IOException("Ride-outcome store format is unsupported")
        }
        val nonce = envelope.copyOfRange(HEADER.size, HEADER.size + NONCE_BYTES)
        val encrypted = envelope.copyOfRange(HEADER.size + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(HEADER)
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IOException("Ride-outcome store integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt ride-outcome store", error)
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
                throw IOException("Ride-outcome store exceeds the size limit")
            }
            bytes.write(buffer, 0, count)
        }
        return bytes.toByteArray()
    }

    private fun writeNullableDouble(data: DataOutputStream, value: Double?) {
        data.writeBoolean(value != null)
        if (value != null) data.writeDouble(value)
    }

    private fun readNullableDouble(data: DataInputStream): Double? =
        if (data.readBoolean()) data.readDouble() else null

    private inline fun <reified T : Enum<T>> enumValue(value: String): T =
        try {
            enumValueOf<T>(value)
        } catch (error: IllegalArgumentException) {
            throw IOException("Ride-outcome store contains an unknown value", error)
        }

    companion object {
        private const val FILE_NAME = "fleet-commander-ride-outcomes-v2.enc"
        private const val LEGACY_FILE_NAME = "fleet-commander-ride-outcomes-v1.enc"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleet_commander_ride_outcomes_aes_v2"
        private const val LEGACY_KEY_ALIAS = "fleet_commander_ride_outcomes_aes_v1"
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val MAX_OUTCOMES = 200
        private const val MAX_ID_CHARS = 128
        private const val MAX_FILE_BYTES = 128 * 1024
        private val HEADER = byteArrayOf(0x46, 0x43, 0x4F, 0x55, 0x02) // FCOU v2
        private val LEGACY_HEADER = byteArrayOf(0x46, 0x43, 0x4F, 0x55, 0x01) // FCOU v1
    }
}
