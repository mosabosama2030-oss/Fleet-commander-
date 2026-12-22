package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsentGenerationGateTest {
    @Test
    fun capturedGenerationRemainsCurrentUntilConsentChanges() {
        val gate = ConsentGenerationGate()

        val captured = gate.current()

        assertTrue(gate.isCurrent(captured))
    }

    @Test
    fun revokeAndRegrantRotateGenerationAndInvalidateQueuedSnapshot() {
        val gate = ConsentGenerationGate()

        // A screen snapshot captures the current consent grant before being queued.
        val capturedBeforeRevoke = gate.current()

        // Successful revoke rotates the grant identity.
        val revokedGeneration = gate.rotate()
        assertNotEquals(capturedBeforeRevoke, revokedGeneration)
        assertFalse(gate.isCurrent(capturedBeforeRevoke))

        // Regrant rotates it again. The old queued snapshot remains invalid.
        val regrantedGeneration = gate.rotate()
        assertNotEquals(revokedGeneration, regrantedGeneration)
        assertNotEquals(capturedBeforeRevoke, regrantedGeneration)
        assertFalse(gate.isCurrent(capturedBeforeRevoke))
        assertTrue(gate.isCurrent(regrantedGeneration))
    }

    @Test
    fun staleGenerationCannotEnterFinalPersistenceCriticalSection() {
        val gate = ConsentGenerationGate()
        val capturedBeforeRevoke = gate.current()
        gate.rotate()
        gate.rotate()

        var writes = 0
        val staleResult = if (gate.isCurrent(capturedBeforeRevoke)) {
            writes += 1
            "persisted"
        } else {
            null
        }

        assertNull(staleResult)
        assertEquals(0, writes)

        val currentResult = if (gate.isCurrent(gate.current())) {
            writes += 1
            "persisted"
        } else {
            null
        }

        assertNotNull(currentResult)
        assertEquals(1, writes)
    }
}
