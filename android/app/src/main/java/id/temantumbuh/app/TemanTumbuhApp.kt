package id.temantumbuh.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp

class TemanTumbuhApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Before any Activity: the first frame uses the stored app language (TT-030 A2).
        container.appLanguage.initBlocking()
        createNotificationChannel()
        initFirebaseDefensively()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            getString(R.string.notification_channel_id),
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Without google-services.json Firebase has no options; the app keeps working without push. */
    private fun initFirebaseDefensively() {
        try {
            if (FirebaseApp.getApps(this).isEmpty() && FirebaseApp.initializeApp(this) == null) {
                Log.i("Push", "Firebase not configured (no google-services.json). Push disabled.")
            }
        } catch (e: IllegalStateException) {
            Log.i("Push", "Firebase unavailable: ${e.message}")
        }
    }
}

val Context.appContainer: AppContainer get() = (applicationContext as TemanTumbuhApp).container
