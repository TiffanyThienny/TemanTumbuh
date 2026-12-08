package id.temantumbuh.app.data.demo

import id.temantumbuh.app.data.api.AppError
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.Locale
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/** Pure rules of the demo layer (unit-tested on the JVM). */

/**
 * Write-guard allow-list (ADR 0017, amended by TT-029). GET passes; the only allowed writes are `POST` on
 * the API host to exactly:
 * - `<apiRoot>auth/login`, `auth/refresh`, `auth/logout`, and the email verification of TT-034
 *   (`auth/verify-email`, `auth/verify-email/resend`), which are auth calls too;
 * - the Midtrans Sandbox payment flow (TT-029): `orders`, `orders/{id}/refresh-status`,
 *   `orders/{id}/cancel` and `bookings` (a new consultation booking, which is then paid through `orders`);
 * - `me/ai-trial` (TT-040, ADR 0024): the one free 3-day trial of the AI features is decided by the backend;
 * - `notifications/{id}/read` and `notifications/read-all` (TT-040): the read state is the user's own, so the
 *   unread count on the bell can go down.
 *
 * Every other method, path, host or port is refused. Payment state is decided only by the backend.
 */
object DemoWriteGuardPolicy {
    val ALLOWED_WRITE_PATHS = listOf(
        "auth/login", "auth/refresh", "auth/logout",
        "auth/verify-email", "auth/verify-email/resend",
        "me/ai-trial",
    )

    /** Payment writes (TT-029), matched against the whole path after the API root. */
    val PAYMENT_WRITE_PATTERNS = listOf(
        Regex("^orders$"),
        Regex("^orders/[A-Za-z0-9-]{1,64}/refresh-status$"),
        Regex("^orders/[A-Za-z0-9-]{1,64}/cancel$"),
        Regex("^bookings$"),
        Regex("^notifications/[A-Za-z0-9-]{1,64}/read$"),
        Regex("^notifications/read-all$"),
    )
    const val HTTP_STATUS = 403
    const val ERROR_CODE = "DEMO_READ_ONLY"
    const val ERROR_MESSAGE = "Mode Demo: perubahan hanya disimpan di perangkat."
    const val ERROR_BODY =
        """{"error":{"code":"$ERROR_CODE","message":"$ERROR_MESSAGE","details":null}}"""

    /**
     * [apiRoot] is the API root including the version prefix, e.g. `http://10.0.2.2:8080/api/v1/`.
     * An allowed write must match its scheme, host and port, and its encoded path must be exactly the root
     * path followed by one of [ALLOWED_WRITE_PATHS] (no suffix matching, no trailing segments).
     */
    fun isAllowed(method: String, requestUrl: HttpUrl, apiRoot: HttpUrl): Boolean {
        if (method.uppercase(Locale.ROOT) == "GET") return true
        if (method != "POST") return false
        if (requestUrl.scheme != apiRoot.scheme || requestUrl.host != apiRoot.host || requestUrl.port != apiRoot.port) {
            return false
        }
        val rootPath = apiRoot.encodedPath.trimEnd('/') + "/"
        if (ALLOWED_WRITE_PATHS.any { requestUrl.encodedPath == rootPath + it }) return true
        if (!requestUrl.encodedPath.startsWith(rootPath)) return false
        val rest = requestUrl.encodedPath.removePrefix(rootPath)
        return PAYMENT_WRITE_PATTERNS.any { it.matches(rest) }
    }

    /** Local synthetic response in the standard error envelope; built without contacting the network. */
    fun refusal(request: Request): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(HTTP_STATUS)
        .message("Demo read-only")
        .body(ERROR_BODY.toResponseBody("application/json; charset=utf-8".toMediaType()))
        .build()
}

/** Simulated order codes: `SIM-YYYYMMDD-NNNN`. */
object SimOrderCodes {
    const val PREFIX = "SIM-"

    fun format(date: LocalDate, sequence: Int): String =
        String.format(Locale.ROOT, "%s%04d%02d%02d-%04d", PREFIX, date.year, date.monthValue, date.dayOfMonth, sequence)

    /** Next code for [date], given the codes that already exist. */
    fun next(date: LocalDate, existing: Collection<String>): String {
        val dayPrefix = format(date, 0).dropLast(4)
        val max = existing.filter { it.startsWith(dayPrefix) }
            .mapNotNull { it.removePrefix(dayPrefix).toIntOrNull() }
            .maxOrNull() ?: 0
        return format(date, max + 1)
    }

    fun isSimulated(code: String?): Boolean = code?.startsWith(PREFIX) == true
}

/** Child profile rules (ADR 0007 / CLAUDE.md). */
object ChildProfileRules {
    const val MAX_NEW_AGE = 7
    const val NOTICE_AGE = 8
    // Same limits as the server contract (docs/api/api.md "Fields and rules"; review M-3): nickname 1-40, each need 1-60.
    const val NICKNAME_MAX = 40
    const val NEEDS_MAX = 10
    const val NEED_MAX_LENGTH = 60

