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

    /** Learning/TTS language: "id" or "en". */
    val language: Flow<String> = dataStore.data.map { it[KEY_LANGUAGE] ?: "id" }
    val ttsEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_TTS] ?: true }
    val lastDeviceToken: Flow<String?> = dataStore.data.map { it[KEY_DEVICE_TOKEN] }

    suspend fun setLanguage(lang: String) {
        require(lang == "id" || lang == "en")
        dataStore.edit { it[KEY_LANGUAGE] = lang }
    }

    suspend fun setTtsEnabled(enabled: Boolean) = dataStore.edit { it[KEY_TTS] = enabled }

    suspend fun setLastDeviceToken(token: String?) = dataStore.edit {
        if (token == null) it.remove(KEY_DEVICE_TOKEN) else it[KEY_DEVICE_TOKEN] = token
    }

    private companion object {
        val KEY_LANGUAGE = stringPreferencesKey("language")
        val KEY_TTS = booleanPreferencesKey("tts_enabled")
        val KEY_DEVICE_TOKEN = stringPreferencesKey("device_token")
    }
}
