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
    const val LANDING = "landing"
    const val LOGIN = "login"
    const val REGISTER = "register"
    /**
     * Email verification (TT-034); reachable only with an email. `resend` requests a new code once on open (after a
     * login); `sent=false` (the registration could not send the code) allows a resend at once.
     */
    const val VERIFY_EMAIL = "verify-email?email={email}&resend={resend}&sent={sent}"
    /** In-app Terms & Privacy viewer (TT-034); `tab` 0 = Syarat & Ketentuan, 1 = Kebijakan Privasi. */
    const val LEGAL = "legal?tab={tab}"
    const val HOME = "home"
    const val LEARN = "learn"
    const val MARKETPLACE = "marketplace"
    const val CONSULT = "consult"
    const val ACCOUNT = "account"

    /** Learning detail (A-03); `item` (optional) opens a given content key, e.g. from the Belajar path. */
    const val LEARNING = "learning/{category}?item={item}"
    const val GESTURE = "simulation/gesture"
    const val OBJECT_CAMERA = "simulation/object"
    const val OBJECT_SIM = "simulation/object/demo"
    /** "Benda Kesayanganku" (TT-035, ADR 0021): list, new, edit and live guess of parent-taught objects. */
    const val MY_OBJECTS = "camera/my-objects"
    const val MY_OBJECT_NEW = "camera/my-objects/new"
    const val MY_OBJECT_EDIT = "camera/my-objects/edit/{id}"
    const val MY_OBJECTS_PLAY = "camera/my-objects/play"
    /** "Gerak & Joget" (TT-036, ADR 0022): pose dance game with the front camera. */
    const val MOTION_GAME = "camera/motion"
    /** "Menggambar Ajaib" (TT-037, ADR 0023): tracing home, one category, one figure. */
    const val TRACING = "drawing"
    const val TRACING_CATEGORY = "drawing/{category}"
    const val TRACING_PLAY = "drawing/play/{figure}"
    const val SUMMARY = "learning/summary/{sessionId}"
    /** Demo mode: summary of a session kept on the device (no server session exists). */
    const val LOCAL_SUMMARY = "learning/local-summary/{category}/{done}/{seen}"
    const val HISTORY = "learning-history"
    /** Full learning history with every filter and sort (TT-030). */
    const val HISTORY_ALL = "learning-history/all"
    /** Learning list (path) of one category, opened from the compact Belajar list (TT-030). */
    const val LEARN_CATEGORY = "learn/{category}"

    const val MATERIAL = "materials/{id}"
    const val MATERIAL_PDF = "materials/pdf?file={file}&title={title}"
    /** TT-042: in-app video / audio player for a file in the private materials cache. */
    const val MATERIAL_MEDIA = "materials/media?file={file}&title={title}&cover={cover}"
    const val LIBRARY = "library"
    const val ORDERS = "orders"
    const val ORDER = "orders/{id}"
    const val CHECKOUT = "checkout/{type}/{id}"
    const val SUBSCRIPTION = "subscription"
    const val TEACHER = "teachers/{id}"
    const val BOOK = "teachers/{teacherId}/book/{serviceId}"
    const val BOOKINGS = "bookings"
    const val BOOKING = "bookings/{id}"
    /** Date/time picker for a new start time of an existing booking (TT-027 S4; demo: simulated reschedule). */
    const val RESCHEDULE = "bookings/{id}/reschedule"
    /**
     * In-app consultation chat of a booking (TT-031, ADR 0019). Only the booking id is in the route; the session
     * id is never part of navigation state. Notifications (`CONSULTATION_SESSION_STARTED`) open the booking detail
     * (`bookings/{id}`), from where the parent starts or joins with an explicit tap.
     */
    const val CONSULTATION_CHAT = "bookings/{id}/chat"
    const val NOTIFICATIONS = "notifications"
    const val PROFILE = "account/profile"
    const val PASSWORD = "account/password"
    const val NOTIF_PREFS = "account/notification-preferences"
    const val HELP = "account/help"
    /** Local child learning profile (TT-027 S5, demo mode, ADR 0007 data rules): new / edit. */
    const val CHILD_NEW = "account/children/new"
    const val CHILD_EDIT = "account/children/{id}/edit"
    /** Premium offer for child profiles (TT-030, ADR 0018 amended); `renew` is accepted but unused since TT-033. */
    const val PREMIUM = "account/premium?renew={renew}"

    fun verifyEmail(email: String, resend: Boolean, sent: Boolean = true) =
        "verify-email?email=${java.net.URLEncoder.encode(email.trim(), "UTF-8").replace("+", "%20")}&resend=$resend&sent=$sent"
    fun legal(tab: Int) = "legal?tab=$tab"
    fun learning(category: String, item: String? = null) =
        if (item.isNullOrBlank()) "learning/$category" else "learning/$category?item=${java.net.URLEncoder.encode(item, "UTF-8").replace("+", "%20")}"
    fun summary(sessionId: String) = "learning/summary/$sessionId"
    fun localSummary(category: String, done: Int, seen: Int) = "learning/local-summary/$category/$done/$seen"
    fun material(id: String) = "materials/$id"
    fun materialPdf(file: String, title: String) =
        "materials/pdf?file=${java.net.URLEncoder.encode(file, "UTF-8").replace("+", "%20")}&title=${java.net.URLEncoder.encode(title, "UTF-8").replace("+", "%20")}"
    fun materialMedia(file: String, title: String, cover: String? = null): String {
        fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        return "materials/media?file=${enc(file)}&title=${enc(title)}&cover=${enc(cover.orEmpty())}"
    }
    fun order(id: String) = "orders/$id"
    fun checkout(type: String, id: String) = "checkout/$type/$id"
    fun teacher(id: String) = "teachers/$id"
    fun book(teacherId: String, serviceId: String) = "teachers/$teacherId/book/$serviceId"
    fun booking(id: String) = "bookings/$id"
    fun reschedule(bookingId: String) = "bookings/$bookingId/reschedule"
    fun consultationChat(bookingId: String) = "bookings/$bookingId/chat"
    fun childEdit(id: String) = "account/children/$id/edit"
    fun myObjectEdit(id: String) = "camera/my-objects/edit/$id"
    fun tracingCategory(category: String) = "drawing/$category"
    fun tracingPlay(figure: String) = "drawing/play/$figure"
    fun premium(renew: Boolean = false) = "account/premium?renew=$renew"
    fun learnCategory(code: String) = "learn/$code"
}
