package com.mosaabai.fleetcommander.driving

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.mosaabai.fleetcommander.data.AtomicFileLockRegistry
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
 * Persists aggregate distance, speed, phase, timestamps and a coarse H3 cell token.
 * Raw latitude/longitude fixes are never written to disk.
 */
class DrivingTelemetryStore private constructor(
    private val atomicFile: AtomicFile,
    private val keyAlias: String,
) {
    constructor(context: Context) : this(
        AtomicFile(File(context.applicationContext.filesDir, FILE_NAME)),
        KEY_ALIAS,
    )

    internal constructor(context: Context, isolatedId: String) : this(
        AtomicFile(File(context.applicationContext.filesDir, "$FILE_NAME.$isolatedId")),
        "$KEY_ALIAS.$isolatedId",
    ) {
        require(isolatedId.matches(Regex("[A-Za-z0-9_-]{1,40}"))) {
            "Instrumentation storage ID must be short and filesystem-safe"
        }
    }

    private fun <T> locked(block: () -> T): T =
        AtomicFileLockRegistry.withLock(atomicFile.baseFile, block)

    fun load(): DrivingTelemetrySnapshot = locked {
        val envelope = try {
            atomicFile.openRead().use { readBounded(it) }
        } catch (_: FileNotFoundException) {
            return@locked DrivingTelemetrySnapshot()
        }
        val plain = decrypt(envelope)
        try {
            decode(plain)
        } finally {
            plain.fill(0)
            envelope.fill(0)
        }
    }

    fun save(snapshot: DrivingTelemetrySnapshot) = locked {
        validate(snapshot)
        val plain = encode(snapshot)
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
            throw IOException("Unable to persist encrypted driving telemetry", error)
        } finally {
            envelope.fill(0)
        }
    }

    fun startShift(shiftId: String): DrivingTelemetrySnapshot = locked {
        require(shiftId.isNotBlank() && shiftId.length <= 128) { "Shift ID is invalid" }
        val current = load()
        if (current.shiftId == shiftId) return@locked current
        val reset = current.forNewShift(shiftId, System.currentTimeMillis())
        save(reset)
        reset
    }

    fun updatePhase(phase: DrivingPhase): DrivingTelemetrySnapshot = locked {
        val current = load()
        if (
            current.phase == phase &&
            (phase == DrivingPhase.UNKNOWN ||
                (current.phaseStartedAtEpochMillis != null &&
                    current.phaseStartGapCountAtStart == current.unobservedGapCount))
        ) return@locked current
        val now = System.currentTimeMillis()
        val enteredAt = when {
            phase != DrivingPhase.SEARCHING_EMPTY -> null
            current.phase != DrivingPhase.SEARCHING_EMPTY -> current.zoneCellId?.let { now }
            else -> current.zoneEnteredAtEpochMillis
        }
        val updated = current.copy(
            phase = phase,
            phaseStartedAtEpochMillis = if (phase == DrivingPhase.UNKNOWN) null else now,
            phaseStartGapCountAtStart = if (phase == DrivingPhase.UNKNOWN) null else current.unobservedGapCount,
            zoneEnteredAtEpochMillis = enteredAt,
            updatedAtEpochMillis = now
        )
        save(updated)
        updated
    }

    fun updateZoneResolution(resolution: Int): DrivingTelemetrySnapshot = locked {
        require(resolution in H3ZoneCellAdapter.MIN_RESOLUTION..H3ZoneCellAdapter.MAX_RESOLUTION) {
            "H3 resolution must be 7, 8, or 9"
        }
        val current = load()
        if (current.zoneResolution == resolution) return@locked current
        val updated = current.copy(
            zoneCellId = null,
            zoneResolution = resolution,
            zoneEnteredAtEpochMillis = null,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        save(updated)
        updated
    }

    fun updateShiftBudget(budget: DrivingShiftBudget): DrivingTelemetrySnapshot = locked {
        require(budget.isValid()) { "Shift budget contains invalid values" }
        val updated = load().copy(
            shiftBudget = budget,
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        save(updated)
        updated
    }

    fun clear() = locked {
        atomicFile.delete()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) keyStore.deleteEntry(keyAlias)
    }

    private fun validate(snapshot: DrivingTelemetrySnapshot) {
        require(snapshot.shiftId == null || (snapshot.shiftId.isNotBlank() && snapshot.shiftId.length <= 128)) {
            "Shift ID is invalid"
        }
        require(snapshot.accumulatedDistanceMeters.isFinite() && snapshot.accumulatedDistanceMeters >= 0.0) {
            "Accumulated distance is invalid"
        }
        require(
            listOf(
                snapshot.emptySearchDistanceMeters,
                snapshot.unpaidPickupDistanceMeters,
                snapshot.passengerTripDistanceMeters,
            ).all { it.isFinite() && it >= 0.0 } && snapshot.unobservedGapCount >= 0
        ) { "Phase distance or GPS gap count is invalid" }
        snapshot.speedKmh?.let {
            require(it.isFinite() && it in 0.0..250.0) { "Speed is invalid" }
        }
        require(snapshot.lastFixEpochMillis == null || snapshot.lastFixEpochMillis >= 0L) {
            "Last fix timestamp is invalid"
        }
        require(snapshot.rejectedFixCount >= 0) { "Rejected fix count is invalid" }
        require(snapshot.updatedAtEpochMillis >= 0L) { "Update timestamp is invalid" }
        snapshot.phaseStartedAtEpochMillis?.let {
            require(it >= 0L && it <= snapshot.updatedAtEpochMillis && snapshot.phase != DrivingPhase.UNKNOWN) {
                "Phase start timestamp is invalid"
            }
        }
        snapshot.phaseStartGapCountAtStart?.let {
            require(it >= 0 && snapshot.phaseStartedAtEpochMillis != null) {
                "Phase start GPS-gap baseline is invalid"
            }
        }
        require(snapshot.zoneResolution in H3ZoneCellAdapter.MIN_RESOLUTION..H3ZoneCellAdapter.MAX_RESOLUTION) {
            "H3 zone resolution must be 7, 8, or 9"
        }
        require(snapshot.zoneCellId == null || H3ZoneCellAdapter.isCellAddress(snapshot.zoneCellId)) {
            "H3 zone cell address is invalid"
        }
        require(snapshot.zoneEnteredAtEpochMillis == null ||
            (snapshot.zoneEnteredAtEpochMillis >= 0L &&
                snapshot.zoneEnteredAtEpochMillis <= snapshot.updatedAtEpochMillis)
        ) { "Zone entry timestamp is invalid" }
        require(snapshot.zoneCellId != null || snapshot.zoneEnteredAtEpochMillis == null) {
            "A zone entry timestamp requires a current H3 cell"
        }
        require(snapshot.shiftBudget.isValid()) { "Shift budget is invalid" }
    }

    private fun encode(snapshot: DrivingTelemetrySnapshot): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(FORMAT_VERSION)
                data.writeUTF(snapshot.phase.name)
                data.writeBoolean(snapshot.shiftId != null)
                snapshot.shiftId?.let(data::writeUTF)
                data.writeDouble(snapshot.accumulatedDistanceMeters)
                data.writeBoolean(snapshot.speedKmh != null)
                snapshot.speedKmh?.let(data::writeDouble)
                data.writeBoolean(snapshot.lastFixEpochMillis != null)
                snapshot.lastFixEpochMillis?.let(data::writeLong)
                data.writeInt(snapshot.rejectedFixCount)
                data.writeLong(snapshot.updatedAtEpochMillis)
                writeNullableDouble(data, snapshot.shiftBudget.targetNetEgp)
                writeNullableDouble(data, snapshot.shiftBudget.plannedMinutes)
                writeNullableDouble(data, snapshot.shiftBudget.maximumShiftKilometers)
                writeNullableDouble(data, snapshot.shiftBudget.distanceBeforeTrackingKm)
                writeNullableDouble(data, snapshot.shiftBudget.timeValueEgpPerHour)
                writeNullableDouble(data, snapshot.shiftBudget.pickupRemainingKm)
                writeNullableDouble(data, snapshot.shiftBudget.pickupRemainingMinutes)
                writeNullableDouble(data, snapshot.shiftBudget.actualNetOverrideEgp)
                writeNullableDouble(data, snapshot.shiftBudget.gpsGapDistanceCorrectionKm)
                data.writeBoolean(snapshot.zoneCellId != null)
                snapshot.zoneCellId?.let(data::writeUTF)
                data.writeInt(snapshot.zoneResolution)
                data.writeBoolean(snapshot.zoneEnteredAtEpochMillis != null)
                snapshot.zoneEnteredAtEpochMillis?.let(data::writeLong)
                data.writeDouble(snapshot.emptySearchDistanceMeters)
                data.writeDouble(snapshot.unpaidPickupDistanceMeters)
                data.writeDouble(snapshot.passengerTripDistanceMeters)
                data.writeInt(snapshot.unobservedGapCount)
                data.writeBoolean(snapshot.phaseStartedAtEpochMillis != null)
                snapshot.phaseStartedAtEpochMillis?.let(data::writeLong)
                data.writeBoolean(snapshot.phaseStartGapCountAtStart != null)
                snapshot.phaseStartGapCountAtStart?.let(data::writeInt)
            }
            bytes.toByteArray()
        }

    private fun decode(plain: ByteArray): DrivingTelemetrySnapshot =
        DataInputStream(ByteArrayInputStream(plain)).use { data ->
            val dataVersion = data.readInt()
            if (dataVersion !in 2..FORMAT_VERSION) throw IOException("Unsupported driving telemetry format")
            val phase = try {
                DrivingPhase.valueOf(data.readUTF())
            } catch (error: IllegalArgumentException) {
                throw IOException("Driving telemetry phase is invalid", error)
            }
            val shiftId = if (data.readBoolean()) data.readUTF() else null
            val distance = data.readDouble()
            val speed = if (data.readBoolean()) data.readDouble() else null
            val lastFix = if (data.readBoolean()) data.readLong() else null
            val rejected = data.readInt()
            val updated = data.readLong()
            val budget = if (dataVersion >= 3) {
                DrivingShiftBudget(
                    targetNetEgp = readNullableDouble(data),
                    plannedMinutes = readNullableDouble(data),
                    maximumShiftKilometers = readNullableDouble(data),
                    distanceBeforeTrackingKm = readNullableDouble(data),
                    timeValueEgpPerHour = readNullableDouble(data),
                    pickupRemainingKm = readNullableDouble(data),
                    pickupRemainingMinutes = readNullableDouble(data),
                    actualNetOverrideEgp = if (dataVersion >= 4) readNullableDouble(data) else null,
                    gpsGapDistanceCorrectionKm = if (dataVersion >= 6) readNullableDouble(data) else null
                )
            } else DrivingShiftBudget()
            val zoneCellId = if (dataVersion >= 5 && data.readBoolean()) data.readUTF() else null
            val zoneResolution = if (dataVersion >= 5) data.readInt() else H3ZoneCellAdapter.DEFAULT_RESOLUTION
            val zoneEnteredAt = if (dataVersion >= 5 && data.readBoolean()) data.readLong() else null
            val emptySearchDistance = if (dataVersion >= 6) data.readDouble() else 0.0
            val unpaidPickupDistance = if (dataVersion >= 6) data.readDouble() else 0.0
            val passengerTripDistance = if (dataVersion >= 6) data.readDouble() else 0.0
            val unobservedGapCount = if (dataVersion >= 6) data.readInt() else 0
            val phaseStartedAt = if (dataVersion >= 7 && data.readBoolean()) data.readLong() else null
            val phaseStartGapCount = if (dataVersion >= 7 && data.readBoolean()) data.readInt() else null
            if (data.available() != 0) throw IOException("Driving telemetry has trailing bytes")
            val snapshot = DrivingTelemetrySnapshot(
                phase = phase,
                shiftId = shiftId,
                accumulatedDistanceMeters = distance,
                speedKmh = speed,
                lastFixEpochMillis = lastFix,
                rejectedFixCount = rejected,
                updatedAtEpochMillis = updated,
                shiftBudget = budget,
                zoneCellId = zoneCellId,
                zoneResolution = zoneResolution,
                zoneEnteredAtEpochMillis = zoneEnteredAt,
                emptySearchDistanceMeters = emptySearchDistance,
                unpaidPickupDistanceMeters = unpaidPickupDistance,
                passengerTripDistanceMeters = passengerTripDistance,
                unobservedGapCount = unobservedGapCount,
                phaseStartedAtEpochMillis = phaseStartedAt,
                phaseStartGapCountAtStart = phaseStartGapCount
            )
            try {
                validate(snapshot)
            } catch (error: IllegalArgumentException) {
                throw IOException("Driving telemetry contains invalid values", error)
            }
            snapshot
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
            throw IOException("Driving telemetry has an invalid size")
        }
        val storedHeader = envelope.copyOfRange(0, HEADER.size)
        if (!storedHeader.contentEquals(HEADER)) {
            throw IOException("Driving telemetry format is unsupported")
        }
        val nonce = envelope.copyOfRange(HEADER.size, HEADER.size + NONCE_BYTES)
        val encrypted = envelope.copyOfRange(HEADER.size + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(HEADER)
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IOException("Driving telemetry integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt driving telemetry", error)
        } finally {
            storedHeader.fill(0)
            nonce.fill(0)
            encrypted.fill(0)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun writeNullableDouble(data: DataOutputStream, value: Double?) {
        data.writeBoolean(value != null)
        value?.let(data::writeDouble)
    }

    private fun readNullableDouble(data: DataInputStream): Double? =
        if (data.readBoolean()) data.readDouble() else null

    private fun readBounded(input: InputStream): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(1_024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            if (bytes.size() + count > MAX_FILE_BYTES) throw IOException("Driving telemetry exceeds the size limit")
            bytes.write(buffer, 0, count)
        }
        return bytes.toByteArray()
    }

    companion object {
        private const val FILE_NAME = "fleet-commander-driving-telemetry-v1.enc"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleet_commander_driving_telemetry_aes_v1"
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val MAX_FILE_BYTES = 4 * 1024
        private const val FORMAT_VERSION = 7
        private val HEADER = byteArrayOf(0x46, 0x43, 0x44, 0x54, 0x01) // FCDT v1
    }
}
