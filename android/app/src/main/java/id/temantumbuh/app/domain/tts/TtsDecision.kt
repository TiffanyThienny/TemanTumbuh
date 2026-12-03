package id.temantumbuh.app.domain.tts

import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/** Result of TTS engine setup that the UI reacts to. */
sealed interface TtsAvailability {
    data object Initializing : TtsAvailability
    data object Ready : TtsAvailability
    /** Engine works but the voice for the language is missing: show text-only notice. */
    data class LanguageUnavailable(val language: String, val missingData: Boolean) : TtsAvailability
    /** No engine / init failed: text-only mode. */
    data object EngineUnavailable : TtsAvailability
}

/** Mirrors android.speech.tts.TextToSpeech constants so the decision is a pure JVM function. */
object TtsCodes {
    const val SUCCESS = 0
    const val ERROR = -1
    const val LANG_MISSING_DATA = -1
    const val LANG_NOT_SUPPORTED = -2
    const val LANG_AVAILABLE = 0
    const val LANG_COUNTRY_AVAILABLE = 1
    const val LANG_COUNTRY_VAR_AVAILABLE = 2
}

/** What the "Putar suara" button shows (TT-032; TT-033 removed the mute state with the mute toggle). */
enum class PlayButtonState {
    /** Speech works: the button plays the current word. */
    READY,
    /** No engine or no voice (yet): the button is disabled; the card text is the fallback. */
    UNAVAILABLE,
}

object TtsDecision {
    /** Speech rate of every utterance (TT-033: the speed toggle was removed; 1.0 is the engine default). */
    const val SPEECH_RATE = 1.0f

    /** Speech is possible only once the engine and the voice are ready. */
    fun canSpeak(availability: TtsAvailability): Boolean = availability == TtsAvailability.Ready

    /** A new card speaks its word by itself (auto-play on card change). */
    fun autoPlay(availability: TtsAvailability): Boolean = canSpeak(availability)

    fun playButton(availability: TtsAvailability): PlayButtonState =
        if (availability == TtsAvailability.Ready) PlayButtonState.READY else PlayButtonState.UNAVAILABLE

    /**
     * @param initStatus value passed to OnInitListener
     * @param setLanguageResult result of setLanguage(), or null if not attempted
     */
    fun decide(initStatus: Int, setLanguageResult: Int?, language: String): TtsAvailability = when {
        initStatus != TtsCodes.SUCCESS -> TtsAvailability.EngineUnavailable
        setLanguageResult == null -> TtsAvailability.Initializing
        setLanguageResult == TtsCodes.LANG_MISSING_DATA -> TtsAvailability.LanguageUnavailable(language, missingData = true)
        setLanguageResult == TtsCodes.LANG_NOT_SUPPORTED -> TtsAvailability.LanguageUnavailable(language, missingData = false)
        setLanguageResult >= TtsCodes.LANG_AVAILABLE -> TtsAvailability.Ready
        else -> TtsAvailability.EngineUnavailable
    }

    fun notice(a: TtsAvailability): UiText? = when (a) {
        is TtsAvailability.LanguageUnavailable ->
            if (a.missingData) UiText.res(R.string.tts_missing_data)
            else UiText.res(R.string.tts_not_supported)
        TtsAvailability.EngineUnavailable -> UiText.res(R.string.tts_engine_unavailable)
        else -> null
    }
}