    fun estimatedAge(birthYear: Int, currentYear: Int): Int = currentYear - birthYear

    /** A new profile (or a changed birth year) is allowed for estimated ages 0..7. */
    fun ageAllowedForNew(birthYear: Int, currentYear: Int): Boolean =
        estimatedAge(birthYear, currentYear) in 0..MAX_NEW_AGE

    /** An existing profile at 8 or older is kept with a notice. */
    fun needsAgeNotice(birthYear: Int, currentYear: Int): Boolean =
        estimatedAge(birthYear, currentYear) >= NOTICE_AGE

    fun normalizeNeeds(needs: List<String>): List<String> =
        needs.map { it.replace('\n', ' ').replace('\r', ' ').trim() }.filter { it.isNotEmpty() }.distinct()

    /**
     * Field errors (field -> message), empty when valid. [previousBirthYear] is the stored birth year when
     * updating; an unchanged birth year is accepted even when the child is now 8 or older.
     */
    fun validate(
        nickname: String,
        birthYear: Int,
        learningNeeds: List<String>,
        currentYear: Int,
        previousBirthYear: Int? = null,
    ): Map<String, UiText> {
        val errors = linkedMapOf<String, UiText>()
        val name = nickname.trim()
        if (name.isEmpty()) errors["nickname"] = UiText.res(R.string.child_error_nickname_required)
        else if (name.length > NICKNAME_MAX) errors["nickname"] = UiText.res(R.string.child_error_nickname_max, NICKNAME_MAX)
        val birthYearChanged = previousBirthYear == null || previousBirthYear != birthYear
        if (birthYearChanged) {
            val age = estimatedAge(birthYear, currentYear)
            if (age < 0) errors["birth_year"] = UiText.res(R.string.child_error_birth_year_future)
            else if (age > MAX_NEW_AGE) errors["birth_year"] = UiText.res(R.string.child_error_age_range)
        }
        val needs = normalizeNeeds(learningNeeds)
        if (needs.size > NEEDS_MAX) errors["learning_needs"] = UiText.res(R.string.child_error_needs_max, NEEDS_MAX)
        else if (needs.any { it.length > NEED_MAX_LENGTH }) {
            errors["learning_needs"] = UiText.res(R.string.child_error_need_length, NEED_MAX_LENGTH)
        }
        return errors
    }
}

/** Consultation rules mirrored locally for simulated cancel/reschedule (`docs/api/api.md`). */
object DemoBookingRules {
    const val MIN_NOTICE_MILLIS = 48L * 60 * 60 * 1000
    private val ACTIVE = setOf("PENDING_PAYMENT", SimBookingStatus.WAITING_CONFIRMATION, SimBookingStatus.CONFIRMED)

    fun isActive(status: String) = status in ACTIVE

    /** PENDING_PAYMENT any time; WAITING_CONFIRMATION/CONFIRMED at least 24 h before the start. */
    fun canCancel(status: String, startAt: String, nowMillis: Long): Boolean = when (status) {
        "PENDING_PAYMENT" -> true
        SimBookingStatus.WAITING_CONFIRMATION, SimBookingStatus.CONFIRMED -> {
            val start = parseInstant(startAt) ?: return false
            start.toEpochMilli() - nowMillis >= MIN_NOTICE_MILLIS
        }
        else -> false
    }

    /** WAITING_CONFIRMATION/CONFIRMED only, at least 24 h before the current start; new start in the future. */
    fun canReschedule(status: String, startAt: String, newStartMillis: Long, nowMillis: Long): Boolean {
        if (status != SimBookingStatus.WAITING_CONFIRMATION && status != SimBookingStatus.CONFIRMED) return false
        val start = parseInstant(startAt) ?: return false
        return start.toEpochMilli() - nowMillis >= MIN_NOTICE_MILLIS &&
            newStartMillis > nowMillis &&
            newStartMillis != start.toEpochMilli()
    }
}

/** Parses an RFC 3339 timestamp (with `Z` or an offset); null when missing or invalid. */
fun parseInstant(value: String?): Instant? {
    if (value.isNullOrBlank()) return null
    return runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
        ?: runCatching { Instant.parse(value) }.getOrNull()
}

fun Long.toRfc3339(): String = Instant.ofEpochMilli(this).toString()

/** Errors of the demo layer use the same [AppError.Api] shape as server errors (httpStatus 0 = local). */
internal fun demoError(code: String, text: UiText, fields: Map<String, UiText> = emptyMap()) =
    AppError.Api(httpStatus = 0, code = code, message = code, text = text, fieldTexts = fields)

internal fun demoDisabled() = demoError("DEMO_DISABLED", UiText.res(R.string.demo_disabled))
