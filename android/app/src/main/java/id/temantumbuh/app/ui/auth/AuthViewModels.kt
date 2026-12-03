package id.temantumbuh.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.repository.AuthRepository
import id.temantumbuh.app.data.repository.RegisterResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

private val EMAIL = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

object AuthValidation {
    fun email(v: String): UiText? = if (EMAIL.matches(v.trim())) null else UiText.res(R.string.auth_error_email_invalid)
    /** Mirrors the TT-034 contract ([PasswordPolicy]); [email] enables the "no email name" rule. */
    fun newPassword(v: String, email: String? = null): UiText? = PasswordPolicy.error(v, email)
    fun name(v: String): UiText? = if (v.trim().length in 2..100) null else UiText.res(R.string.auth_error_name_length)
    fun phone(v: String): UiText? = PhoneValidation.error(v)
    fun phone(countryCode: String, v: String): UiText? = PhoneValidation.error(countryCode, v)
}

/** Error codes of the TT-034 email verification contract. */
object AuthCodes {
    const val EMAIL_NOT_VERIFIED = "EMAIL_NOT_VERIFIED"
    const val EMAIL_NOT_CONFIGURED = "EMAIL_NOT_CONFIGURED"
    const val INVALID_CODE = "INVALID_CODE"
    const val CODE_EXPIRED = "CODE_EXPIRED"
}

data class LoginState(
    val email: String = "",
    val password: String = "",
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    val loading: Boolean = false,
    val error: UiText? = null,
    val loggedIn: Boolean = false,
    /** 403 `EMAIL_NOT_VERIFIED`: open the verify screen for this email (consumed by the screen). */
    val verifyEmail: String? = null,
)

class LoginViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(LoginState())
    val state: StateFlow<LoginState> = _state

    fun onEmail(v: String) = _state.update { it.copy(email = v, emailError = null, error = null) }
    fun onPassword(v: String) = _state.update { it.copy(password = v, passwordError = null, error = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return // double-tap protection
        val emailErr = AuthValidation.email(s.email)
        val passErr = if (s.password.isEmpty()) UiText.res(R.string.auth_error_password_required) else null
        if (emailErr != null || passErr != null) {
            _state.update { it.copy(emailError = emailErr, passwordError = passErr) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            auth.login(s.email, s.password).fold(
                onSuccess = { _state.update { it.copy(loading = false, loggedIn = true) } },
                onFailure = { e ->
                    if (e is AppError.Api && e.code == AuthCodes.EMAIL_NOT_VERIFIED) {
                        // The password was right but the email is unverified: no token was issued (TT-034).
                        _state.update { it.copy(loading = false, verifyEmail = s.email.trim(), password = "") }
                    } else {
                        _state.update { it.copy(loading = false, error = loginMessage(e)) }
                    }
                },
            )
        }
    }

    /** Called once the screen navigated to the verify screen. */
    fun verifyHandled() = _state.update { it.copy(verifyEmail = null) }

    private fun loginMessage(e: Throwable): UiText = when {
        e is AppError.Api && e.httpStatus == 401 -> UiText.res(R.string.auth_error_wrong_credentials)
        e is AppError.Api && e.code == "ACCOUNT_SUSPENDED" -> UiText.res(R.string.auth_error_suspended)
        e is AppError.Api && e.httpStatus == 429 -> UiText.res(R.string.error_too_many_attempts)
        else -> e.userMessage
    }
}

data class RegisterState(
    val name: String = "",
    val email: String = "",
    val countryCode: String = "+62",
    val phone: String = "",
    val password: String = "",
    val confirm: String = "",
    val acceptedTerms: Boolean = false,
    /** The Terms & Privacy viewer was opened; only then can the checkbox be ticked (TT-034). */
    val legalOpened: Boolean = false,
    /** Field errors: client validation (localized) or server field errors ([UiText.Raw], single language). */
    val errors: Map<String, UiText> = emptyMap(),
    val loading: Boolean = false,
    val error: UiText? = null,
    /** Older backend only: the account was signed in at once. */
    val registered: Boolean = false,
    /** Registered and unverified: open the verify screen for this email (consumed by the screen). */
    val verifyEmail: String? = null,
    /** `email_sent` of the registration: false = the code could not be sent, so a resend is allowed at once. */
    val verifyEmailSent: Boolean = true,
) {
    val passwordChecks: PasswordChecks get() = PasswordPolicy.check(password, email)
    /** "Daftar" stays disabled until the password meets the policy (TT-034). */
    val canSubmit: Boolean get() = passwordChecks.allMet
}

class RegisterViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(RegisterState())
    val state: StateFlow<RegisterState> = _state

    fun update(transform: (RegisterState) -> RegisterState) = _state.update { old ->
        // The checkbox can only be ticked after the viewer was opened; opening is recorded only by [legalOpened].
        val next = transform(old)
        next.copy(
            error = null,
            legalOpened = old.legalOpened,
            acceptedTerms = next.acceptedTerms && old.legalOpened,
        )
    }

    /** The parent opened the Terms & Privacy viewer. */
    fun legalOpened() = _state.update { it.copy(legalOpened = true) }

    fun setAccepted(accepted: Boolean) = _state.update { if (it.legalOpened) it.copy(acceptedTerms = accepted, error = null) else it }

    fun verifyHandled() = _state.update { it.copy(verifyEmail = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        val errors = buildMap {
            AuthValidation.name(s.name)?.let { put("name", it) }
            AuthValidation.email(s.email)?.let { put("email", it) }
            AuthValidation.phone(s.countryCode, s.phone)?.let { put("phone", it) }
            AuthValidation.newPassword(s.password, s.email)?.let { put("password", it) }
            if (s.confirm != s.password) put("confirm", UiText.res(R.string.auth_error_confirm_mismatch))
            if (!s.acceptedTerms) put("terms", UiText.res(if (s.legalOpened) R.string.auth_error_terms else R.string.auth_error_terms_open))
        }
        if (errors.isNotEmpty()) { _state.update { it.copy(errors = errors) }; return }
        _state.update { it.copy(loading = true, errors = emptyMap()) }
        viewModelScope.launch {
            auth.registerParent(s.name, s.email, s.password, PhoneValidation.toRequest(s.countryCode, s.phone)).fold(
                onSuccess = { r ->
                    when (r) {
                        is RegisterResult.VerificationRequired -> _state.update { it.copy(loading = false, verifyEmail = r.email, verifyEmailSent = r.emailSent) }
                        is RegisterResult.SignedIn -> _state.update { it.copy(loading = false, registered = true) }
                    }
                },
                onFailure = { e ->
                    val api = e as? AppError.Api
                    val emailTaken = api?.code == "EMAIL_TAKEN"
                    // Presentation mapping: EMAIL_TAKEN is also shown on the email field.
                    val fieldErrors = api?.fieldMessages.orEmpty() +
                        (if (emailTaken) mapOf("email" to UiText.res(R.string.auth_error_email_taken_field)) else emptyMap())
                    val msg = when {
                        emailTaken -> UiText.res(R.string.auth_error_email_taken)
                        api?.code == AuthCodes.EMAIL_NOT_CONFIGURED -> UiText.res(R.string.auth_error_email_not_configured)
                        api?.httpStatus == 429 -> UiText.res(R.string.error_too_many_attempts)
                        else -> e.userMessage
                    }
                    _state.update { it.copy(loading = false, error = msg, errors = fieldErrors) }
                },
            )
        }
    }
}

const val VERIFY_CODE_LENGTH = 6
const val RESEND_COOLDOWN_SECONDS = 60
/** Upper bound for a server `resend_after_seconds`, so a bad value never locks the button for long. */
const val MAX_COOLDOWN_SECONDS = 3600

data class VerifyEmailState(
    val email: String,
    val code: String = "",
    val loading: Boolean = false,
    val error: UiText? = null,
    /** Last `details.attempts_left` of a 422 `INVALID_CODE`, when the server sent it. */
    val attemptsLeft: Int? = null,
    /** 410 `CODE_EXPIRED`: the code is no longer usable; a new one must be requested. */
    val expired: Boolean = false,
    /** Seconds until "Kirim ulang kode" is available again. */
    val resendSeconds: Int = 0,
    val resending: Boolean = false,
    /** Neutral note after a resend (never says whether the account exists). */
    val info: UiText? = null,
    val verified: Boolean = false,
    /** No password in memory (e.g. after process death): the screen asks for the account password. */
    val needsPassword: Boolean = false,
    /** Typed on the verify screen only when [needsPassword]; kept in this ViewModel, never saved. */
    val password: String = "",
) {
    val codeComplete: Boolean get() = code.length == VERIFY_CODE_LENGTH
    val canSubmit: Boolean get() = codeComplete && !expired && (!needsPassword || password.isNotEmpty())
    val canResend: Boolean get() = resendSeconds == 0 && !resending && !loading
}

/**
 * Verify email (TT-034). [autoResend] (login of an unverified account) requests a new code once when the screen
 * opens; after registration the code was just sent, so only the cooldown starts. No token exists before success.
 */
class VerifyEmailViewModel(
    private val auth: AuthRepository,
    email: String,
    autoResend: Boolean,
    /** `email_sent` of the registration; false = no code arrived, so "Kirim ulang kode" is available at once. */
    emailSent: Boolean = true,
) : ViewModel() {
    private val _state = MutableStateFlow(VerifyEmailState(email = email.trim(), needsPassword = !auth.hasPendingPassword(email)))
    val state: StateFlow<VerifyEmailState> = _state
    private var countdown: Job? = null

    init {
        when {
            autoResend -> resend()
            emailSent -> startCooldown(RESEND_COOLDOWN_SECONDS)
            else -> _state.update { it.copy(error = UiText.res(R.string.verify_not_sent)) }
        }
    }

    /** Digits only, at most 6 (a pasted code with spaces or dashes is accepted). Submits once complete. */
    fun onCode(v: String) {
        val digits = v.filter { it.isDigit() }.take(VERIFY_CODE_LENGTH)
        if (digits == _state.value.code) return
        _state.update { it.copy(code = digits, error = null) }
        if (_state.value.canSubmit) submit()
    }

    fun onPassword(v: String) = _state.update { it.copy(password = v, error = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        if (!s.codeComplete) { _state.update { it.copy(error = UiText.res(R.string.verify_error_code_incomplete)) }; return }
        if (s.needsPassword && s.password.isEmpty()) { _state.update { it.copy(error = UiText.res(R.string.verify_password_required)) }; return }
        _state.update { it.copy(loading = true, error = null, info = null) }
        viewModelScope.launch {
            auth.verifyEmail(s.email, s.code, s.password.takeIf { s.needsPassword }).fold(
                onSuccess = { _state.update { it.copy(loading = false, verified = true) } },
                onFailure = { e -> _state.update { failed(it, e) } },
            )
        }
    }

    private fun failed(s: VerifyEmailState, e: Throwable): VerifyEmailState {
        val api = e as? AppError.Api
        return when {
            api?.code == AuthCodes.CODE_EXPIRED || api?.httpStatus == 410 ->
                s.copy(loading = false, code = "", expired = true, attemptsLeft = null, error = UiText.res(R.string.verify_error_expired))
            api?.code == "VALIDATION_ERROR" ->
                s.copy(loading = false, error = api.fieldMessages["code"] ?: UiText.res(R.string.verify_error_code_incomplete))
            api?.code == "PASSWORD_REQUIRED" -> s.copy(loading = false, needsPassword = true, error = UiText.res(R.string.verify_password_required))
            api?.code == "ACCOUNT_SUSPENDED" -> s.copy(loading = false, error = UiText.res(R.string.auth_error_suspended))
            api?.code == AuthCodes.INVALID_CODE -> {
                // `details.attempts_left` is a string ("4".."0") and may be absent.
                val left = api.fieldErrors["attempts_left"]?.trim()?.toDoubleOrNull()?.toInt()
                s.copy(
                    loading = false, code = "", attemptsLeft = left,
                    // A wrong password is reported as INVALID_CODE too (no hint which one was wrong).
                    error = if (left != null) UiText.plural(R.plurals.verify_error_invalid_attempts, left, left)
                    else UiText.res(if (s.needsPassword) R.string.verify_error_invalid_or_password else R.string.verify_error_invalid),
                )
            }
            api?.httpStatus == 429 -> s.copy(loading = false, error = UiText.res(R.string.error_too_many_attempts))
            else -> s.copy(loading = false, error = e.userMessage)
        }
    }

    fun resend() {
        if (!_state.value.canResend) return
        _state.update { it.copy(resending = true, error = null, info = null) }
        viewModelScope.launch {
            auth.resendVerification(_state.value.email).fold(
                onSuccess = { after ->
                    _state.update { it.copy(resending = false, expired = false, attemptsLeft = null, code = "", info = UiText.res(R.string.verify_resent)) }
                    startCooldown(after?.takeIf { it > 0 }?.coerceAtMost(MAX_COOLDOWN_SECONDS) ?: RESEND_COOLDOWN_SECONDS)
                },
                onFailure = { e ->
                    val api = e as? AppError.Api
                    val msg = when {
                        api?.httpStatus == 429 -> UiText.res(R.string.error_too_many_attempts)
                        api?.code == AuthCodes.EMAIL_NOT_CONFIGURED -> UiText.res(R.string.verify_error_not_configured)
                        else -> e.userMessage
                    }
                    _state.update { it.copy(resending = false, error = msg) }
                    // Rate limited: wait before the next try as well.
                    if (api?.httpStatus == 429) startCooldown(RESEND_COOLDOWN_SECONDS)
                },
            )
        }
    }

    private fun startCooldown(seconds: Int) {
        countdown?.cancel()
        _state.update { it.copy(resendSeconds = seconds) }
        countdown = viewModelScope.launch {
            while (_state.value.resendSeconds > 0) {
                delay(1_000)
                _state.update { it.copy(resendSeconds = (it.resendSeconds - 1).coerceAtLeast(0)) }
            }
        }
    }
}
