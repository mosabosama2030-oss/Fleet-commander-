package com.mosaabai.fleetcommander.core

enum class VoiceState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    PERMISSION_DENIED,
    UNSUPPORTED,
    ERROR,
}

enum class VoiceFailure {
    PERMISSION_DENIED,
    ON_DEVICE_RECOGNIZER_UNAVAILABLE,
    NO_MATCH,
    BUSY,
    NETWORK_OR_SERVICE_FAILURE,
    UNKNOWN,
}

fun voiceStateForFailure(failure: VoiceFailure): VoiceState = when (failure) {
    VoiceFailure.PERMISSION_DENIED -> VoiceState.PERMISSION_DENIED
    VoiceFailure.ON_DEVICE_RECOGNIZER_UNAVAILABLE -> VoiceState.UNSUPPORTED
    VoiceFailure.NO_MATCH,
    VoiceFailure.BUSY,
    VoiceFailure.NETWORK_OR_SERVICE_FAILURE,
    VoiceFailure.UNKNOWN -> VoiceState.ERROR
}
