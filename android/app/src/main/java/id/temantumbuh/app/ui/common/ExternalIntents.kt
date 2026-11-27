package id.temantumbuh.app.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/** Shown when no installed app can open a link (no browser / handler on the device). */
const val NO_APP_FOR_LINK = "Tidak ada aplikasi untuk membuka tautan ini. Pasang atau aktifkan browser, lalu coba lagi."

/**
 * Shown when the Midtrans Snap checkout page cannot be opened (no browser / Custom Tabs handler).
 * Says nothing about the order status: that only ever comes from the server.
 */
const val NO_APP_FOR_CHECKOUT = "Halaman pembayaran tidak bisa dibuka karena tidak ada browser di perangkat ini. Pasang atau aktifkan browser, lalu coba lagi."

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
