package com.mosaabai.fleetcommander.operations

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

/** One saved shift close. Money is piasters. The difference is derived, never stored. */
data class ShiftCloseRecord(
    val savedAtEpochMillis: Long,
    val startOdometerKm: Long,
    val endOdometerKm: Long,
    val openingPiasters: Long,
    val cashCollectedPiasters: Long,
    val cashSpentPiasters: Long,
    val countedPiasters: Long,
)

/** Pure rules and codec for the shift close log; encryption lives in ShiftCloseStore. */
object ShiftCloseLog {
    const val MAX_RECORDS = 500
    private const val VERSION = 1

    fun append(records: List<ShiftCloseRecord>, record: ShiftCloseRecord): List<ShiftCloseRecord> {
        validate(record)
        return (records + record).takeLast(MAX_RECORDS)
    }

    private fun validate(r: ShiftCloseRecord) {
        require(
            listOf(
                r.savedAtEpochMillis, r.startOdometerKm, r.openingPiasters,
                r.cashCollectedPiasters, r.cashSpentPiasters, r.countedPiasters,
            ).all { it >= 0 },
        ) { "Values cannot be negative" }
        require(r.endOdometerKm >= r.startOdometerKm) { "End odometer is below start" }
    }

    fun encode(records: List<ShiftCloseRecord>): ByteArray {
        require(records.size <= MAX_RECORDS) { "Too many records" }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(VERSION)
            out.writeInt(records.size)
            records.forEach { r ->
                validate(r)
                listOf(
                    r.savedAtEpochMillis, r.startOdometerKm, r.endOdometerKm, r.openingPiasters,
                    r.cashCollectedPiasters, r.cashSpentPiasters, r.countedPiasters,
                ).forEach(out::writeLong)
            }
        }
        return bytes.toByteArray()
    }

    fun decode(plain: ByteArray): List<ShiftCloseRecord> = try {
        DataInputStream(ByteArrayInputStream(plain)).use { data ->
            if (data.readInt() != VERSION) throw IOException("Unsupported shift close log version")
            val count = data.readInt()
            if (count !in 0..MAX_RECORDS) throw IOException("Invalid shift close record count")
            val records = List(count) {
                ShiftCloseRecord(
                    data.readLong(), data.readLong(), data.readLong(), data.readLong(),
                    data.readLong(), data.readLong(), data.readLong(),
                ).also(::validate)
            }
            if (data.read() != -1) throw IOException("Trailing data in shift close log")
            records
        }
    } catch (error: EOFException) {
        throw IOException("Truncated shift close log", error)
    } catch (error: IllegalArgumentException) {
        throw IOException("Invalid shift close record", error)
    }
}
