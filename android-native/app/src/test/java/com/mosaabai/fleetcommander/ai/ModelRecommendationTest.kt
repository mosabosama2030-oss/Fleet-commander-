package com.mosaabai.fleetcommander.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRecommendationTest {
    @Test
    fun groqCatalogSeparatesChatCandidatesFromSpecializedModels() {
        assertEquals(ModelKind.CHAT, ModelRecommendation.groqKind("openai/gpt-oss-20b"))
        assertEquals(ModelKind.SPEECH_TO_TEXT, ModelRecommendation.groqKind("whisper-large-v3"))
        assertEquals(ModelKind.TEXT_TO_SPEECH, ModelRecommendation.groqKind("canopylabs/orpheus-v1"))
        assertEquals(ModelKind.EMBEDDING, ModelRecommendation.groqKind("text-embedding-example"))
        assertEquals(ModelKind.MODERATION, ModelRecommendation.groqKind("llama-guard-3-8b"))
    }

    @Test
    fun inactiveAndNonChatModelsAreNeverRecommended() {
        val inactive = model("inactive", active = false)
        val specialized = model("whisper", kind = ModelKind.SPEECH_TO_TEXT, chat = false)

        assertTrue(ModelRecommendation.rank(listOf(inactive, specialized)).isEmpty())
        assertEquals(Int.MIN_VALUE, ModelRecommendation.score(inactive))
        assertEquals(Int.MIN_VALUE, ModelRecommendation.score(specialized))
    }

    @Test
    fun geminiCatalogMethodsAndModelFamiliesExposeSpecializedCapabilities() {
        assertEquals(
            ModelKind.CHAT,
            ModelRecommendation.geminiKind("gemini-3.8-flash", "Gemini Flash", listOf("generateContent")),
        )
        assertEquals(
            ModelKind.TEXT_TO_SPEECH,
            ModelRecommendation.geminiKind("gemini-3.8-flash-tts", "Gemini TTS", listOf("generateContent")),
        )
        assertEquals(
            ModelKind.EMBEDDING,
            ModelRecommendation.geminiKind("gemini-embedding", "Embedding", listOf("embedContent")),
        )
        assertEquals(
            ModelKind.IMAGE_GENERATION,
            ModelRecommendation.geminiKind("imagen-4", "Imagen", listOf("predict")),
        )
        assertEquals(
            ModelKind.VIDEO_GENERATION,
            ModelRecommendation.geminiKind("veo-3", "Veo", listOf("predictLongRunning")),
        )
        assertEquals(
            ModelKind.SPEECH_TO_TEXT,
            ModelRecommendation.geminiKind("gemini-transcribe", "Transcribe", emptyList()),
        )
    }

    @Test
    fun recommendationPrefersLowLatencyFamilyWithAdequateContextAndOutput() {
        val small = model(
            id = "small-instruct",
            context = 8_192,
            output = 1_024,
        )
        val fleetCandidate = model(
            id = "gemini-flash",
            context = 128_000,
            output = 8_192,
            thinking = true,
        )

        assertTrue(ModelRecommendation.score(fleetCandidate) > ModelRecommendation.score(small))
        assertEquals("gemini-flash", ModelRecommendation.rank(listOf(small, fleetCandidate)).first().id)
    }

    @Test
    fun groqCandidatesAreMarkedAsNeedingEndpointSmokeTest() {
        val candidate = model("llama-3.3-70b-versatile")
        assertTrue(candidate.requiresSmokeTest)
        assertFalse(candidate.kind == ModelKind.SPEECH_TO_TEXT)
    }

    private fun model(
        id: String,
        active: Boolean = true,
        kind: ModelKind = ModelKind.CHAT,
        chat: Boolean = kind == ModelKind.CHAT,
        context: Int? = 32_768,
        output: Int? = 4_096,
        thinking: Boolean? = null,
    ) = ProviderModel(
        provider = LlmProvider.GROQ,
        id = id,
        displayName = id,
        description = null,
        owner = null,
        kind = kind,
        active = active,
        contextWindow = context,
        maxOutputTokens = output,
        thinkingSupported = thinking,
        catalogChatCompatible = chat,
        requiresSmokeTest = true,
    )
}
