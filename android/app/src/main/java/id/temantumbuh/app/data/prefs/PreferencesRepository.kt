package id.temantumbuh.app.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Local, non-sensitive preferences (DataStore). */
class PreferencesRepository(private val dataStore: DataStore<Preferences>) {

    /**
     * App language "id" or "en" (TT-030 A2): the UI language (see AppLanguage), and the language of learning
     * content and TTS.
     */
    val language: Flow<String> = dataStore.data.map { it[KEY_LANGUAGE] ?: "id" }
    /** The stored choice, null before the first start that stored one. */
    val storedLanguage: Flow<String?> = dataStore.data.map { it[KEY_LANGUAGE] }
    /** Sound on for learning cards (TT-032 mute button; unused since TT-033 removed it, the key stays). */
    val ttsEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_TTS] ?: true }
    /** Slow speech on learning cards (TT-032 speed button; unused since TT-033 removed it, the key stays). */
    val ttsSlow: Flow<Boolean> = dataStore.data.map { it[KEY_TTS_SLOW] ?: false }
    val lastDeviceToken: Flow<String?> = dataStore.data.map { it[KEY_DEVICE_TOKEN] }
    /** Child profile chosen for learning (server profile id, TT-030); validated against `GET /me/children`. */
    val selectedChildId: Flow<String?> = dataStore.data.map { it[KEY_SELECTED_CHILD] }

    suspend fun setLanguage(lang: String) {
        require(lang == "id" || lang == "en")
        dataStore.edit { it[KEY_LANGUAGE] = lang }
    }

    suspend fun setTtsEnabled(enabled: Boolean) = dataStore.edit { it[KEY_TTS] = enabled }

    suspend fun setTtsSlow(slow: Boolean) = dataStore.edit { it[KEY_TTS_SLOW] = slow }

    suspend fun setLastDeviceToken(token: String?) = dataStore.edit {
        if (token == null) it.remove(KEY_DEVICE_TOKEN) else it[KEY_DEVICE_TOKEN] = token
    }

    suspend fun setSelectedChildId(id: String?) = dataStore.edit {
        if (id == null) it.remove(KEY_SELECTED_CHILD) else it[KEY_SELECTED_CHILD] = id
    }

    private companion object {
        val KEY_LANGUAGE = stringPreferencesKey("language")
        val KEY_TTS = booleanPreferencesKey("tts_enabled")
        val KEY_TTS_SLOW = booleanPreferencesKey("tts_slow")
        val KEY_DEVICE_TOKEN = stringPreferencesKey("device_token")
        val KEY_SELECTED_CHILD = stringPreferencesKey("selected_child_id")
    }
}
