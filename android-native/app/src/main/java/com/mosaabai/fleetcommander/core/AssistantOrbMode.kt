package com.mosaabai.fleetcommander.core

enum class AssistantOrbMode {
    IDLE,
    LISTENING,
    TRANSCRIBING,
    THINKING,
    SPEAKING,
    ERROR,
}

fun assistantOrbModeFor(
    voiceState: VoiceState,
    isAssistantResponding: Boolean = false,
): AssistantOrbMode = when {
    voiceState == VoiceState.PERMISSION_DENIED ||
        voiceState == VoiceState.UNSUPPORTED ||
        voiceState == VoiceState.ERROR -> AssistantOrbMode.ERROR

    voiceState == VoiceState.LISTENING -> AssistantOrbMode.LISTENING
    voiceState == VoiceState.PROCESSING -> AssistantOrbMode.TRANSCRIBING
    voiceState == VoiceState.SPEAKING -> AssistantOrbMode.SPEAKING
    isAssistantResponding -> AssistantOrbMode.THINKING
    else -> AssistantOrbMode.IDLE
}
