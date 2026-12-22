package com.mosaabai.fleetcommander.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalProviderAccessPolicyTest {
    @Test
    fun recordedHumanConsentAllowsExternalProviderBoundary() {
        assertTrue(ExternalProviderAccessPolicy.isApproved)
    }

    @Test
    fun everyConsentConditionMustBePresent() {
        assertFalse(
            ExternalProviderAccessPolicy.isApproved(
                ExternalProviderApproval(
                    processingOutsideEgyptAccepted = false,
                    freeTierTermsAccepted = true,
                    humanDirectorApproved = true,
                ),
            ),
        )
        assertFalse(
            ExternalProviderAccessPolicy.isApproved(
                ExternalProviderApproval(
                    processingOutsideEgyptAccepted = true,
                    freeTierTermsAccepted = false,
                    humanDirectorApproved = true,
                ),
            ),
        )
        assertFalse(
            ExternalProviderAccessPolicy.isApproved(
                ExternalProviderApproval(
                    processingOutsideEgyptAccepted = true,
                    freeTierTermsAccepted = true,
                    humanDirectorApproved = false,
                ),
            ),
        )
    }

    @Test
    fun generationFailsBeforeNetworkWithoutPerKeyFreeTierAttestation() {
        val error = runCatching {
            ProviderApiClient.generateReply(
                provider = LlmProvider.GEMINI,
                apiKey = "unit-test-key",
                modelId = "test-model",
                history = emptyList(),
                userText = "ما أفضل طريقة لحساب صافي الرحلة؟",
            )
        }.exceptionOrNull()

        assertTrue(error is ProviderApiException)
        assertEquals(
            "FREE_TIER_CONFIRMATION_REQUIRED",
            (error as ProviderApiException).providerCode,
        )
    }

    @Test
    fun externalChatHistoryIsRejectedEvenAfterFreeTierAttestation() {
        val error = runCatching {
            ProviderApiClient.generateReply(
                provider = LlmProvider.GEMINI,
                apiKey = "unit-test-key",
                modelId = "test-model",
                history = listOf(LlmChatTurn(fromCaptain = true, text = "private previous message")),
                userText = "سؤال عادي",
                freeTierOnlyAttested = true,
            )
        }.exceptionOrNull()

        assertTrue(error is ProviderApiException)
        assertEquals("EXTERNAL_CHAT_HISTORY_BLOCKED", (error as ProviderApiException).providerCode)
    }

    @Test
    fun likelyPersonalIdentifierIsRejectedBeforeNetwork() {
        val error = runCatching {
            ProviderApiClient.generateReply(
                provider = LlmProvider.GROQ,
                apiKey = "unit-test-key",
                modelId = "test-model",
                history = emptyList(),
                userText = "رقم الهاتف 01012345678",
                freeTierOnlyAttested = true,
            )
        }.exceptionOrNull()

        assertTrue(error is ProviderApiException)
        assertEquals("PROMPT_PRIVACY_BLOCKED_PHONE_NUMBER", (error as ProviderApiException).providerCode)
    }
}
