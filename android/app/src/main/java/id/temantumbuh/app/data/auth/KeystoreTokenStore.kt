package id.temantumbuh.app.data.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import id.temantumbuh.app.data.api.AppJson
import id.temantumbuh.app.domain.model.Tokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Persists tokens in DataStore as AES-256/GCM ciphertext. The key lives in the Android Keystore
 * (non-exportable). If the key is lost (e.g. device restored from backup) decryption fails and the
 * user is simply logged out. Token values are never logged.
 */
class KeystoreTokenStore(private val dataStore: DataStore<Preferences>) : TokenStore {

    private val state = MutableStateFlow<Tokens?>(null)
    override val tokens: StateFlow<Tokens?> = state

    override suspend fun load() {
        val stored = dataStore.data.first()[KEY_TOKENS] ?: return
        val decoded = runCatching { AppJson.decodeFromString(Tokens.serializer(), decrypt(stored)) }
        decoded.onSuccess { state.value = it }
            .onFailure {
                Log.w(TAG, "Stored tokens unreadable; clearing session (${it.javaClass.simpleName})")
                clear()
            }
    }

    override suspend fun save(tokens: Tokens) {
        state.value = tokens
        val cipherText = encrypt(AppJson.encodeToString(Tokens.serializer(), tokens))
        dataStore.edit { it[KEY_TOKENS] = cipherText }
    }

    override suspend fun clear() {
        state.value = null
        dataStore.edit { it.remove(KEY_TOKENS) }
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return b64(cipher.iv) + ":" + b64(ct)
    }

    private fun decrypt(stored: String): String {
        val (iv, ct) = stored.split(":", limit = 2).let { Base64.decode(it[0], B64) to Base64.decode(it[1], B64) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, B64)

    private companion object {
        const val TAG = "TokenStore"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "temantumbuh_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val B64 = Base64.NO_WRAP
        val KEY_TOKENS = stringPreferencesKey("tokens_enc")
    }
}
