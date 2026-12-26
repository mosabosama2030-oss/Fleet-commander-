package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftProtocolsTest {
    private val allFine = VehicleCheck.entries.associateWith { CheckAnswer.FINE }

    private fun close(open: Long? = 10_000, got: Long? = 50_000, spent: Long? = 20_000,
        counted: Long? = 40_000, start: Long? = 100, end: Long? = 180) =
        ShiftCloseProtocol.evaluate(ShiftCashInput(open, got, spent, counted), start, end)

    @Test fun startOk() =
        assertEquals(ProtocolStatus.OK, ShiftStartProtocol.evaluate(allFine, 100, 100).status)

    @Test fun startUnansweredIsIncomplete() {
        val r = ShiftStartProtocol.evaluate(allFine - VehicleCheck.FUEL, 100, null)
        assertEquals(ProtocolStatus.INCOMPLETE, r.status)
        assertEquals(listOf(VehicleCheck.FUEL), r.unanswered)
    }

    @Test fun startMissingOdometerIsIncomplete() =
        assertEquals(ProtocolStatus.INCOMPLETE, ShiftStartProtocol.evaluate(allFine, null, 90).status)

    @Test fun startProblemNeedsAttentionEvenIfUnfinished() {
        val r = ShiftStartProtocol.evaluate(mapOf(VehicleCheck.TIRES to CheckAnswer.PROBLEM), null, null)
        assertEquals(ProtocolStatus.NEEDS_ATTENTION, r.status)
        assertEquals(listOf(VehicleCheck.TIRES), r.problems)
    }

    @Test fun startOdometerBelowPrevious() {
        val r = ShiftStartProtocol.evaluate(allFine, 99, 100)
        assertEquals(ProtocolStatus.NEEDS_ATTENTION, r.status)
        assertTrue(r.odometerBelowPrevious)
    }

    @Test fun closeBalanced() {
        val r = close()
        assertEquals(ProtocolStatus.OK, r.status)
        assertEquals(40_000L, r.expectedCashPiasters)
        assertEquals(0L, r.differencePiasters)
        assertEquals(80L, r.distanceKm)
    }

    @Test fun closeShortageAndSurplus() {
        assertEquals(-500L, close(counted = 39_500).differencePiasters)
        assertEquals(500L, close(counted = 40_500).differencePiasters)
        assertEquals(ProtocolStatus.NEEDS_ATTENTION, close(counted = 39_999).status)
    }

    @Test fun closeMissingCashIsNotZero() {
        listOf(close(open = null), close(got = null), close(spent = null), close(counted = null)).forEach {
            assertEquals(ProtocolStatus.INCOMPLETE, it.status)
            assertNull(it.differencePiasters)
        }
    }

    @Test fun closeOdometer() {
        assertEquals(ProtocolStatus.INCOMPLETE, close(end = null).status)
        val r = close(end = 99)
        assertEquals(ProtocolStatus.NEEDS_ATTENTION, r.status)
        assertNull(r.distanceKm)
        assertEquals(0L, close(end = 100).distanceKm)
    }

    @Test fun closeSpentMoreThanHeld() =
        assertEquals(ProtocolStatus.NEEDS_ATTENTION, close(spent = 70_000, counted = null).status)

    @Test fun negativeRejected() {
        assertThrows(IllegalArgumentException::class.java) { close(counted = -1) }
        assertThrows(IllegalArgumentException::class.java) { ShiftStartProtocol.evaluate(allFine, -1, null) }
    }
}
