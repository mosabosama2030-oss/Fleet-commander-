package com.mosaabai.fleetcommander.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalProviderAccessPolicyTest {
    @Test
    fun externalAccessIsClosedByDefaultUntilEveryApprovalIsVerified() {
        assertFalse(ExternalProviderAccessPolicy.isApproved)
        assertFalse(
            ExternalProviderAccessPolicy.isApproved(
                ExternalProviderApproval(
                    processingLocationInsideEgyptVerified = true,
                    guaranteedFreeUsageVerified = true,
                    humanDirectorApproved = false,
                ),
            ),
        )
        assertFalse(
            ExternalProviderAccessPolicy.isApproved(
                ExternalProviderApproval(
                    processingLocationInsideEgyptVerified = true,
                    guaranteedFreeUsageVerified = false,
                    humanDirectorApproved = true,
                ),
            ),
        )
        assertTrue(
            ExternalProviderAccessPolicy.isApproved(
                ExternalProviderApproval(
                    processingLocationInsideEgyptVerified = true,
                    guaranteedFreeUsageVerified = true,
                    humanDirectorApproved = true,
                ),
            ),
        )
    }

    @Test
    fun modelCatalogRequestFailsBeforeNetworkWhenApprovalIsMissing() {
        val error = runCatching {
            ProviderApiClient.listModels(LlmProvider.GROQ, "unit-test-key")
        }.exceptionOrNull()

        assertTrue(error is ProviderApiException)
        assertEquals(
            "EXTERNAL_PROVIDER_ACCESS_BLOCKED",
            (error as ProviderApiException).providerCode,
        )
    }

    @Test
    fun chatRequestFailsBeforeSerializingOrSendingConversationWhenApprovalIsMissing() {
        val error = runCatching {
            ProviderApiClient.generateReply(
                provider = LlmProvider.GEMINI,
                apiKey = "unit-test-key",
                modelId = "test-model",
                history = listOf(LlmChatTurn(fromCaptain = true, text = "private previous message")),
                userText = "private current message",
            )
        }.exceptionOrNull()

        assertTrue(error is ProviderApiException)
        assertEquals(
            "EXTERNAL_PROVIDER_ACCESS_BLOCKED",
            (error as ProviderApiException).providerCode,
        )
    }
}
