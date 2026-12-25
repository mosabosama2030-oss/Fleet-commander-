package com.mosaabai.fleetcommander.notifications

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

/** Stores only parsed ride fields. Notification title/body text is never persisted. */
class RideOfferInboxStore(context: Context) {
    private val appContext = context.applicationContext
    private val atomicFile = AtomicFile(File(appContext.filesDir, FILE_NAME))

    fun load(): List<RideOfferEvent> = RideOfferInboxFileLock.withLock {
        val envelope = try {
            atomicFile.openRead().use { readBounded(it) }
        } catch (_: FileNotFoundException) {
            return@withLock emptyList()
        }
        val plain = decrypt(envelope)
        try {
            decode(plain)
        } finally {
            plain.fill(0)
            envelope.fill(0)
        }
    }

    fun append(event: RideOfferEvent) = RideOfferInboxFileLock.withLock {
        val updated = (load().filterNot { it.id == event.id } + event)
            .sortedBy { it.receivedAtEpochMillis }
            .takeLast(MAX_EVENTS)
        write(updated)
    }

    fun clear() = RideOfferInboxFileLock.withLock {
        atomicFile.delete()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun write(events: List<RideOfferEvent>) {
        val plain = encode(events)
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
            throw IOException("Unable to persist the encrypted ride-offer inbox", error)
        } finally {
            envelope.fill(0)
        }
    }

    private fun encode(events: List<RideOfferEvent>): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(events.size)
                events.forEach { event ->
                    data.writeUTF(event.id)
                    data.writeUTF(event.provider.name)
                    data.writeUTF(event.sourcePackage)
                    data.writeLong(event.receivedAtEpochMillis)
                    data.writeBoolean(event.fareAmount != null)
                    event.fareAmount?.let(data::writeDouble)
                    writeNullable(data, event.currency)
                    data.writeBoolean(event.distanceKm != null)
                    event.distanceKm?.let(data::writeDouble)
                    data.writeUTF(event.distanceMeaning.name)
                    writeNullable(data, event.pickup)
                    writeNullable(data, event.destination)
                    data.writeUTF(event.parseStatus.name)
                }
            }
            bytes.toByteArray()
        }

    private fun decode(plain: ByteArray): List<RideOfferEvent> =
        DataInputStream(ByteArrayInputStream(plain)).use { data ->
            val count = data.readInt()
            if (count !in 0..MAX_EVENTS) throw IOException("Ride-offer inbox has an invalid record count")
            buildList(count) {
                repeat(count) {
                    val id = data.readUTF()
                    val provider = enumValue<RideProvider>(data.readUTF())
                    val sourcePackage = data.readUTF()
                    val receivedAt = data.readLong()
                    val fare = if (data.readBoolean()) data.readDouble() else null
                    val currency = readNullable(data)
                    val distance = if (data.readBoolean()) data.readDouble() else null
                    val distanceMeaning = enumValue<RideDistanceMeaning>(data.readUTF())
                    val pickup = readNullable(data)
                    val destination = readNullable(data)
                    val parseStatus = enumValue<RideOfferParseStatus>(data.readUTF())
                    if (sourcePackage != provider.packageName) {
                        throw IOException("Ride-offer inbox provider/package mismatch")
                    }
                    add(
                        RideOfferEvent(
                            id = id,
                            provider = provider,
                            sourcePackage = sourcePackage,
                            receivedAtEpochMillis = receivedAt,
                            fareAmount = fare,
                            currency = currency,
                            distanceKm = distance,
                            distanceMeaning = distanceMeaning,
                            pickup = pickup,
                            destination = destination,
                            parseStatus = parseStatus,
                        ),
                    )
                }
                if (data.available() != 0) throw IOException("Ride-offer inbox contains trailing data")
            }
        }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Android Keystore must generate the GCM IV when randomized encryption is required.
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val nonce = cipher.iv
            ?: throw GeneralSecurityException("Android Keystore did not provide a GCM IV")
        if (nonce.size != NONCE_BYTES) {
            throw GeneralSecurityException("Android Keystore returned an invalid GCM IV")
        }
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
            throw IOException("Ride-offer inbox has an invalid size")
        }
        val storedHeader = envelope.copyOfRange(0, HEADER.size)
        if (!storedHeader.contentEquals(HEADER)) {
            throw IOException("Ride-offer inbox format is unsupported")
        }
        val nonce = envelope.copyOfRange(HEADER.size, HEADER.size + NONCE_BYTES)
        val encrypted = envelope.copyOfRange(HEADER.size + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(HEADER)
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IOException("Ride-offer inbox integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt ride-offer inbox", error)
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
                throw IOException("Ride-offer inbox exceeds the size limit")
            }
            bytes.write(buffer, 0, count)
        }
        return bytes.toByteArray()
    }

    private fun writeNullable(data: DataOutputStream, value: String?) {
        data.writeBoolean(value != null)
        if (value != null) data.writeUTF(value.take(MAX_FIELD_CHARS))
    }

    private fun readNullable(data: DataInputStream): String? =
        if (data.readBoolean()) data.readUTF().take(MAX_FIELD_CHARS) else null

    private inline fun <reified T : Enum<T>> enumValue(value: String): T =
        try {
            enumValueOf<T>(value)
        } catch (error: IllegalArgumentException) {
            throw IOException("Ride-offer inbox contains an unknown value", error)
        }

    companion object {
        private const val FILE_NAME = "fleet-commander-ride-offers-v1.enc"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleet_commander_ride_offers_aes_v1"
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val MAX_EVENTS = 30
        private const val MAX_FIELD_CHARS = 100
        private const val MAX_FILE_BYTES = 64 * 1024
        private val HEADER = byteArrayOf(0x46, 0x43, 0x52, 0x49, 0x01) // FCRI v1
    }
}
