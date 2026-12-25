package com.mosaabai.fleetcommander.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderKeyDiscoveryPolicyTest {
    @Test
    fun blankKeysAreNeverSavedOrDiscovered() {
        assertEquals(
            ProviderKeyDiscoveryPolicy.Decision.INVALID_KEY,
            ProviderKeyDiscoveryPolicy.decide("", externalAccessApproved = true),
        )
        assertEquals(
            ProviderKeyDiscoveryPolicy.Decision.INVALID_KEY,
            ProviderKeyDiscoveryPolicy.decide("   ", externalAccessApproved = false),
        )
    }

    @Test
    fun closedExternalGateAllowsOnlyLocalEncryptedSave() {
        assertEquals(
            ProviderKeyDiscoveryPolicy.Decision.SAVE_LOCALLY_ONLY,
            ProviderKeyDiscoveryPolicy.decide("valid-test-key", externalAccessApproved = false),
        )
    }

    @Test
    fun approvedExternalGateSchedulesCatalogDiscoveryAfterSave() {
        assertEquals(
            ProviderKeyDiscoveryPolicy.Decision.SAVE_THEN_DISCOVER,
            ProviderKeyDiscoveryPolicy.decide("valid-test-key", externalAccessApproved = true),
        )
    }

    @Test
    fun surroundingWhitespaceIsRejectedUntilTheUiNormalizesInput() {
        assertEquals(
            ProviderKeyDiscoveryPolicy.Decision.INVALID_KEY,
            ProviderKeyDiscoveryPolicy.decide(" valid-test-key ", externalAccessApproved = true),
        )
    }
}
