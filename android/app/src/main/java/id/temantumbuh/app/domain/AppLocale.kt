package id.temantumbuh.app.domain

import java.util.Locale

/**
 * The active app language, readable without a Context (date and number formatting, attachBaseContext).
 * "id" (default resources) or "en" (`values-en`). Set by `data/prefs/AppLanguage` (tests may set it).
 */
object AppLocale {
    @Volatile
    var language: String = "id"
        set

    val locale: Locale get() = localeFor(language)

    fun localeFor(lang: String): Locale = if (lang == "en") Locale.ENGLISH else Locale("id", "ID")

    /** "en"/"en-US" -> "en", "id"/"in" (legacy Indonesian code) -> "id", anything else -> null. */
    fun normalize(tag: String?): String? = when (tag?.trim()?.lowercase()?.take(2)) {
        "en" -> "en"
        "id", "in" -> "id"
        else -> null
    }
}
