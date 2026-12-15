# FC-LLM-VOICE-RECONCILE-01 — Neural Orb & On-device Voice

## Current integration
- The Compose assistant orb maps the existing VoiceState and assistant response state to idle, listening, transcribing, thinking, speaking, and error modes.
- Arabic settings expose on-device voice input/output toggles. Disabling input stops an active recognition session; disabling output stops speech.
- The voice controller uses on-device speech recognition and checks that any selected ar-EG text-to-speech voice is offline.
- Conversation sending waits until encrypted storage and provider configuration loading are complete.
- The deterministic local assistant remains active when no approved external LLM configuration is available.

## External provider policy
The Groq/Gemini implementation is currently blocked by the default-closed approval gate in the parent PR. The orb must therefore show the local assistant state, not a live model. The settings dialog and provider panel must not imply that a provider can be selected, tested, or used while the gate remains closed. No conversation text, history, or keys may leave the device in this state.

## Known limits
- Physical-device tests for speech recognition and installed offline Egyptian Arabic TTS: NOT_RUN by CI.
- Availability and quality of the device's installed ar-EG offline voice: UNKNOWN until tested on a target device.
- No provider network tests are permitted while the approval gate is closed.
