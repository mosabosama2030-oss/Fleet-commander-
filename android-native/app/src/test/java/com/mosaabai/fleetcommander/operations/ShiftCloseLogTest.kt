package com.mosaabai.fleetcommander.operations

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ShiftCloseLogTest {
    private val record = ShiftCloseRecord(1, 100, 180, 10_000, 50_000, 20_000, 39_500)

    @Test fun roundTrip() {
        val records = listOf(record, record.copy(savedAtEpochMillis = 2))
        assertEquals(records, ShiftCloseLog.decode(ShiftCloseLog.encode(records)))
    }

    @Test fun keepsNewestOnly() {
        val full = List(ShiftCloseLog.MAX_RECORDS) { record.copy(savedAtEpochMillis = it.toLong()) }
        val result = ShiftCloseLog.append(full, record.copy(savedAtEpochMillis = 999))
        assertEquals(ShiftCloseLog.MAX_RECORDS, result.size)
        assertEquals(1L, result.first().savedAtEpochMillis)
        assertEquals(999L, result.last().savedAtEpochMillis)
    }

    @Test fun rejectsInvalid() {
        assertThrows(IllegalArgumentException::class.java) {
            ShiftCloseLog.append(emptyList(), record.copy(endOdometerKm = 99))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ShiftCloseLog.append(emptyList(), record.copy(countedPiasters = -1))
        }
    }

    @Test fun rejectsCorruptData() {
        val good = ShiftCloseLog.encode(listOf(record))
        assertThrows(IOException::class.java) { ShiftCloseLog.decode(good.copyOf(good.size - 1)) }
        assertThrows(IOException::class.java) { ShiftCloseLog.decode(good + 0) }
        assertThrows(IOException::class.java) { ShiftCloseLog.decode(ByteArray(0)) }
    }
}
