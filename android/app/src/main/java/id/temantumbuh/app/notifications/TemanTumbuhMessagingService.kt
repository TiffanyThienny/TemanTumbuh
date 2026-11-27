package id.temantumbuh.app.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import id.temantumbuh.app.MainActivity
import id.temantumbuh.app.R
import id.temantumbuh.app.appContainer
import kotlinx.coroutines.launch

/** FCM entry point. Only active when Firebase is configured (google-services.json present). */
class TemanTumbuhMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        val container = applicationContext.appContainer
        if (container.tokenStore.current() == null) return // registered after next login
        container.appScope.launch { container.deviceRegistrar.register(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: message.data["title"] ?: getString(R.string.app_name)
        val body = message.notification?.body ?: message.data["body"].orEmpty()
        val deepLink = message.data[EXTRA_DEEP_LINK]
        show(title, body, deepLink)
    }

    private fun show(title: String, body: String, deepLink: String?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return // in-app notification list still has it

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            deepLink?.let { putExtra(EXTRA_DEEP_LINK, it) }
        }
        val pending = PendingIntent.getActivity(
            this, (deepLink ?: title).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, getString(R.string.notification_channel_id))
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        NotificationManagerCompat.from(this).notify((deepLink ?: title + body).hashCode(), notification)
    }

    companion object { const val EXTRA_DEEP_LINK = "deep_link" }
}
