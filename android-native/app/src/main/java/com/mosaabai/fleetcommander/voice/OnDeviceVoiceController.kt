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

    fun startListening() {
        if (appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            updateState(VoiceState.PERMISSION_DENIED)
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
            updateState(VoiceState.UNSUPPORTED)
            return
        }

        releaseRecognizer()
        val activeRecognizer = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } catch (_: RuntimeException) {
            updateState(VoiceState.UNSUPPORTED)
            return
        }
        recognizer = activeRecognizer
        activeRecognizer.setRecognitionListener(recognitionListener)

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
            releaseRecognizer()
            updateState(VoiceState.ERROR)
        }
    }

    fun speakEgyptianArabic(text: String) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return

        val current = textToSpeech
        if (current != null && ttsReady) {
            speakWithOfflineVoice(current, cleanText)
            return
        }

        pendingSpeech = cleanText
        if (current == null) {
            textToSpeech = TextToSpeech(appContext) { status ->
                val engine = textToSpeech ?: return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    updateState(VoiceState.UNSUPPORTED)
                    pendingSpeech = null
                    return@TextToSpeech
                }
                ttsReady = true
                val queued = pendingSpeech
                pendingSpeech = null
                if (queued != null) speakWithOfflineVoice(engine, queued)
            }
        }
    }

    fun release() {
        releaseRecognizer()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        ttsReady = false
        pendingSpeech = null
    }

    private fun speakWithOfflineVoice(engine: TextToSpeech, text: String) {
        val egyptianOfflineVoice = engine.voices
            ?.filter { voice ->
                voice.locale.language == "ar" &&
                    voice.locale.country.equals("EG", ignoreCase = true) &&
                    !voice.isNetworkConnectionRequired
            }
            ?.sortedBy { it.name }
            ?.firstOrNull()

        if (egyptianOfflineVoice == null) {
            updateState(VoiceState.UNSUPPORTED)
            return
        }

        engine.setVoice(egyptianOfflineVoice)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = updateState(VoiceState.SPEAKING)
            override fun onDone(utteranceId: String?) = updateState(VoiceState.IDLE)
            @Deprecated("Deprecated by Android")
            override fun onError(utteranceId: String?) = updateState(VoiceState.ERROR)
            override fun onError(utteranceId: String?, errorCode: Int) = updateState(VoiceState.ERROR)
        })
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "fleet-commander-reply")
        if (result == TextToSpeech.ERROR) updateState(VoiceState.ERROR)
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = updateState(VoiceState.LISTENING)
        override fun onBeginningOfSpeech() = updateState(VoiceState.LISTENING)
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = updateState(VoiceState.PROCESSING)
        override fun onError(error: Int) {
            releaseRecognizer()
            updateState(
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceState.PERMISSION_DENIED
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> VoiceState.UNSUPPORTED
                    else -> VoiceState.ERROR
                },
            )
        }

        override fun onResults(results: Bundle?) {
            val transcript = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            releaseRecognizer()
            if (transcript.isBlank()) {
                updateState(VoiceState.ERROR)
            } else {
                updateState(VoiceState.PROCESSING)
                onTranscript(transcript)
                updateState(VoiceState.IDLE)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun releaseRecognizer() {
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }

    private fun updateState(state: VoiceState) {
        mainHandler.post { onStateChanged(state) }
    }
}
