package com.example.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class DictationUiState(
    val listening: Boolean = false,
    val liveTranscript: String = "",
    val amplitude: Float = 0f,
    val statusError: String? = null
)

class DictationEngine(
    private val appContext: Context,
    private val onCommitTranscript: (String) -> Unit
) {
    private val _state = MutableStateFlow(DictationUiState())
    val state: StateFlow<DictationUiState> = _state.asStateFlow()

    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening() {
        if (!isAvailable()) {
            _state.value = DictationUiState(
                statusError = "Speech recognition is not available on this device."
            )
            return
        }
        stopListening()

        val instance = SpeechRecognizer.createSpeechRecognizer(appContext)
        instance.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = DictationUiState(listening = true)
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _state.value = _state.value.copy(amplitude = normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _state.value = _state.value.copy(amplitude = 0f)
            }

            override fun onError(errorCode: Int) {
                val message = when (errorCode) {
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Network issue during dictation."
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                    else -> "Could not capture speech. Please try again."
                }
                _state.value = DictationUiState(listening = false, statusError = message)
                releaseRecognizer()
            }

            override fun onResults(results: Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                _state.value = DictationUiState(listening = false)
                if (spoken.isNotEmpty()) {
                    onCommitTranscript(spoken)
                }
                releaseRecognizer()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _state.value = _state.value.copy(liveTranscript = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        recognizer = instance
        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        _state.value = DictationUiState(listening = true)
        instance.startListening(speechIntent)
    }

    fun stopListening() {
        val pending = _state.value.liveTranscript.trim()
        recognizer?.stopListening()
        releaseRecognizer()
        _state.value = DictationUiState(listening = false)
        if (pending.isNotEmpty()) {
            onCommitTranscript(pending)
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(statusError = null)
    }

    fun release() {
        releaseRecognizer()
    }

    private fun releaseRecognizer() {
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }
}

class ReadAloudEngine(context: Context) {
    private val _activeMessageId = MutableStateFlow<String?>(null)
    val activeMessageId: StateFlow<String?> = _activeMessageId.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _activeMessageId.value = utteranceId
                    }

                    override fun onDone(utteranceId: String?) {
                        if (_activeMessageId.value == utteranceId) {
                            _activeMessageId.value = null
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (_activeMessageId.value == utteranceId) {
                            _activeMessageId.value = null
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (_activeMessageId.value == utteranceId) {
                            _activeMessageId.value = null
                        }
                    }
                })
                ready = true
            }
        }
    }

    fun toggleSpeak(messageId: String, rawText: String) {
        if (_activeMessageId.value == messageId) {
            stop()
            return
        }
        speak(messageId, rawText)
    }

    fun speak(messageId: String, rawText: String) {
        if (!ready) return
        val clean = sanitizeForSpeech(rawText)
        if (clean.isEmpty()) return
        _activeMessageId.value = messageId
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, messageId)
    }

    fun stop() {
        tts?.stop()
        _activeMessageId.value = null
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
        _activeMessageId.value = null
    }

    private fun sanitizeForSpeech(markdown: String): String {
        return markdown
            .replace(Regex("```[a-zA-Z0-9]*\\n?"), " code block: ")
            .replace("```", " ")
            .replace(Regex("[*#_`~>]"), "")
            .replace(Regex("\\[(.*?)]\\((.*?)\\)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(3800)
    }
}
