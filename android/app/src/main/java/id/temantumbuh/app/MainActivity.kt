package id.temantumbuh.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import id.temantumbuh.app.notifications.TemanTumbuhMessagingService
import id.temantumbuh.app.ui.AppNavHost
import id.temantumbuh.app.ui.theme.TemanTumbuhTheme

class MainActivity : ComponentActivity() {
    private val pendingDeepLink = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app theme is light-only (Warm Cream). The default enableEdgeToEdge() picks the bar icon
        // colour from the *system* dark-mode setting, which would draw light icons on the cream bars when
        // the device is in dark mode. Force light bars (dark icons) on every API level (26-35). Transparent
        // scrims: the app's own background or bottom bar (both light) shows behind the system bars.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (savedInstanceState == null) readDeepLink(intent)
        setContent {
            TemanTumbuhTheme {
                AppNavHost(appContainer, pendingDeepLink.value) { pendingDeepLink.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readDeepLink(intent)
    }

    private fun readDeepLink(intent: Intent?) {
        intent?.getStringExtra(TemanTumbuhMessagingService.EXTRA_DEEP_LINK)?.let { pendingDeepLink.value = it }
    }
}
