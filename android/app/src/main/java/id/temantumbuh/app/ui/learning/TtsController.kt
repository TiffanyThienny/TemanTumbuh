package id.temantumbuh.app.ui.learning

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import id.temantumbuh.app.domain.tts.TtsAvailability
import id.temantumbuh.app.domain.tts.TtsDecision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Wraps android TextToSpeech. Text only, no audio files. Handles init failure and missing voices
 * (UI shows a text-only notice). Call [shutdown] when the owner is destroyed.
 */
class TtsController(context: Context) {
    private val _availability = MutableStateFlow<TtsAvailability>(TtsAvailability.Initializing)
    val availability: StateFlow<TtsAvailability> = _availability

    private var initStatus: Int? = null
    private var language: String = "id"
    private val rate: Float = TtsDecision.SPEECH_RATE
    private var tts: TextToSpeech? = null

    init {
        tts = try {
            TextToSpeech(context.applicationContext) { status ->
                initStatus = status
                applyLanguage()
            }
        } catch (e: Exception) {
            Log.w(TAG, "TTS init failed: ${e.javaClass.simpleName}")
            _availability.value = TtsAvailability.EngineUnavailable
            null
        }
    }

    fun setLanguage(lang: String) {
        language = lang
        applyLanguage()
    }

    private fun applyLanguage() {
        val status = initStatus ?: return
        val engine = tts
        val result = if (status == TextToSpeech.SUCCESS && engine != null) {
            runCatching { engine.setLanguage(localeFor(language)) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        } else null
        engine?.setSpeechRate(rate)
        _availability.value = TtsDecision.decide(status, result ?: if (status == TextToSpeech.SUCCESS) TextToSpeech.LANG_NOT_SUPPORTED else null, language)
    }

    /** Speaks [text] if ready; returns false when the UI should rely on the visible text. */
    fun speak(text: String): Boolean {
        if (!TtsDecision.canSpeak(_availability.value)) return false
        val engine = tts ?: return false
        // The rate is set again right before each utterance: some engines reset it on setLanguage (TT-032).
        engine.setSpeechRate(rate)
        return engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "tt-${text.hashCode()}") == TextToSpeech.SUCCESS
    }

    fun stop() { tts?.stop() }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun localeFor(lang: String): Locale = if (lang == "en") Locale.US else Locale("id", "ID")

    private companion object { const val TAG = "Tts" }
}
