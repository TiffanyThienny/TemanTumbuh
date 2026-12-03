package id.temantumbuh.app.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import id.temantumbuh.app.R

/** Shown when no installed app can open a link (no browser / handler on the device). */
val NO_APP_FOR_LINK: UiText = UiText.res(R.string.no_app_for_link)

/**
 * Shown when the Midtrans Snap checkout page cannot be opened (no browser / Custom Tabs handler).
 * Says nothing about the order status: that only ever comes from the server.
 */
val NO_APP_FOR_CHECKOUT: UiText = UiText.res(R.string.no_app_for_checkout)

/**
 * Starts [intent] and returns false instead of crashing when no activity can handle it
 * (e.g. no browser installed or disabled). Callers show [NO_APP_FOR_LINK] on false.
 */
fun Context.startActivitySafely(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (e: ActivityNotFoundException) {
    false
} catch (e: SecurityException) {
    false
}
