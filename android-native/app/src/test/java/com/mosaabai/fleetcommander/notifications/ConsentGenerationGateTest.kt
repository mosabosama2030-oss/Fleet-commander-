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
    fun failedPreferenceCommitDoesNotRotateGeneration() {
        val gate = ConsentGenerationGate()
        val beforeFailedCommit = gate.current()

        assertNull(gate.rotateAfterSuccessfulCommit(commitSucceeded = false))
        assertEquals(beforeFailedCommit, gate.current())
        assertTrue(gate.isCurrent(beforeFailedCommit))
    }

    @Test
    fun successfulPreferenceCommitRotatesGeneration() {
        val gate = ConsentGenerationGate()
        val beforeCommit = gate.current()

        val afterCommit = gate.rotateAfterSuccessfulCommit(commitSucceeded = true)

        assertNotNull(afterCommit)
        assertNotEquals(beforeCommit, afterCommit)
        assertFalse(gate.isCurrent(beforeCommit))
    }

    @Test
    fun staleGenerationCannotEnterFinalPersistenceCriticalSection() {
        val gate = ConsentGenerationGate()
        val capturedBeforeRevoke = gate.current()
        gate.rotateAfterSuccessfulCommit(commitSucceeded = true)
        gate.rotateAfterSuccessfulCommit(commitSucceeded = true)

        var writes = 0
        val staleResult = gate.runIfCurrent(capturedBeforeRevoke) {
            writes += 1
            "persisted"
        }

        assertNull(staleResult)
        assertEquals(0, writes)

        val currentResult = gate.runIfCurrent(gate.current()) {
            writes += 1
            "persisted"
        }

        assertNotNull(currentResult)
        assertEquals(1, writes)
    }
}
