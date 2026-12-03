package id.temantumbuh.app.data.repository

import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AccountApi
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.data.api.AuthApi
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.toAppError
import id.temantumbuh.app.data.api.requireSuccess
import id.temantumbuh.app.data.auth.TokenStore
import id.temantumbuh.app.data.push.DeviceRegistrar
import id.temantumbuh.app.domain.model.LoginRequest
import id.temantumbuh.app.domain.model.LogoutRequest
import id.temantumbuh.app.domain.model.RegisterParentRequest
import id.temantumbuh.app.domain.model.ResendVerificationRequest
import id.temantumbuh.app.domain.model.VerifyEmailRequest
import id.temantumbuh.app.domain.model.UpdateMeRequest
import id.temantumbuh.app.domain.model.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Outcome of `POST /auth/register/parent` (TT-034). */
sealed interface RegisterResult {
    /** The account exists but is unverified: no token was stored; a 6-digit code was sent to [email]. */
    data class VerificationRequired(val email: String, val emailSent: Boolean = true) : RegisterResult
    /** Older backend without email verification: the account is signed in (tokens stored). */
    data class SignedIn(val user: User) : RegisterResult
}

interface AuthRepository {
    val currentUser: StateFlow<User?>
    suspend fun login(email: String, password: String): Result<User>
    suspend fun registerParent(name: String, email: String, password: String, phone: String?): Result<RegisterResult>
    /**
     * `POST /auth/verify-email {email, code, password}`: on success the tokens are stored as after a login.
     * [password] null = use the password kept in memory for [email] (see [hasPendingPassword]).
     */
    suspend fun verifyEmail(email: String, code: String, password: String? = null): Result<User>

    /**
     * True when the password of an unverified account (just typed on Register, or on Login before 403
     * `EMAIL_NOT_VERIFIED`) is still in process memory, so the verify screen does not need to ask for it again.
     * It is never persisted, logged or put into navigation state.
     */
    fun hasPendingPassword(email: String): Boolean = false
    /**
     * `POST /auth/verify-email/resend`: always 202 on the server (it never reveals whether the account exists).
     * Returns `resend_after_seconds` when the server sent it.
     */
    suspend fun resendVerification(email: String): Result<Int?>
    suspend fun refreshMe(): Result<User>
    suspend fun logout()
    fun setUser(u: User?)
}

