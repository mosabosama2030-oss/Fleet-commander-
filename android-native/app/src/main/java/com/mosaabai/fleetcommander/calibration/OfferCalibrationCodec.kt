package com.mosaabai.fleetcommander.calibration

import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Byte layout of the calibration sample file.
 *
 * Kept free of Android types so the round trip runs in a plain JVM test, the
 * same way the ride-offer inbox codec does. Version 1 stores the field
 * readings, the corrections and the two verdict lines, and nothing else: the
 * notification text never reaches this file.
 */
object OfferCalibrationCodec {

    const val FORMAT_VERSION = 1
    const val MAX_SAMPLES = 200
    private const val MAX_TEXT_CHARS = 120
    private const val MAX_VERDICT_CHARS = 200
    private const val MAX_BIDS = 6

    fun encode(samples: List<OfferCalibrationSample>): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(FORMAT_VERSION)
                val kept = samples.takeLast(MAX_SAMPLES)
                data.writeInt(kept.size)
                kept.forEach { sample -> writeSample(data, sample) }
            }
            bytes.toByteArray()
        }

    fun decode(plain: ByteArray): List<OfferCalibrationSample> =
        DataInputStream(ByteArrayInputStream(plain)).use { data ->
            val version = data.readInt()
            if (version != FORMAT_VERSION) {
                throw IOException("Offer calibration format version $version is not supported")
            }
            val count = data.readInt()
            if (count < 0 || count > MAX_SAMPLES) {
                throw IOException("Offer calibration file declares $count samples")
            }
            buildList(count) {
                repeat(count) { add(readSample(data)) }
            }
        }

    private fun writeSample(data: DataOutputStream, sample: OfferCalibrationSample) {
        data.writeUTF(sample.sampleId)
        data.writeUTF(sample.offerId)
        data.writeUTF(sample.providerName)
        data.writeUTF(sample.systemBefore.name)
        data.writeUTF(sample.systemAfter.name)
        data.writeLong(sample.offerReceivedAtEpochMillis)
        data.writeLong(sample.savedAtEpochMillis)

        data.writeUTF(sample.snapshot.parseStatus.name)
        data.writeInt(sample.snapshot.readings.size)
        sample.snapshot.readings.forEach { reading ->
            data.writeUTF(reading.field.name)
            data.writeUTF(reading.valueText.take(MAX_TEXT_CHARS))
            data.writeBoolean(reading.isPresent)
        }

        data.writeInt(sample.corrections.size)
        sample.corrections.forEach { correction ->
            data.writeUTF(correction.field.name)
            data.writeUTF(correction.typedText.take(MAX_TEXT_CHARS))
        }

        val corrected = sample.correctedValues.filterKeys { field -> field.kind != OfferFieldKind.SYSTEM }
        data.writeInt(corrected.size)
        corrected.forEach { (field, value) ->
            data.writeUTF(field.name)
            data.writeUTF(value.take(MAX_TEXT_CHARS))
        }

        data.writeUTF(sample.verdictBeforeArabic.take(MAX_VERDICT_CHARS))
        data.writeUTF(sample.verdictAfterArabic.take(MAX_VERDICT_CHARS))
    }

    private fun readSample(data: DataInputStream): OfferCalibrationSample {
        val sampleId = data.readUTF()
        val offerId = data.readUTF()
        val providerName = data.readUTF()
        val systemBefore = readSystem(data.readUTF())
        val systemAfter = readSystem(data.readUTF())
        val offerReceivedAt = data.readLong()
        val savedAt = data.readLong()

        val parseStatus = readParseStatus(data.readUTF())
        val readingCount = readBoundedCount(data, OfferField.entries.size)
        val readings = buildList(readingCount) {
            repeat(readingCount) {
                val field = readField(data.readUTF())
                val valueText = data.readUTF()
                val isPresent = data.readBoolean()
                if (field != null) add(OfferFieldReading(field, valueText, isPresent))
            }
        }

        val correctionCount = readBoundedCount(data, OfferField.entries.size)
        val corrections = buildList(correctionCount) {
            repeat(correctionCount) {
                val field = readField(data.readUTF())
                val typedText = data.readUTF()
                if (field != null) add(OfferFieldCorrection(field, typedText))
            }
        }

        val correctedCount = readBoundedCount(data, OfferField.entries.size)
        val corrected = LinkedHashMap<OfferField, String>()
        repeat(correctedCount) {
            val field = readField(data.readUTF())
            val value = data.readUTF()
            if (field != null) corrected[field] = value
        }

        val verdictBefore = data.readUTF()
        val verdictAfter = data.readUTF()

        return OfferCalibrationSample(
            sampleId = sampleId,
            offerId = offerId,
            providerName = providerName,
            systemBefore = systemBefore,
            systemAfter = systemAfter,
            offerReceivedAtEpochMillis = offerReceivedAt,
            savedAtEpochMillis = savedAt,
            snapshot = OfferReadSnapshot(
                offerId = offerId,
                offerReceivedAtEpochMillis = offerReceivedAt,
                parseStatus = parseStatus,
                system = systemAfter,
                readings = readings,
            ),
            corrections = corrections,
            correctedValues = corrected,
            verdictBeforeArabic = verdictBefore,
            verdictAfterArabic = verdictAfter,
        )
    }

    private fun readBoundedCount(data: DataInputStream, maximum: Int): Int {
        val count = data.readInt()
        if (count < 0 || count > maximum) {
            throw IOException("Offer calibration file declares $count entries where $maximum are allowed")
        }
        return count
    }

    private fun readSystem(name: String): RideProviderSystem =
        RideProviderSystem.entries.firstOrNull { it.name == name } ?: RideProviderSystem.UNKNOWN

    private fun readParseStatus(name: String): RideOfferParseStatus =
        RideOfferParseStatus.entries.firstOrNull { it.name == name } ?: RideOfferParseStatus.DETECTED_PARTIAL

    private fun readField(name: String): OfferField? = OfferField.entries.firstOrNull { it.name == name }

    internal fun maxBids(): Int = MAX_BIDS
}
