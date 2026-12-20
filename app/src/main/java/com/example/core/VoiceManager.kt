package com.example.core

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
import java.util.UUID

data class VoiceUiState(
    val isListening: Boolean = false,
    val partialTranscript: String = "",
    val isSpeaking: Boolean = false,
    val isPaused: Boolean = false,
    val activeMessageId: String? = null,
    val speechReady: Boolean = false,
    val errorMessage: String? = null
)

class VoiceManager(private val context: Context) {
    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var currentUtteranceText: String = ""
    private var currentUtteranceId: String? = null
    private var currentSpeechRate: Float = 1.0f

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            val ready = status == TextToSpeech.SUCCESS
            _state.value = _state.value.copy(speechReady = ready)
            if (ready) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _state.value = _state.value.copy(isSpeaking = true, isPaused = false)
                    }

                    override fun onDone(utteranceId: String?) {
                        if (!_state.value.isPaused) {
                            _state.value = _state.value.copy(
                                isSpeaking = false,
                                activeMessageId = null
                            )
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _state.value = _state.value.copy(
                            isSpeaking = false,
                            isPaused = false,
                            activeMessageId = null
                        )
                    }
                })
            }
        }
    }

    fun startListening(
        languageCode: String,
        onFinalResult: (String) -> Unit
    ) {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = _state.value.copy(
                errorMessage = "Speech recognition service is not available on this device."
            )
            return
        }
        stopListening()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _state.value = _state.value.copy(
                        isListening = true,
                        partialTranscript = "",
                        errorMessage = null
                    )
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    _state.value = _state.value.copy(isListening = false)
                }

                override fun onError(error: Int) {
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected. Try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
                        else -> "Voice input error ($error)."
                    }
                    _state.value = _state.value.copy(
                        isListening = false,
                        errorMessage = msg
                    )
                }

                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                    _state.value = _state.value.copy(
                        isListening = false,
                        partialTranscript = ""
                    )
                    if (text.isNotEmpty()) onFinalResult(text)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    _state.value = _state.value.copy(partialTranscript = partial)
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val localeTag = when (languageCode) {
            "hi" -> "hi-IN"
            "hinglish" -> "en-IN"
            "en" -> "en-US"
            else -> Locale.getDefault().toLanguageTag()
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speechRecognizer?.startListening(intent)
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        _state.value = _state.value.copy(isListening = false, partialTranscript = "")
    }

    fun speak(
        messageId: String,
        text: String,
        languageCode: String = "auto",
        speechRate: Float = 1.0f
    ) {
        val engine = tts ?: return
        if (!_state.value.speechReady) {
            _state.value = _state.value.copy(errorMessage = "Text-to-Speech engine is initializing.")
            return
        }
        val cleanText = text
            .replace(Regex("```[\\s\\S]*?```"), " code block omitted. ")
            .replace(Regex("[*_#`>]"), "")
            .trim()
        if (cleanText.isEmpty()) return

        currentUtteranceText = cleanText
        currentUtteranceId = messageId
        currentSpeechRate = speechRate.coerceIn(0.5f, 2.0f)

        val containsDevanagari = cleanText.any { it in '\u0900'..'\u097F' }
        val targetLocale = when {
            languageCode == "hi" || containsDevanagari -> Locale.forLanguageTag("hi-IN")
            languageCode == "hinglish" -> Locale.forLanguageTag("en-IN")
            else -> Locale.US
        }
        engine.language = targetLocale
        engine.setSpeechRate(currentSpeechRate)

        val utteranceId = UUID.randomUUID().toString()
        _state.value = _state.value.copy(
            isSpeaking = true,
            isPaused = false,
            activeMessageId = messageId,
            errorMessage = null
        )
        engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun pauseOrResume() {
        val s = _state.value
        if (s.isSpeaking && !s.isPaused) {
            tts?.stop()
            _state.value = s.copy(isSpeaking = false, isPaused = true)
        } else if (s.isPaused && currentUtteranceText.isNotEmpty() && currentUtteranceId != null) {
            speak(currentUtteranceId!!, currentUtteranceText, "auto", currentSpeechRate)
        }
    }

    fun stopSpeaking() {
        tts?.stop()
        currentUtteranceText = ""
        currentUtteranceId = null
        _state.value = _state.value.copy(
            isSpeaking = false,
            isPaused = false,
            activeMessageId = null
        )
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    fun release() {
        stopListening()
        stopSpeaking()
        tts?.shutdown()
        tts = null
    }
}
