package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceStateTest {
    @Test
    fun permissionFailureHasDedicatedState() {
        assertEquals(VoiceState.PERMISSION_DENIED, voiceStateForFailure(VoiceFailure.PERMISSION_DENIED))
    }

    @Test
    fun missingOnDeviceSpeechIsUnsupportedRatherThanCloudFallback() {
        assertEquals(VoiceState.UNSUPPORTED, voiceStateForFailure(VoiceFailure.ON_DEVICE_RECOGNIZER_UNAVAILABLE))
    }

    @Test
    fun transientRecognizerFailuresRemainVisible() {
        assertEquals(VoiceState.ERROR, voiceStateForFailure(VoiceFailure.NO_MATCH))
        assertEquals(VoiceState.ERROR, voiceStateForFailure(VoiceFailure.BUSY))
        assertEquals(VoiceState.ERROR, voiceStateForFailure(VoiceFailure.NETWORK_OR_SERVICE_FAILURE))
    }
}
