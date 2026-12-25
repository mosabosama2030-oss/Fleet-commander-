package com.mosaabai.fleetcommander.operations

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
 * Device-local encrypted storage for vehicle assumptions and manually recorded ride outcomes.
 * Uses its own Keystore key and does not export this data through the chat backup.
 *
 * Every read/modify/write transaction is serialized by the backing-file path. The UI and
 * LocationForegroundService own different store instances, but they share this same file.
 */
class DriverOperationsStore private constructor(
    private val atomicFile: AtomicFile,
    private val keyAlias: String,
) {
    constructor(context: Context) : this(
        AtomicFile(File(context.applicationContext.filesDir, FILE_NAME)),
        KEY_ALIAS,
    )

    /**
     * Isolated constructor for Android instrumentation tests. It uses a unique AtomicFile
     * and Android Keystore alias, so tests never clear or overwrite the driver's real data.
     */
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

    fun load(): DriverOperationsState = locked {
        val envelope = try {
            atomicFile.openRead().use { readBounded(it, MAX_ENVELOPE_BYTES) }
        } catch (_: FileNotFoundException) {
            return@locked DriverOperationsState()
        }
        val plain = decrypt(envelope)
        try {
            decode(plain).also(DriverOperationsRules::validateState)
        } finally {
            plain.fill(0)
            envelope.fill(0)
        }
    }

    fun saveVehicleProfile(profile: VehicleOperatingProfile) = locked {
        DriverOperationsRules.validateProfile(profile)
        val state = load().copy(vehicleProfile = profile)
        write(state)
    }

    fun appendRide(record: RideHistoryRecord) = locked {
        write(DriverOperationsRules.append(load(), record))
    }

    fun appendSnapshot(snapshot: RideDecisionSnapshot) = locked {
        write(DriverOperationsRules.appendSnapshot(load(), snapshot))
    }

    fun appendZoneOperatingSample(sample: ZoneOperatingSample) = locked {
        write(DriverOperationsRules.appendZoneOperatingSample(load(), sample))
    }

    fun startRentalPeriod(startedAtEpochMillis: Long): RentalPeriodLedger = locked {
        val state = load()
        val id = java.util.UUID.randomUUID().toString()
        val updated = DriverOperationsRules.startRentalPeriod(
            state = state,
            profile = state.vehicleProfile,
            startedAtEpochMillis = startedAtEpochMillis,
            id = id,
        )
        write(updated)
        updated.rentalPeriods.single { it.id == id }
    }

    fun appendRentalActivity(
        periodId: String,
        type: RentalActivityType,
        durationMinutes: Double,
        recordedAtEpochMillis: Long,
    ) = locked {
        val state = load()
        val updated = DriverOperationsRules.appendRentalActivity(
            state,
            periodId,
            RentalPeriodActivity(
                id = java.util.UUID.randomUUID().toString(),
                type = type,
                durationMinutes = durationMinutes,
                recordedAtEpochMillis = recordedAtEpochMillis,
            ),
        )
        write(updated)
    }

    fun appendRentalActivity(periodId: String, activity: RentalPeriodActivity) = locked {
        write(DriverOperationsRules.appendRentalActivity(load(), periodId, activity))
    }

    fun removeRentalActivity(periodId: String, activityId: String) = locked {
        write(DriverOperationsRules.removeRentalActivity(load(), periodId, activityId))
    }

    fun closeRentalPeriod(periodId: String, closedAtEpochMillis: Long) = locked {
        write(DriverOperationsRules.closeRentalPeriod(load(), periodId, closedAtEpochMillis))
    }

    fun clear() = locked {
        atomicFile.delete()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) keyStore.deleteEntry(keyAlias)
    }

    private fun write(state: DriverOperationsState) {
        DriverOperationsRules.validateState(state)
        val plain = encode(state)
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
            throw IOException("Unable to write encrypted driver operations data", error)
        } finally {
            envelope.fill(0)
        }
    }

    private fun encode(state: DriverOperationsState): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(MAGIC)
                data.writeInt(FORMAT_VERSION)
                data.writeBoolean(state.vehicleProfile != null)
                state.vehicleProfile?.let { profile ->
                    writeNullableDouble(data, profile.fuelConsumptionLitersPer100Km)
                    writeNullableDouble(data, profile.fuelPriceEgpPerLiter)
                    writeNullableDouble(data, profile.maintenanceCostEgpPerKm)
                    writeNullableDouble(data, profile.minimumNetPerHourEgp)
                    writeNullableDouble(data, profile.minimumNetPerKmEgp)
                    data.writeLong(profile.updatedAtEpochMillis)
                }
                data.writeInt(state.rideHistory.size)
                state.rideHistory.forEach { record ->
                    data.writeUTF(record.id)
                    data.writeUTF(record.provider.name)
                    data.writeUTF(record.status.name)
                    data.writeLong(record.recordedAtEpochMillis)
                    writeNullableDouble(data, record.estimatedFareEgp)
                    writeNullableDouble(data, record.estimatedNetEgp)
                    writeNullableDouble(data, record.actualDriverPayoutEgp)
                    writeNullableDouble(data, record.actualTotalDistanceKm)
                    writeNullableDouble(data, record.actualDurationMinutes)
                    writeNullableDouble(data, record.actualFuelCostEgp)
                    writeNullableDouble(data, record.actualMaintenanceCostEgp)
                    writeNullableDouble(data, record.actualOtherCostsEgp)
                    data.writeBoolean(record.sourceOfferId != null)
                    record.sourceOfferId?.let(data::writeUTF)
                    data.writeBoolean(record.zoneId != null)
                    record.zoneId?.let(data::writeUTF)
                    writeNullableDouble(data, record.waitBeforeRideMinutes)
                }
                data.writeInt(state.decisionSnapshots.size)
                state.decisionSnapshots.forEach { snapshot ->
                    data.writeUTF(snapshot.offerId)
                    data.writeUTF(snapshot.provider)
                    data.writeLong(snapshot.capturedAtEpochMillis)
                    data.writeUTF(snapshot.recommendation.name)
                    writeNullableDouble(data, snapshot.estimatedNetEgp)
                    writeNullableDouble(data, snapshot.estimatedNetPerHourEgp)
                    writeNullableDouble(data, snapshot.estimatedNetPerKmEgp)
                    writeNullableDouble(data, snapshot.totalDistanceKm)
                    writeNullableDouble(data, snapshot.fareEgp)
                    writeNullableString(data, snapshot.fareBasis)
                    writeNullableDouble(data, snapshot.commissionPercent)
                    writeNullableDouble(data, snapshot.pickupDistanceKm)
                    writeNullableDouble(data, snapshot.tripDistanceKm)
                    writeNullableDouble(data, snapshot.emptyReturnDistanceKm)
                    writeNullableDouble(data, snapshot.durationMinutes)
                    writeNullableDouble(data, snapshot.fuelConsumptionLitersPer100Km)
                    writeNullableDouble(data, snapshot.fuelPriceEgpPerLiter)
                    writeNullableDouble(data, snapshot.maintenanceCostEgpPerKm)
                    writeNullableDouble(data, snapshot.otherCostEgp)
                    data.writeInt(snapshot.inputSources.size)
                    snapshot.inputSources.toSortedMap().forEach { (field, source) ->
                        data.writeUTF(field)
                        data.writeUTF(source.name)
                    }
                    data.writeBoolean(snapshot.zoneId != null)
                    snapshot.zoneId?.let(data::writeUTF)
                    writeNullableDouble(data, snapshot.waitBeforeRideMinutes)
                }
                data.writeInt(state.zoneOperatingSamples.size)
                state.zoneOperatingSamples.forEach { sample ->
                    data.writeUTF(sample.id)
                    data.writeUTF(sample.zoneId)
                    data.writeLong(sample.observedAtEpochMillis)
                    data.writeLong(sample.recordedAtEpochMillis)
                    data.writeDouble(sample.actualNetEgp)
                    data.writeDouble(sample.operatingMinutes)
                    data.writeDouble(sample.operatingKilometers)
                }

                // V7 extension is appended after legacy sections to keep V1-V6 byte layouts intact.
                data.writeBoolean(state.vehicleProfile != null)
                state.vehicleProfile?.let { profile ->
                    writeNullableDouble(data, profile.blendedFuelCostEgpPerKm)
                    writeNullableDouble(data, profile.rentalPerShiftEgp)
                    writeNullableDouble(data, profile.rentalFullDayEgp)
                    data.writeBoolean(profile.rentalMode != null)
                    profile.rentalMode?.let { data.writeUTF(it.name) }
                    writeNullableDouble(data, profile.shiftCoverageMinutes)
                    writeNullableDouble(data, profile.fullDayCoverageMinutes)
                }
                data.writeInt(state.decisionSnapshots.size)
                state.decisionSnapshots.forEach { snapshot ->
                    writeNullableDouble(data, snapshot.blendedFuelCostEgpPerKm)
                    writeNullableDouble(data, snapshot.allocatedRentalCostEgp)
                }

                // V8 period ledger: one selected charge, allocated across mutually-exclusive activity minutes.
                data.writeInt(state.rentalPeriods.size)
                state.rentalPeriods.forEach { period ->
                    data.writeUTF(period.id)
                    data.writeUTF(period.mode.name)
                    data.writeDouble(period.amountEgp)
                    data.writeDouble(period.coverageMinutes)
                    data.writeLong(period.startedAtEpochMillis)
                    data.writeBoolean(period.closedAtEpochMillis != null)
                    period.closedAtEpochMillis?.let(data::writeLong)
                    data.writeInt(period.activities.size)
                    period.activities.forEach { activity ->
                        data.writeUTF(activity.id)
                        data.writeUTF(activity.type.name)
                        data.writeDouble(activity.durationMinutes)
                        data.writeLong(activity.recordedAtEpochMillis)
                        data.writeBoolean(activity.startedAtEpochMillis != null)
                        activity.startedAtEpochMillis?.let(data::writeLong)
                        data.writeBoolean(activity.endedAtEpochMillis != null)
                        activity.endedAtEpochMillis?.let(data::writeLong)
                    }
                }
            }
            bytes.toByteArray()
        }.also {
            if (it.size > MAX_PLAIN_BYTES) throw IOException("Driver operations data exceeds the size limit")
        }

    private fun decode(plain: ByteArray): DriverOperationsState = decodeDriverOperationsData(plain)

    private fun encrypt(plain: ByteArray): ByteArray {
        val header = header()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Android Keystore must generate the GCM IV when randomized encryption is required.
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val nonce = cipher.iv
            ?: throw GeneralSecurityException("Android Keystore did not provide a GCM IV")
        if (nonce.size != NONCE_BYTES) {
            throw GeneralSecurityException("Android Keystore returned an invalid GCM IV")
        }
        cipher.updateAAD(header)
        val cipherText = cipher.doFinal(plain)
        return ByteArrayOutputStream(header.size + nonce.size + cipherText.size).use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.write(header)
                out.write(nonce)
                out.write(cipherText)
            }
            bytes.toByteArray()
        }
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        if (envelope.size !in (HEADER_BYTES + NONCE_BYTES + MIN_TAG_BYTES)..MAX_ENVELOPE_BYTES) {
            throw IOException("Encrypted driver operations file has an invalid size")
        }
        val header = envelope.copyOfRange(0, HEADER_BYTES)
        val headerMagic = header.copyOfRange(0, 4)
        val headerVersion = header[4].toInt() and 0xFF
        if (!headerMagic.contentEquals(MAGIC_BYTES) ||
            headerVersion !in LEGACY_FORMAT_VERSION..FORMAT_VERSION
        ) throw IOException("Unsupported driver operations envelope")
        val nonce = envelope.copyOfRange(HEADER_BYTES, HEADER_BYTES + NONCE_BYTES)
        val encrypted = envelope.copyOfRange(HEADER_BYTES + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IOException("Driver operations integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt driver operations data", error)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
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
            if (output.size() + count > maxBytes) throw IOException("Driver operations file is too large")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun writeNullableDouble(data: DataOutputStream, value: Double?) {
        data.writeBoolean(value != null)
        value?.let(data::writeDouble)
    }

    private fun writeNullableString(data: DataOutputStream, value: String?) {
        data.writeBoolean(value != null)
        value?.let(data::writeUTF)
    }

    private fun header(): ByteArray = byteArrayOf(
        0x46, 0x43, 0x4F, 0x50, FORMAT_VERSION.toByte(), // FCOP
    )

    companion object {
        private const val FILE_NAME = "fleet-commander-driver-operations.enc"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleet_commander_driver_ops_aes_v1"
        private const val LEGACY_FORMAT_VERSION = 1
        private const val FORMAT_VERSION = 9
        private val MAGIC_BYTES = byteArrayOf(0x46, 0x43, 0x4F, 0x50) // FCOP
        private const val MAGIC = 0x46434F50 // FCOP
        private const val HEADER_BYTES = 5
        private const val NONCE_BYTES = 12
        private const val MIN_TAG_BYTES = 16
        private const val TAG_BITS = 128
        // The V8 period ledger can hold 250 periods × 64 activities plus legacy ride/snapshot data.
        // Keep a finite read bound while leaving room for the documented maximum state.
        private const val MAX_PLAIN_BYTES = 4 * 1024 * 1024
        private const val MAX_ENVELOPE_BYTES = MAX_PLAIN_BYTES + 64
    }
}