class DefaultAuthRepository(
    private val authApi: AuthApi,
    private val accountApi: AccountApi,
    private val tokenStore: TokenStore,
    private val deviceRegistrar: DeviceRegistrar,
    /**
     * Called with the signed-in user before it is published (login, registration, `GET /me`). The debug
     * demo mode uses it to bind local demo data to this Parent account (ADR 0017); no-op otherwise.
     */
    private val onSignedIn: suspend (User) -> Unit = {},
    /** Called after a successful login (not registration or `GET /me`): applies the account's app language. */
    private val onLoggedIn: suspend (User) -> Unit = {},
    /** App language picked on Register: sent with `POST /auth/register/parent` (TT-034); older servers get a `PATCH /me`. */
    private val registerLanguage: () -> String? = { null },
) : AuthRepository {

    private val user = MutableStateFlow<User?>(null)
    override val currentUser: StateFlow<User?> = user

    /**
     * Process memory only (TT-034 review M-1): the password of the one account waiting for email verification. Lost on
     * process death (the verify screen then asks for it); cleared after a successful verification and on logout.
     */
    @Volatile private var pending: Pair<String, String>? = null

    private fun key(email: String) = email.trim().lowercase()

    private fun keepPending(email: String, password: String) { pending = key(email) to password }

    override fun hasPendingPassword(email: String): Boolean = pending?.first == key(email)

    override suspend fun login(email: String, password: String): Result<User> = apiCall {
        val payload = try {
            authApi.login(LoginRequest(email.trim(), password)).data
        } catch (e: retrofit2.HttpException) {
            val err = e.toAppError()
            // The password was right but the email is unverified: keep it in memory for the verify call.
            if (err is AppError.Api && err.code == "EMAIL_NOT_VERIFIED") keepPending(email, password)
            throw err
        }
        requireParent(payload.user)
        tokenStore.save(payload.tokens)
        onSignedIn(payload.user)
        user.value = payload.user
        deviceRegistrar.registerCurrentToken()
        runCatching { onLoggedIn(payload.user) }.onFailure { if (it is CancellationException) throw it }
        payload.user
    }

    override suspend fun registerParent(name: String, email: String, password: String, phone: String?): Result<RegisterResult> = apiCall {
        val language = registerLanguage()?.takeIf { it == "id" || it == "en" }
        val payload = authApi.registerParent(
            RegisterParentRequest(name.trim(), email.trim(), password, phone?.takeIf { it.isNotBlank() }, language),
        ).data
        val tokens = payload.tokens
        // TT-034: no token is stored before the email is verified.
        if (payload.verificationRequired || tokens == null) {
            keepPending(email, password)
            return@apiCall RegisterResult.VerificationRequired(payload.user.email.ifBlank { email.trim() }, payload.emailSent)
        }
        tokenStore.save(tokens)
        onSignedIn(payload.user)
        val registered = syncRegisterLanguage(payload.user) ?: payload.user
        user.value = registered
        deviceRegistrar.registerCurrentToken()
        RegisterResult.SignedIn(registered)
    }

    /**
     * The first sign-in of a new account (TT-034): exactly the [login] steps (tokens, demo binding, device token and
     * the login language hook). The language picked on Register was already sent with the registration.
     */
    override suspend fun verifyEmail(email: String, code: String, password: String?): Result<User> = apiCall {
        val pw = password ?: pending?.takeIf { it.first == key(email) }?.second
            ?: throw AppError.Api(0, "PASSWORD_REQUIRED", "PASSWORD_REQUIRED", text = UiText.res(R.string.verify_password_required))
        val payload = authApi.verifyEmail(VerifyEmailRequest(email.trim(), code, pw)).data
        pending = null
        requireParent(payload.user)
        tokenStore.save(payload.tokens)
        onSignedIn(payload.user)
        user.value = payload.user
        deviceRegistrar.registerCurrentToken()
        runCatching { onLoggedIn(payload.user) }.onFailure { if (it is CancellationException) throw it }
        payload.user
    }

    override suspend fun resendVerification(email: String): Result<Int?> = apiCall {
        authApi.resendVerification(ResendVerificationRequest(email.trim())).data.resendAfterSeconds
    }

    /** The account with the language picked on Register; null when the best-effort `PATCH /me` failed. */
    private suspend fun syncRegisterLanguage(u: User): User? {
        val language = registerLanguage()?.takeIf { it == "id" || it == "en" }
        if (language == null || language == u.language) return u
        return apiCall { accountApi.updateMe(UpdateMeRequest(language = language)).data.user }.getOrNull()
    }

    override suspend fun refreshMe(): Result<User> = apiCall {
        accountApi.me().data.user.also { onSignedIn(it); user.value = it }
    }

    override suspend fun logout() {
        val refresh = tokenStore.current()?.refreshToken
        val deviceToken = deviceRegistrar.lastToken()
        if (refresh != null) {
            // Best effort: server revokes refresh token and removes the device token.
            apiCall { authApi.logout(LogoutRequest(refresh, deviceToken)).requireSuccess() }
        }
        deviceRegistrar.forgetToken()
        pending = null
        tokenStore.clear()
        user.value = null
    }

    override fun setUser(u: User?) { user.value = u }

    /** This app is for Parent accounts only; Teacher/Admin must use the web dashboard. */
    private fun requireParent(u: User) {
        if (u.role != "PARENT") throw id.temantumbuh.app.data.api.AppError.Api(
            403, "WRONG_APP", "Akun ini bukan akun orang tua. Gunakan dashboard web untuk Guru/Admin.",
            text = UiText.res(R.string.error_wrong_app),
        )
    }
}
