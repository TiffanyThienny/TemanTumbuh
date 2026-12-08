package id.temantumbuh.app.ui.auth

import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

// Client mirrors of the TT-034 account rules (pure, unit-tested). The server stays the authority: its 422 field
// errors are still shown. These only give live hints and keep obviously invalid input from being sent.

/** Result of [PasswordPolicy.check]: one flag per rule of the checklist. */
data class PasswordChecks(
    val length: Boolean,
    val lowercase: Boolean,
    val uppercase: Boolean,
    val digit: Boolean,
    val symbol: Boolean,
    val noEmailName: Boolean,
) {
    val allMet: Boolean get() = length && lowercase && uppercase && digit && symbol && noEmailName
}

/**
 * Password policy of `register/parent`, `register/teacher` and the password change (TT-034; not login):
 * 10–72 bytes (UTF-8), at least one lowercase letter, one uppercase letter, one digit and one symbol, and it must
 * not contain the email local part (case-insensitive, only when that part has at least 3 characters).
 */
object PasswordPolicy {
    const val MIN_BYTES = 10
    const val MAX_BYTES = 72
    const val MIN_EMAIL_NAME = 3

    fun byteLength(password: String): Int = password.toByteArray(Charsets.UTF_8).size

    /** A symbol is any visible character that is neither a letter nor a digit (punctuation, symbols). */
    fun isSymbol(c: Char): Boolean = !c.isLetterOrDigit() && !c.isWhitespace() && !c.isISOControl()

    /** The email local part used by the rule, lowercased; null when it is shorter than [MIN_EMAIL_NAME]. */
    fun emailName(email: String?): String? {
        val e = email?.trim().orEmpty()
        if (!e.contains('@')) return null
        return e.substringBeforeLast('@').lowercase().takeIf { it.length >= MIN_EMAIL_NAME }
    }

    fun check(password: String, email: String?): PasswordChecks {
        val name = emailName(email)
        return PasswordChecks(
            length = byteLength(password) in MIN_BYTES..MAX_BYTES,
            lowercase = password.any { it.isLowerCase() },
            uppercase = password.any { it.isUpperCase() },
            digit = password.any { it.isDigit() },
            symbol = password.any(::isSymbol),
            noEmailName = name == null || !password.lowercase().contains(name),
        )
    }

    /** First unmet rule as a field error, or null when the password meets the policy. */
    fun error(password: String, email: String?): UiText? {
        val c = check(password, email)
        return when {
            byteLength(password) < MIN_BYTES -> UiText.res(R.string.auth_error_password_min, MIN_BYTES)
            byteLength(password) > MAX_BYTES -> UiText.res(R.string.auth_error_password_max, MAX_BYTES)
            !c.lowercase -> UiText.res(R.string.auth_error_password_lower)
            !c.uppercase -> UiText.res(R.string.auth_error_password_upper)
            !c.digit -> UiText.res(R.string.auth_error_password_digit)
            !c.symbol -> UiText.res(R.string.auth_error_password_symbol)
            !c.noEmailName -> UiText.res(R.string.auth_error_password_email)
            else -> null
        }
    }
}

data class CountryDialCode(val code: String, val label: String)

val COUNTRY_DIAL_CODES = listOf(
    CountryDialCode("+62", "ID (+62)"),
    CountryDialCode("+60", "MY (+60)"),
    CountryDialCode("+65", "SG (+65)"),
    CountryDialCode("+61", "AU (+61)"),
    CountryDialCode("+81", "JP (+81)"),
    CountryDialCode("+82", "KR (+82)"),
    CountryDialCode("+44", "UK (+44)"),
    CountryDialCode("+1", "US (+1)"),
)

/**
 * Indonesian mobile numbers (TT-034): `08…`, `+628…` or `628…`, 10–13 digits in the national `08…` form,
 * or international numbers when a non-`+62` country dial code is selected.
 */
object PhoneValidation {
    private val NATIONAL = Regex("^08\\d{8,11}$")
    private val DIGITS_ONLY = Regex("^\\d+$")
    private val SEPARATORS = Regex("[\\s.\\-()]")

    /** `+628…` for a valid Indonesian number, null otherwise (also null for an empty value). */
    fun normalize(raw: String): String? {
        val v = raw.replace(SEPARATORS, "")
        val national = when {
            v.startsWith("+62") -> "0" + v.removePrefix("+62")
            v.startsWith("62") -> "0" + v.removePrefix("62")
            else -> v
        }
        return if (NATIONAL.matches(national)) "+62" + national.drop(1) else null
    }

    /** Normalizes using the selected country dial code (`+62` by default). */
    fun normalize(countryCode: String, raw: String): String? {
        val v = raw.replace(SEPARATORS, "")
        if (v.isEmpty()) return null
        if (countryCode == "+62") {
            val withPrefix = when {
                v.startsWith("+62") || v.startsWith("62") || v.startsWith("0") -> v
                else -> "0$v"
            }
            return normalize(withPrefix)
        }
        val local = v.removePrefix("+").removePrefix(countryCode.removePrefix("+"))
        if (!DIGITS_ONLY.matches(local)) return null
        val full = countryCode + local
        val totalDigits = full.length - 1
        return if (totalDigits in 7..15) full else null
    }

    /** Field error; an empty value is allowed (the phone stays optional). */
    fun error(raw: String): UiText? =
        if (raw.isBlank() || normalize(raw) != null) null else UiText.res(R.string.auth_error_phone_invalid)

    fun error(countryCode: String, raw: String): UiText? =
        if (raw.isBlank() || normalize(countryCode, raw) != null) null else UiText.res(
            if (countryCode == "+62") R.string.auth_error_phone_invalid else R.string.auth_error_phone_intl_invalid,
        )

    /** Value to send: empty stays empty, a valid number is normalised, anything else is sent as typed (server decides). */
    fun toRequest(raw: String): String = if (raw.isBlank()) "" else normalize(raw) ?: raw.trim()

    fun toRequest(countryCode: String, raw: String): String =
        if (raw.isBlank()) "" else normalize(countryCode, raw) ?: (countryCode + raw.trim())
}

/** One block of a legal text: a `## ` heading or a paragraph. */
sealed interface LegalBlock {
    data class Heading(val text: String) : LegalBlock
    data class Paragraph(val text: String) : LegalBlock
}

/**
 * Splits a legal text (one string resource per language) into blocks: lines starting with `## ` are headings, blank
 * lines separate paragraphs, and other consecutive lines are joined into one paragraph.
 */
fun legalBlocks(body: String): List<LegalBlock> {
    val out = mutableListOf<LegalBlock>()
    val paragraph = StringBuilder()
    fun flush() {
        if (paragraph.isNotBlank()) out += LegalBlock.Paragraph(paragraph.toString().trim())
        paragraph.clear()
    }
    body.replace("\r\n", "\n").lines().forEach { raw ->
        val line = raw.trim()
        when {
            line.startsWith("## ") -> { flush(); out += LegalBlock.Heading(line.removePrefix("## ").trim()) }
            line.isEmpty() -> flush()
            else -> { if (paragraph.isNotEmpty()) paragraph.append(' '); paragraph.append(line) }
        }
    }
    flush()
    return out
}
