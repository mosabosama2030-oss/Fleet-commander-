package com.mosaabai.fleetcommander.operations

import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Versioned, deterministic binary codec for decision snapshots.
 * It stores structured decision facts only; it never stores notification text or location data.
 */
internal object RideDecisionSnapshotCodec {
    private const val MAGIC = 0x4643444D // FCDM
    private const val VERSION = 1
    const val MAX_SNAPSHOTS = 500
    const val MAX_ENCODED_BYTES = 2 * 1024 * 1024
    private const val MAX_INPUT_SOURCES = 64

    fun encode(snapshots: List<RideDecisionSnapshot>): ByteArray {
        validateCollection(snapshots)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(VERSION)
            out.writeInt(snapshots.size)
            snapshots.forEach { snapshot ->
                out.writeUTF(snapshot.offerId)
                out.writeUTF(snapshot.provider)
                out.writeLong(snapshot.capturedAtEpochMillis)
                out.writeUTF(snapshot.recommendation.name)
                writeNullableDouble(out, snapshot.estimatedNetEgp)
                writeNullableDouble(out, snapshot.estimatedNetPerHourEgp)
                writeNullableDouble(out, snapshot.estimatedNetPerKmEgp)
                writeNullableDouble(out, snapshot.totalDistanceKm)
                writeNullableDouble(out, snapshot.fareEgp)
                writeNullableString(out, snapshot.fareBasis)
                writeNullableDouble(out, snapshot.commissionPercent)
                writeNullableDouble(out, snapshot.pickupDistanceKm)
                writeNullableDouble(out, snapshot.tripDistanceKm)
                writeNullableDouble(out, snapshot.emptyReturnDistanceKm)
                writeNullableDouble(out, snapshot.durationMinutes)
                writeNullableDouble(out, snapshot.fuelConsumptionLitersPer100Km)
                writeNullableDouble(out, snapshot.fuelPriceEgpPerLiter)
                writeNullableDouble(out, snapshot.maintenanceCostEgpPerKm)
                writeNullableDouble(out, snapshot.otherCostEgp)
                val sources = snapshot.inputSources.toSortedMap()
                out.writeInt(sources.size)
                sources.forEach { (field, source) ->
                    out.writeUTF(field)
                    out.writeUTF(source.name)
                }
            }
        }
        return bytes.toByteArray().also {
            if (it.size > MAX_ENCODED_BYTES) throw IOException("Decision memory exceeds the size limit")
        }
    }

    fun decode(bytes: ByteArray): List<RideDecisionSnapshot> {
        if (bytes.size !in 12..MAX_ENCODED_BYTES) throw IOException("Decision memory has an invalid size")
        return try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                if (input.readInt() != MAGIC) throw IOException("Decision memory header is invalid")
                val version = input.readInt()
                if (version != VERSION) throw IOException("Unsupported decision memory version: $version")
                val count = input.readInt()
                if (count !in 0..MAX_SNAPSHOTS) throw IOException("Decision memory count is invalid")
                val snapshots = List(count) {
                    val offerId = input.readUTF()
                    val provider = input.readUTF()
                    val capturedAt = input.readLong()
                    val recommendation = enumValue<ShiftRecommendation>(input.readUTF())
                    val estimatedNet = readNullableDouble(input)
                    val estimatedPerHour = readNullableDouble(input)
                    val estimatedPerKm = readNullableDouble(input)
                    val totalDistance = readNullableDouble(input)
                    val fare = readNullableDouble(input)
                    val fareBasis = readNullableString(input)
                    val commission = readNullableDouble(input)
                    val pickup = readNullableDouble(input)
                    val trip = readNullableDouble(input)
                    val emptyReturn = readNullableDouble(input)
                    val duration = readNullableDouble(input)
                    val fuelConsumption = readNullableDouble(input)
                    val fuelPrice = readNullableDouble(input)
                    val maintenance = readNullableDouble(input)
                    val otherCost = readNullableDouble(input)
                    val sourceCount = input.readInt()
                    if (sourceCount !in 0..MAX_INPUT_SOURCES) throw IOException("Decision source count is invalid")
                    val sources = LinkedHashMap<String, ShiftInputSource>(sourceCount)
                    repeat(sourceCount) {
                        val field = input.readUTF()
                        val source = enumValue<ShiftInputSource>(input.readUTF())
                        if (sources.put(field, source) != null) throw IOException("Duplicate decision source field")
                    }
                    RideDecisionSnapshot(
                        offerId = offerId,
                        provider = provider,
                        capturedAtEpochMillis = capturedAt,
                        recommendation = recommendation,
                        estimatedNetEgp = estimatedNet,
                        estimatedNetPerHourEgp = estimatedPerHour,
                        estimatedNetPerKmEgp = estimatedPerKm,
                        totalDistanceKm = totalDistance,
                        fareEgp = fare,
                        fareBasis = fareBasis,
                        commissionPercent = commission,
                        pickupDistanceKm = pickup,
                        tripDistanceKm = trip,
                        emptyReturnDistanceKm = emptyReturn,
                        durationMinutes = duration,
                        fuelConsumptionLitersPer100Km = fuelConsumption,
                        fuelPriceEgpPerLiter = fuelPrice,
                        maintenanceCostEgpPerKm = maintenance,
                        otherCostEgp = otherCost,
                        inputSources = sources,
                    ).also(RideDecisionSnapshotRules::validate)
                }
                if (input.available() != 0) throw IOException("Decision memory contains trailing bytes")
                validateCollection(snapshots)
                snapshots
            }
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException("Decision memory could not be decoded", error)
        }
    }

    fun upsert(existing: List<RideDecisionSnapshot>, snapshot: RideDecisionSnapshot): List<RideDecisionSnapshot> {
        RideDecisionSnapshotRules.validate(snapshot)
        validateCollection(existing)
        return (existing.filterNot { it.offerId == snapshot.offerId } + snapshot)
            .sortedWith(compareBy<RideDecisionSnapshot> { it.capturedAtEpochMillis }.thenBy { it.offerId })
            .takeLast(MAX_SNAPSHOTS)
            .also(::validateCollection)
    }

    private fun validateCollection(snapshots: List<RideDecisionSnapshot>) {
        require(snapshots.size <= MAX_SNAPSHOTS) { "Too many decision snapshots" }
        val offerIds = HashSet<String>(snapshots.size)
        snapshots.forEach { snapshot ->
            RideDecisionSnapshotRules.validate(snapshot)
            require(offerIds.add(snapshot.offerId)) { "Duplicate decision snapshot offer ID" }
            require(snapshot.inputSources.size <= MAX_INPUT_SOURCES) { "Too many decision input sources" }
        }
    }

    private inline fun <reified T : Enum<T>> enumValue(value: String): T =
        try { enumValueOf<T>(value) } catch (error: IllegalArgumentException) {
            throw IOException("Unknown decision memory enum value", error)
        }

    private fun writeNullableDouble(out: DataOutputStream, value: Double?) {
        out.writeBoolean(value != null)
        if (value != null) out.writeDouble(value)
    }

    private fun readNullableDouble(input: DataInputStream): Double? =
        if (input.readBoolean()) input.readDouble() else null

    private fun writeNullableString(out: DataOutputStream, value: String?) {
        out.writeBoolean(value != null)
        if (value != null) out.writeUTF(value)
    }

    private fun readNullableString(input: DataInputStream): String? =
        if (input.readBoolean()) input.readUTF() else null
}
