package id.temantumbuh.app.data.prefs

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import id.temantumbuh.app.domain.AppLocale
import java.util.Locale

/**
 * One app language for the whole UI, learning content and TTS (TT-030 A2).
 *
 * - The choice is stored in DataStore ([PreferencesRepository.language]), the single source of truth.
 * - API 33+: applied as the per-app locale through the platform [LocaleManager] (the system recreates the
 *   activities; `res/xml/locales_config.xml` lists the languages in system settings).
 * - API 26-32: MainActivity wraps its base context with [AppLocale.locale] and recreates itself when
 *   [current] changes.
 */
class AppLanguage(
    private val context: Context,
    private val prefs: PreferencesRepository,
    private val scope: CoroutineScope,
) {
    private val _current = MutableStateFlow(AppLocale.language)
    val current: StateFlow<String> = _current

    /** Application.onCreate, before any Activity exists: the first frame already uses the stored language. */
    fun initBlocking() {
        val stored = AppLocale.normalize(runBlocking { prefs.storedLanguage.first() })
        val system = systemAppLanguage()
        val lang = when {
            // Only differs when the parent changed it in the system app-language settings (API 33+).
            system != null -> system
            stored != null -> stored
            AppLocale.normalize(Locale.getDefault().language) == "en" -> "en"
            else -> "id"
        }
        AppLocale.language = lang
        _current.value = lang
        if (stored != lang) runBlocking { prefs.setLanguage(lang) }
        applyPlatform(lang)
    }

    /** Changes the app language at once and stores it. Ignores anything other than "id"/"en". */
    suspend fun set(lang: String?) {
        val l = AppLocale.normalize(lang) ?: return
        prefs.setLanguage(l)
        if (l == AppLocale.language && l == _current.value) return
        AppLocale.language = l
        withContext(Dispatchers.Main) {
            applyPlatform(l)
            _current.value = l
        }
    }

    /** API 33+: adopts a language changed in system settings while the app was running. */
    fun syncFromSystem() {
        val system = systemAppLanguage() ?: return
        if (system == AppLocale.language) return
        AppLocale.language = system
        _current.value = system
        scope.launch { prefs.setLanguage(system) }
    }

    private fun systemAppLanguage(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales ?: return null
        return if (locales.isEmpty) null else AppLocale.normalize(locales[0].language)
    }

    private fun applyPlatform(lang: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        val wanted = LocaleList.forLanguageTags(lang)
        if (manager.applicationLocales != wanted) manager.applicationLocales = wanted
    }

    companion object {
        /** API 26-32: a base context whose resources use [AppLocale.locale]; unchanged on API 33+. */
        fun wrap(base: Context): Context {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
            val locale = AppLocale.locale
            val config = Configuration(base.resources.configuration)
            config.setLocale(locale)
            config.setLocales(LocaleList(locale))
            return base.createConfigurationContext(config)
        }
    }
}
