package id.temantumbuh.app.domain.navigation

/**
 * Parses Android deep links from notifications (`deep_link` in docs/api/api.md):
 * `orders/{id}`, `bookings/{id}`, `materials/{id}`, `library`, `subscription`, `notifications`.
 * Returns a Navigation Compose route, or null for anything unknown or malformed.
 */
object DeepLinkParser {
    private val idPattern = Regex("^[A-Za-z0-9-]{1,64}$")

    fun parse(raw: String?): String? {
        val link = raw?.trim()?.trim('/')?.takeIf { it.isNotEmpty() } ?: return null
        val parts = link.split('/')
        return when {
            parts.size == 1 && parts[0] == "library" -> Routes.LIBRARY
            parts.size == 1 && parts[0] == "subscription" -> Routes.SUBSCRIPTION
            parts.size == 1 && parts[0] == "notifications" -> Routes.NOTIFICATIONS
            parts.size == 2 && idPattern.matches(parts[1]) -> when (parts[0]) {
                "orders" -> Routes.order(parts[1])
                "bookings" -> Routes.booking(parts[1])
                "materials" -> Routes.material(parts[1])
                else -> null
            }
            else -> null
        }
    }
}

object Routes {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val HOME = "home"
    const val LEARN = "learn"
    const val MARKETPLACE = "marketplace"
    const val CONSULT = "consult"
    const val ACCOUNT = "account"

    const val LEARNING = "learning/{category}"
    const val GESTURE = "simulation/gesture"
    const val OBJECT_SIM = "simulation/object"
    const val SUMMARY = "learning/summary/{sessionId}"
    const val HISTORY = "learning-history"

    const val MATERIAL = "materials/{id}"
    const val LIBRARY = "library"
    const val ORDERS = "orders"
    const val ORDER = "orders/{id}"
    const val CHECKOUT = "checkout/{type}/{id}"
    const val SUBSCRIPTION = "subscription"
    const val TEACHER = "teachers/{id}"
    const val BOOK = "teachers/{teacherId}/book/{serviceId}"
    const val BOOKINGS = "bookings"
    const val BOOKING = "bookings/{id}"
    const val NOTIFICATIONS = "notifications"
    const val PROFILE = "account/profile"
    const val PASSWORD = "account/password"
    const val NOTIF_PREFS = "account/notification-preferences"
    const val HELP = "account/help"

    fun learning(category: String) = "learning/$category"
    fun summary(sessionId: String) = "learning/summary/$sessionId"
    fun material(id: String) = "materials/$id"
    fun order(id: String) = "orders/$id"
    fun checkout(type: String, id: String) = "checkout/$type/$id"
    fun teacher(id: String) = "teachers/$id"
    fun book(teacherId: String, serviceId: String) = "teachers/$teacherId/book/$serviceId"
    fun booking(id: String) = "bookings/$id"
}
