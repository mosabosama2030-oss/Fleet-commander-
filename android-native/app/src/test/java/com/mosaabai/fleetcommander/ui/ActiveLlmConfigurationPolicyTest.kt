package com.mosaabai.fleetcommander.ui

import com.mosaabai.fleetcommander.ai.LlmProvider
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ActiveLlmConfigurationPolicyTest {
    private val configuration = ActiveLlmConfiguration(
        provider = LlmProvider.GROQ,
        modelId = "test-model",
        modelName = "Test Model",
        apiKey = "test-key",
        freeTierOnlyAttested = true,
    )

    @Test
    fun closedProviderPolicyAlwaysSelectsLocalAssistant() {
        assertNull(effectiveActiveLlmConfiguration(configuration, externalProviderAccessApproved = false))
    }

    @Test
    fun approvedProviderPolicyPreservesConfiguredModel() {
        assertSame(configuration, effectiveActiveLlmConfiguration(configuration, externalProviderAccessApproved = true))
    }

    @Test
    fun unconfirmedFreeTierModelRemainsLocalEvenWhenExternalConsentIsApproved() {
        val unconfirmed = configuration.copy(freeTierOnlyAttested = false)
        assertNull(effectiveActiveLlmConfiguration(unconfirmed, externalProviderAccessApproved = true))
    }

    @Test
    fun noConfiguredModelRemainsLocalEvenWhenPolicyIsApproved() {
        assertNull(effectiveActiveLlmConfiguration(null, externalProviderAccessApproved = true))
    }
}
