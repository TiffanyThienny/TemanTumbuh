package id.temantumbuh.app.data.prefs

import android.content.Context

/**
 * Backend address chosen on the device (human request 2026-12-09): the app talks to a laptop server over
 * Wi-Fi (Windows or Mac, docs/setup/scripts/app-server.*) instead of a USB `adb reverse` tunnel.
 * Empty means the build-time default (`temantumbuh.apiBaseUrl`). Read once per process by AppContainer,
 * so a change applies after the app restarts. Not a secret; plain SharedPreferences.
 */
object ServerAddress {
    private const val FILE = "server_address"
    private const val KEY = "api_base_url"

    fun read(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)?.takeIf { it.isNotBlank() }

    /** Saves a normalized address, or clears it when [url] is null. */
    fun save(context: Context, url: String?) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().apply {
            if (url == null) remove(KEY) else putString(KEY, url)
        }.commit()
    }

    /**
     * Turns user input into `http(s)://host[:port]`, or null when it is not a usable address.
     * "192.168.1.10:8090" becomes "http://192.168.1.10:8090"; a path, query or trailing slash is dropped.
     */
    fun normalize(input: String): String? {
        var s = input.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        if (!s.contains("://")) s = "http://$s"
        val scheme = s.substringBefore("://").lowercase()
        if (scheme != "http" && scheme != "https") return null
        val authority = s.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || authority.contains('@')) return null
        val host = authority.substringBeforeLast(':', authority)
        val port = if (authority.contains(':')) authority.substringAfterLast(':') else null
        if (host.isEmpty() || !host.all { it.isLetterOrDigit() || it == '.' || it == '-' }) return null
        if (port != null && (port.isEmpty() || port.toIntOrNull() == null || port.toInt() !in 1..65535)) return null
        return "$scheme://$authority"
    }
}
