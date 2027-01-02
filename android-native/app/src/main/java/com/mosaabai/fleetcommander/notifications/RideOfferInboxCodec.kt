package com.mosaabai.fleetcommander.notifications

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Byte layout of the encrypted ride-offer inbox.
 *
 * Kept free of Android types so the round trip can be exercised by a plain JVM
 * test. Version 2 adds the split legs, the on-screen commission, the card
 * system and the bid chips that the parser now reads.
 *
 * Version 3 removes the rider place names from the format altogether: a stored
 * offer is the numbers the verdict needs and nothing that identifies the rider
 * (see [RideOfferPrivacyPolicy]). A version 2 file is unreadable by design and
 * is discarded on load rather than migrated.
 */
object RideOfferInboxCodec {
    const val FORMAT_VERSION = 3
    private const val MAX_EVENTS = RideOfferRetentionPolicy.MAX_EVENTS
    private const val MAX_FIELD_CHARS = 100
    private const val MAX_BIDS = 6

    fun encode(events: List<RideOfferEvent>): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(FORMAT_VERSION)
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
                    data.writeUTF(event.parseStatus.name)
                    data.writeUTF(event.system.name)
                    writeOptionalDouble(data, event.pickupEtaMinutes)
                    writeOptionalDouble(data, event.pickupDistanceKm)
                    writeOptionalDouble(data, event.tripDurationMinutes)
                    writeOptionalDouble(data, event.tripDistanceKm)
                    writeOptionalDouble(data, event.commissionPercentOnScreen)
                    data.writeBoolean(event.fareIncludesServiceFees)
                    val bids = event.bidOptionsEgp.take(MAX_BIDS)
                    data.writeInt(bids.size)
                    bids.forEach(data::writeDouble)
                }
            }
            bytes.toByteArray()
        }

    fun decode(plain: ByteArray): List<RideOfferEvent> =
        DataInputStream(ByteArrayInputStream(plain)).use { data ->
            val version = data.readInt()
            if (version != FORMAT_VERSION) {
                throw IOException("Ride-offer inbox format version $version is not supported")
            }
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
                    val parseStatus = enumValue<RideOfferParseStatus>(data.readUTF())
                    val system = enumValue<RideProviderSystem>(data.readUTF())
                    val pickupEta = readOptionalDouble(data)
                    val pickupKm = readOptionalDouble(data)
                    val tripDuration = readOptionalDouble(data)
                    val tripKm = readOptionalDouble(data)
                    val commission = readOptionalDouble(data)
                    val inclusive = data.readBoolean()
                    val bidCount = data.readInt()
                    if (bidCount !in 0..MAX_BIDS) {
                        throw IOException("Ride-offer inbox has an invalid bid count")
                    }
                    val bids = buildList(bidCount) { repeat(bidCount) { add(data.readDouble()) } }

                    if (provider.packageName.isNotBlank() && sourcePackage != provider.packageName) {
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
                            pickup = null,
                            destination = null,
                            parseStatus = parseStatus,
                            system = system,
                            pickupEtaMinutes = pickupEta,
                            pickupDistanceKm = pickupKm,
                            tripDurationMinutes = tripDuration,
                            tripDistanceKm = tripKm,
                            commissionPercentOnScreen = commission,
                            fareIncludesServiceFees = inclusive,
                            bidOptionsEgp = bids,
                        ),
                    )
                }
                if (data.available() != 0) throw IOException("Ride-offer inbox contains trailing data")
            }
        }

    private fun writeOptionalDouble(data: DataOutputStream, value: Double?) {
        data.writeBoolean(value != null)
        if (value != null) data.writeDouble(value)
    }

    private fun readOptionalDouble(data: DataInputStream): Double? =
        if (data.readBoolean()) data.readDouble() else null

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
}