private const val DRIVER_OPERATIONS_MAGIC = 0x46434F50 // FCOP
private const val DRIVER_OPERATIONS_LEGACY_FORMAT_VERSION = 1
private const val DRIVER_OPERATIONS_FORMAT_VERSION = 9

private fun readNullableDouble(data: DataInputStream): Double? =
    if (data.readBoolean()) data.readDouble() else null

private fun readNullableString(data: DataInputStream): String? =
    if (data.readBoolean()) data.readUTF() else null

private inline fun <reified T : Enum<T>> enumValue(value: String): T =
    try {
        enumValueOf<T>(value)
    } catch (error: IllegalArgumentException) {
        throw IOException("Driver operations file contains an invalid enum", error)
    }

/**
 * Pure plaintext decoder, separated from Android Keystore/AtomicFile so version migrations
 * can be verified with deterministic V1–V9 fixtures in local unit tests.
 */
internal fun decodeDriverOperationsData(plain: ByteArray): DriverOperationsState =
    DataInputStream(ByteArrayInputStream(plain)).use { data ->
        if (data.readInt() != DRIVER_OPERATIONS_MAGIC) throw IOException("Driver operations data has an invalid header")
        val dataVersion = data.readInt()
        if (dataVersion !in DRIVER_OPERATIONS_LEGACY_FORMAT_VERSION..DRIVER_OPERATIONS_FORMAT_VERSION) {
            throw IOException("Unsupported driver operations data version")
        }
        val profile = if (data.readBoolean()) {
            VehicleOperatingProfile(
                fuelConsumptionLitersPer100Km = readNullableDouble(data),
                fuelPriceEgpPerLiter = readNullableDouble(data),
                maintenanceCostEgpPerKm = readNullableDouble(data),
                minimumNetPerHourEgp = readNullableDouble(data),
                minimumNetPerKmEgp = readNullableDouble(data),
                updatedAtEpochMillis = data.readLong(),
            )
        } else null

        val count = data.readInt()
        if (count !in 0..DriverOperationsRules.MAX_RIDE_RECORDS) {
            throw IOException("Driver operations record count is invalid")
        }
        val records = buildList(count) {
            repeat(count) {
                add(
                    RideHistoryRecord(
                        id = data.readUTF(),
                        provider = enumValue<RideLogProvider>(data.readUTF()),
                        status = enumValue<RideLogStatus>(data.readUTF()),
                        recordedAtEpochMillis = data.readLong(),
                        estimatedFareEgp = readNullableDouble(data),
                        estimatedNetEgp = readNullableDouble(data),
                        actualDriverPayoutEgp = readNullableDouble(data),
                        actualTotalDistanceKm = readNullableDouble(data),
                        actualDurationMinutes = readNullableDouble(data),
                        actualFuelCostEgp = readNullableDouble(data),
                        actualMaintenanceCostEgp = readNullableDouble(data),
                        actualOtherCostsEgp = readNullableDouble(data),
                        sourceOfferId = if (dataVersion >= 2 && data.readBoolean()) data.readUTF() else null,
                        zoneId = if (dataVersion >= 4 && data.readBoolean()) data.readUTF() else null,
                        waitBeforeRideMinutes = if (dataVersion >= 4) readNullableDouble(data) else null,
                    ),
                )
            }
        }
        val snapshots = if (dataVersion >= 3) {
            val snapshotCount = data.readInt()
            if (snapshotCount !in 0..DriverOperationsRules.MAX_DECISION_SNAPSHOTS) {
                throw IOException("Decision snapshot count is invalid")
            }
            buildList(snapshotCount) {
                repeat(snapshotCount) {
                    val offerId = data.readUTF()
                    val provider = data.readUTF()
                    val capturedAt = data.readLong()
                    val recommendation = enumValue<com.mosaabai.fleetcommander.shift.ShiftRecommendation>(data.readUTF())
                    val estimatedNet = readNullableDouble(data)
                    val netPerHour = readNullableDouble(data)
                    val netPerKm = readNullableDouble(data)
                    val totalDistance = readNullableDouble(data)
                    val fare = readNullableDouble(data)
                    val fareBasis = readNullableString(data)
                    val commission = readNullableDouble(data)
                    val pickup = readNullableDouble(data)
                    val trip = readNullableDouble(data)
                    val emptyReturn = readNullableDouble(data)
                    val duration = readNullableDouble(data)
                    val fuelConsumption = readNullableDouble(data)
                    val fuelPrice = readNullableDouble(data)
                    val maintenance = readNullableDouble(data)
                    val otherCost = readNullableDouble(data)
                    val sourceCount = data.readInt()
                    if (sourceCount !in 0..32) throw IOException("Decision snapshot source count is invalid")
                    val sources = buildMap {
                        repeat(sourceCount) {
                            val field = data.readUTF()
                            val source = enumValue<com.mosaabai.fleetcommander.shift.ShiftInputSource>(data.readUTF())
                            if (put(field, source) != null) throw IOException("Duplicate decision snapshot source field")
                        }
                    }
                    val zoneId = if (dataVersion >= 5 && data.readBoolean()) data.readUTF() else null
                    val waitBeforeRide = if (dataVersion >= 5) readNullableDouble(data) else null
                    add(RideDecisionSnapshot(
                        offerId, provider, capturedAt, recommendation, estimatedNet, netPerHour,
                        netPerKm, totalDistance, fare, fareBasis, commission, pickup, trip,
                        emptyReturn, duration, fuelConsumption, fuelPrice, maintenance, otherCost, sources,
                        zoneId, waitBeforeRide,
                    ))
                }
            }
        } else emptyList()
        val zoneSamples = if (dataVersion >= 6) {
            val sampleCount = data.readInt()
            if (sampleCount !in 0..DriverOperationsRules.MAX_ZONE_OPERATING_SAMPLES) {
                throw IOException("Zone operating sample count is invalid")
            }
            buildList(sampleCount) {
                repeat(sampleCount) {
                    add(
                        ZoneOperatingSample(
                            id = data.readUTF(),
                            zoneId = data.readUTF(),
                            observedAtEpochMillis = data.readLong(),
                            recordedAtEpochMillis = data.readLong(),
                            actualNetEgp = data.readDouble(),
                            operatingMinutes = data.readDouble(),
                            operatingKilometers = data.readDouble(),
                        ),
                    )
                }
            }
        } else emptyList()

        var extendedProfile = profile
        var extendedSnapshots = snapshots
        if (dataVersion >= 7) {
            if (data.readBoolean()) {
                val existing = extendedProfile
                    ?: throw IOException("Vehicle profile extension exists without a base profile")
                val blendedFuelCost = readNullableDouble(data)
                val rentalPerShift = readNullableDouble(data)
                val rentalFullDay = readNullableDouble(data)
                val rentalMode = if (data.readBoolean()) {
                    enumValue<VehicleRentalMode>(data.readUTF())
                } else null
                val shiftCoverage = readNullableDouble(data)
                val fullDayCoverage = readNullableDouble(data)
                extendedProfile = existing.copy(
                    blendedFuelCostEgpPerKm = blendedFuelCost,
                    rentalPerShiftEgp = rentalPerShift,
                    rentalFullDayEgp = rentalFullDay,
                    rentalMode = rentalMode,
                    shiftCoverageMinutes = shiftCoverage,
                    fullDayCoverageMinutes = fullDayCoverage,
                )
            }
            val extensionSnapshotCount = data.readInt()
            if (extensionSnapshotCount != snapshots.size) {
                throw IOException("Decision snapshot extension count does not match the legacy section")
            }
            extendedSnapshots = snapshots.map { snapshot ->
                snapshot.copy(
                    blendedFuelCostEgpPerKm = readNullableDouble(data),
                    allocatedRentalCostEgp = readNullableDouble(data),
                )
            }
        }
        val rentalPeriods = if (dataVersion >= 8) {
            val periodCount = data.readInt()
            if (periodCount !in 0..DriverOperationsRules.MAX_RENTAL_PERIODS) {
                throw IOException("Rental period count is invalid")
            }
            buildList(periodCount) {
                repeat(periodCount) {
                    val id = data.readUTF()
                    val mode = enumValue<VehicleRentalMode>(data.readUTF())
                    val amount = data.readDouble()
                    val coverage = data.readDouble()
                    val startedAt = data.readLong()
                    val closedAt = if (data.readBoolean()) data.readLong() else null
                    val activityCount = data.readInt()
                    if (activityCount !in 0..DriverOperationsRules.MAX_RENTAL_ACTIVITIES_PER_PERIOD) {
                        throw IOException("Rental activity count is invalid")
                    }
                    val activities = buildList(activityCount) {
                        repeat(activityCount) {
                            add(
                                RentalPeriodActivity(
                                    id = data.readUTF(),
                                    type = enumValue<RentalActivityType>(data.readUTF()),
                                    durationMinutes = data.readDouble(),
                                    recordedAtEpochMillis = data.readLong(),
                                    startedAtEpochMillis = if (dataVersion >= 9 && data.readBoolean()) data.readLong() else null,
                                    endedAtEpochMillis = if (dataVersion >= 9 && data.readBoolean()) data.readLong() else null,
                                ),
                            )
                        }
                    }
                    add(
                        RentalPeriodLedger(
                            id = id,
                            mode = mode,
                            amountEgp = amount,
                            coverageMinutes = coverage,
                            startedAtEpochMillis = startedAt,
                            activities = activities,
                            closedAtEpochMillis = closedAt,
                        ),
                    )
                }
            }
        } else emptyList()
        if (data.available() != 0) throw IOException("Driver operations data contains trailing bytes")
        DriverOperationsState(extendedProfile, records, extendedSnapshots, zoneSamples, rentalPeriods)
    }
