package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
