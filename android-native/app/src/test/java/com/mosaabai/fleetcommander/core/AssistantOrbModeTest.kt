package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantOrbModeTest {
    @Test
    fun idleAndAssistantResponseMapToLocalThinking() {
        assertEquals(AssistantOrbMode.IDLE, assistantOrbModeFor(VoiceState.IDLE))
        assertEquals(AssistantOrbMode.THINKING, assistantOrbModeFor(VoiceState.IDLE, isAssistantResponding = true))
    }

    @Test
    fun listeningAndSpeechTranscriptionHaveDistinctModes() {
        assertEquals(AssistantOrbMode.LISTENING, assistantOrbModeFor(VoiceState.LISTENING))
        assertEquals(AssistantOrbMode.TRANSCRIBING, assistantOrbModeFor(VoiceState.PROCESSING))
    }

    @Test
    fun speechOutputHasItsOwnMode() {
        assertEquals(AssistantOrbMode.SPEAKING, assistantOrbModeFor(VoiceState.SPEAKING))
    }

    @Test
    fun everyUnavailableOrFailedVoiceStateMapsToError() {
        assertEquals(AssistantOrbMode.ERROR, assistantOrbModeFor(VoiceState.PERMISSION_DENIED))
        assertEquals(AssistantOrbMode.ERROR, assistantOrbModeFor(VoiceState.UNSUPPORTED))
        assertEquals(AssistantOrbMode.ERROR, assistantOrbModeFor(VoiceState.ERROR))
        assertEquals(AssistantOrbMode.ERROR, assistantOrbModeFor(VoiceState.ERROR, isAssistantResponding = true))
    }
}
