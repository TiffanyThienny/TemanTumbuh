package id.temantumbuh.app.data.push

import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import id.temantumbuh.app.data.api.NotificationApi
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.requireSuccess
import id.temantumbuh.app.data.prefs.PreferencesRepository
import id.temantumbuh.app.domain.model.DeviceRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Source of the FCM token. Returns null when Firebase is not configured (no google-services.json). */
fun interface PushTokenProvider {
    suspend fun token(): String?
}

class FirebasePushTokenProvider(private val context: android.content.Context) : PushTokenProvider {
    override suspend fun token(): String? {
        val configured = try {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        } catch (e: IllegalStateException) {
            false
        }
        if (!configured) {
            Log.i(TAG, "Firebase not configured; push registration skipped")
            return null
        }
        return try {
            suspendCancellableCoroutine { cont ->
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(null) }
            }
        } catch (e: IllegalStateException) {
            null
        }
    }

    private companion object { const val TAG = "Push" }
}

/** Registers the device token with `POST /devices` (only while a session exists). */
class DeviceRegistrar(
    private val api: NotificationApi,
    private val tokenProvider: PushTokenProvider,
    private val prefs: PreferencesRepository,
) {
    suspend fun registerCurrentToken() {
        val token = tokenProvider.token() ?: return
        register(token)
    }

    suspend fun register(token: String) {
        apiCall { api.registerDevice(DeviceRequest(token)).requireSuccess() }
            .onSuccess { prefs.setLastDeviceToken(token) }
            .onFailure { Log.w("Push", "Device registration failed: ${it.message}") }
    }

    suspend fun lastToken(): String? = prefs.lastDeviceToken.first()

    suspend fun forgetToken() = prefs.setLastDeviceToken(null)
}
