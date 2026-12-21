package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AccessibilityScreenConsentTest {
    @Test
    fun acceptsOnlyTheCurrentDisclosureVersion() {
        assertTrue(
            AccessibilityScreenConsent.isAcceptedVersion(
                AccessibilityScreenConsent.CURRENT_DISCLOSURE_VERSION,
            ),
        )
        assertFalse(AccessibilityScreenConsent.isAcceptedVersion(0))
        assertFalse(
            AccessibilityScreenConsent.isAcceptedVersion(
                AccessibilityScreenConsent.CURRENT_DISCLOSURE_VERSION + 1,
            ),
        )
    }

    @Test
    fun consentCriticalSectionSerializesRevokeWithInFlightReadOrWrite() {
        val operationEntered = CountDownLatch(1)
        val allowOperationToFinish = CountDownLatch(1)
        val revokeAttempted = CountDownLatch(1)
        val revokeCompleted = CountDownLatch(1)

        val inFlightOperation = Thread {
            AccessibilityScreenConsent.withConsentLock {
                operationEntered.countDown()
                allowOperationToFinish.await(2, TimeUnit.SECONDS)
            }
        }
        inFlightOperation.start()
        assertTrue(operationEntered.await(2, TimeUnit.SECONDS))

        val revokeOperation = Thread {
            revokeAttempted.countDown()
            AccessibilityScreenConsent.withConsentLock {
                revokeCompleted.countDown()
            }
        }
        revokeOperation.start()
        assertTrue(revokeAttempted.await(2, TimeUnit.SECONDS))
        assertFalse(revokeCompleted.await(100, TimeUnit.MILLISECONDS))

        allowOperationToFinish.countDown()
        assertTrue(revokeCompleted.await(2, TimeUnit.SECONDS))
        inFlightOperation.join(2_000)
        revokeOperation.join(2_000)
        assertFalse(inFlightOperation.isAlive)
        assertFalse(revokeOperation.isAlive)
    }
}
