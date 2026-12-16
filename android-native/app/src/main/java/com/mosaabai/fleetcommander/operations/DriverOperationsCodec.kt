package com.mosaabai.fleetcommander.operations

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Pure, versioned binary codec. Version 6 adds operating-window samples after the
 * existing V5 decision-snapshot section. V1–V5 layouts are read without reinterpretation.
 */
internal object DriverOperationsCodec {
    const val LEGACY_FORMAT_VERSION = 1
    const val FORMAT_VERSION = 6
    const val MAGIC = 0x46434F50 // FCOP
    const val MAX_PLAIN_BYTES = 512 * 1024

    private val MAGIC_BYTES = byteArrayOf(0x46, 0x43, 0x4F, 0x50)

fun encode(state: DriverOperationsState): ByteArray =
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
            }
                data.writeInt(state.zoneOperatingSamples.size)
                state.zoneOperatingSamples.forEach { sample ->
                    data.writeUTF(sample.id)
                    data.writeUTF(sample.zoneId)
                    data.writeLong(sample.recordedAtEpochMillis)
                    data.writeLong(sample.observedAtEpochMillis)
                    data.writeDouble(sample.actualNetEgp)
                    data.writeDouble(sample.operatingMinutes)
                    data.writeDouble(sample.operatingKilometers)
                }
            bytes.toByteArray()
        }.also {
            if (it.size > MAX_PLAIN_BYTES) throw IOException("Driver operations data exceeds the size limit")
        }
fun decode(plain: ByteArray): DriverOperationsState =
        DataInputStream(ByteArrayInputStream(plain)).use { data ->
            if (data.readInt() != MAGIC) throw IOException("Driver operations data has an invalid header")
            val dataVersion = data.readInt()
            if (dataVersion !in LEGACY_FORMAT_VERSION..FORMAT_VERSION) {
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
                                recordedAtEpochMillis = data.readLong(),
                                observedAtEpochMillis = data.readLong(),
                                actualNetEgp = data.readDouble(),
                                operatingMinutes = data.readDouble(),
                                operatingKilometers = data.readDouble(),
                            ),
                        )
                    }
                }
            } else emptyList()
            if (data.available() != 0) throw IOException("Driver operations data contains trailing bytes")
            DriverOperationsState(profile, records, snapshots, zoneSamples)
        }
private fun writeNullableDouble(data: DataOutputStream, value: Double?) {
        data.writeBoolean(value != null)
        value?.let(data::writeDouble)
    }

    private fun readNullableDouble(data: DataInputStream): Double? =
        if (data.readBoolean()) data.readDouble() else null

    private fun writeNullableString(data: DataOutputStream, value: String?) {
        data.writeBoolean(value != null)
        value?.let(data::writeUTF)
    }

    private fun readNullableString(data: DataInputStream): String? =
        if (data.readBoolean()) data.readUTF() else null

    private inline fun <reified T : Enum<T>> enumValue(value: String): T =
        try {
            enumValueOf<T>(value)
        } catch (error: IllegalArgumentException) {
            throw IOException("Driver operations file contains an invalid enum", error)
        }
}
