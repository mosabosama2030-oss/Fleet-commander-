package com.mosaabai.fleetcommander.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.mosaabai.fleetcommander.core.VoiceState

/** Uses only Android's on-device recognizer and an installed offline Egyptian Arabic TTS voice. */
class OnDeviceVoiceController(
    context: Context,
    private val onStateChanged: (VoiceState) -> Unit,
    private val onTranscript: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var pendingSpeechSessionId: Int? = null
    private var recognitionGeneration = 0
    private var speechGeneration = 0

    fun startListening() {
        stopSpeaking()
        val sessionId = ++recognitionGeneration
        releaseRecognizer()
        if (appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            updateState(VoiceState.PERMISSION_DENIED)
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
            updateState(VoiceState.UNSUPPORTED)
            return
        }

        val activeRecognizer = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } catch (_: RuntimeException) {
            updateState(VoiceState.UNSUPPORTED)
            return
        }
        recognizer = activeRecognizer
        activeRecognizer.setRecognitionListener(recognitionListener(sessionId))

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        updateState(VoiceState.LISTENING)
        try {
            activeRecognizer.startListening(intent)
        } catch (_: RuntimeException) {
            if (sessionId == recognitionGeneration) recognitionGeneration++
            releaseRecognizer()
            updateState(VoiceState.ERROR)
        }
    }

    fun stopListening() {
        recognitionGeneration++
        releaseRecognizer()
        updateState(VoiceState.IDLE)
    }

    fun speakEgyptianArabic(text: String) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return

        stopListening()
        stopSpeaking()
        val sessionId = ++speechGeneration
        pendingSpeech = cleanText
        pendingSpeechSessionId = sessionId
        val current = textToSpeech
        if (current != null && ttsReady) {
            pendingSpeech = null
            pendingSpeechSessionId = null
            speakWithOfflineVoice(current, cleanText, sessionId)
            return
        }

        if (current == null) {
            textToSpeech = TextToSpeech(appContext) { status ->
                val engine = textToSpeech ?: return@TextToSpeech
                val queuedSessionId = pendingSpeechSessionId
                val queued = pendingSpeech
                if (queuedSessionId == null || queuedSessionId != speechGeneration) return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    pendingSpeech = null
                    pendingSpeechSessionId = null
                    updateSpeechState(queuedSessionId, VoiceState.UNSUPPORTED)
                    return@TextToSpeech
                }
                ttsReady = true
                pendingSpeech = null
                pendingSpeechSessionId = null
                if (queued != null) speakWithOfflineVoice(engine, queued, queuedSessionId)
            }
        }
    }

    fun stopSpeaking() {
        speechGeneration++
        pendingSpeech = null
        pendingSpeechSessionId = null
        textToSpeech?.stop()
        if (recognizer == null) updateState(VoiceState.IDLE)
    }

    fun release() {
        recognitionGeneration++
        speechGeneration++
        releaseRecognizer()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        ttsReady = false
        pendingSpeech = null
        pendingSpeechSessionId = null
    }

    private fun speakWithOfflineVoice(engine: TextToSpeech, text: String, sessionId: Int) {
        if (sessionId != speechGeneration) return

        val egyptianOfflineVoice = engine.voices
            ?.filter { voice ->
                voice.locale.language == "ar" &&
                    voice.locale.country.equals("EG", ignoreCase = true) &&
                    !voice.isNetworkConnectionRequired
            }
            ?.sortedBy { it.name }
            ?.firstOrNull()

        if (egyptianOfflineVoice == null) {
            updateSpeechState(sessionId, VoiceState.UNSUPPORTED)
            return
        }

        val setVoiceResult = try {
            engine.setVoice(egyptianOfflineVoice)
        } catch (_: RuntimeException) {
            TextToSpeech.ERROR
        }
        val activeVoice = try {
            engine.voice
        } catch (_: RuntimeException) {
            null
        }
        if (setVoiceResult != TextToSpeech.SUCCESS ||
            activeVoice == null ||
            activeVoice.name != egyptianOfflineVoice.name ||
            activeVoice.locale.language != "ar" ||
            !activeVoice.locale.country.equals("EG", ignoreCase = true) ||
            activeVoice.isNetworkConnectionRequired
        ) {
            updateSpeechState(sessionId, VoiceState.UNSUPPORTED)
            return
        }

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = updateSpeechState(sessionId, VoiceState.SPEAKING)
            override fun onDone(utteranceId: String?) = updateSpeechState(sessionId, VoiceState.IDLE)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = updateSpeechState(sessionId, VoiceState.IDLE)
            @Deprecated("Deprecated by Android")
            override fun onError(utteranceId: String?) = updateSpeechState(sessionId, VoiceState.ERROR)
            override fun onError(utteranceId: String?, errorCode: Int) = updateSpeechState(sessionId, VoiceState.ERROR)
        })
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "fleet-commander-reply-$sessionId")
        if (result == TextToSpeech.ERROR) updateSpeechState(sessionId, VoiceState.ERROR)
    }

    private fun updateSpeechState(sessionId: Int, state: VoiceState) {
        mainHandler.post {
            if (sessionId == speechGeneration) onStateChanged(state)
        }
    }

    private fun updateRecognitionState(sessionId: Int, state: VoiceState) {
        mainHandler.post {
            if (sessionId == recognitionGeneration) onStateChanged(state)
        }
    }

    private fun updateRecognitionCompletion(completedGeneration: Int, state: VoiceState) {
        mainHandler.post {
            if (completedGeneration == recognitionGeneration) onStateChanged(state)
        }
    }

    private fun releaseRecognizer() {
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }

    private fun recognitionListener(sessionId: Int) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            updateRecognitionState(sessionId, VoiceState.LISTENING)
        }

        override fun onBeginningOfSpeech() {
            updateRecognitionState(sessionId, VoiceState.LISTENING)
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            updateRecognitionState(sessionId, VoiceState.PROCESSING)
        }

        override fun onError(error: Int) {
            if (sessionId != recognitionGeneration) return
            val completedGeneration = ++recognitionGeneration
            releaseRecognizer()
            updateRecognitionCompletion(
                completedGeneration,
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceState.PERMISSION_DENIED
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> VoiceState.UNSUPPORTED
                    else -> VoiceState.ERROR
                },
            )
        }

        override fun onResults(results: Bundle?) {
            if (sessionId != recognitionGeneration) return
            val completedGeneration = ++recognitionGeneration
            val transcript = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            releaseRecognizer()
            mainHandler.post {
                if (completedGeneration != recognitionGeneration) return@post
                if (transcript.isBlank()) {
                    onStateChanged(VoiceState.ERROR)
                } else {
                    onStateChanged(VoiceState.PROCESSING)
                    onTranscript(transcript)
                    onStateChanged(VoiceState.IDLE)
                }
            }
        }

        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun updateState(state: VoiceState) {
        mainHandler.post { onStateChanged(state) }
    }
}
