package id.temantumbuh.app.domain.tts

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

object TtsDecision {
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

    fun notice(a: TtsAvailability): String? = when (a) {
        is TtsAvailability.LanguageUnavailable ->
            if (a.missingData) "Suara untuk bahasa ini belum terpasang. Teks tetap bisa dibaca bersama."
            else "Perangkat belum mendukung suara untuk bahasa ini. Teks tetap bisa dibaca bersama."
        TtsAvailability.EngineUnavailable -> "Suara tidak tersedia di perangkat ini. Mode teks saja."
        else -> null
    }
}
