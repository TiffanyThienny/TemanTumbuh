package id.temantumbuh.app.data.repository

import id.temantumbuh.app.data.api.AccountApi
import id.temantumbuh.app.data.api.AuthApi
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.requireSuccess
import id.temantumbuh.app.data.auth.TokenStore
import id.temantumbuh.app.data.push.DeviceRegistrar
import id.temantumbuh.app.domain.model.LoginRequest
import id.temantumbuh.app.domain.model.LogoutRequest
import id.temantumbuh.app.domain.model.RegisterParentRequest
import id.temantumbuh.app.domain.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val currentUser: StateFlow<User?>
    suspend fun login(email: String, password: String): Result<User>
    suspend fun registerParent(name: String, email: String, password: String, phone: String?): Result<User>
    suspend fun refreshMe(): Result<User>
    suspend fun logout()
    fun setUser(u: User?)
}

class DefaultAuthRepository(
    private val authApi: AuthApi,
    private val accountApi: AccountApi,
    private val tokenStore: TokenStore,
    private val deviceRegistrar: DeviceRegistrar,
) : AuthRepository {

    private val user = MutableStateFlow<User?>(null)
    override val currentUser: StateFlow<User?> = user

    override suspend fun login(email: String, password: String): Result<User> = apiCall {
        val payload = authApi.login(LoginRequest(email.trim(), password)).data
        requireParent(payload.user)
        tokenStore.save(payload.tokens)
        user.value = payload.user
        deviceRegistrar.registerCurrentToken()
        payload.user
    }

    override suspend fun registerParent(name: String, email: String, password: String, phone: String?): Result<User> = apiCall {
        val payload = authApi.registerParent(RegisterParentRequest(name.trim(), email.trim(), password, phone?.takeIf { it.isNotBlank() })).data
        tokenStore.save(payload.tokens)
        user.value = payload.user
        deviceRegistrar.registerCurrentToken()
        payload.user
    }

    override suspend fun refreshMe(): Result<User> = apiCall {
        accountApi.me().data.user.also { user.value = it }
    }

    override suspend fun logout() {
        val refresh = tokenStore.current()?.refreshToken
        val deviceToken = deviceRegistrar.lastToken()
        if (refresh != null) {
            // Best effort: server revokes refresh token and removes the device token.
            apiCall { authApi.logout(LogoutRequest(refresh, deviceToken)).requireSuccess() }
        }
        deviceRegistrar.forgetToken()
        tokenStore.clear()
        user.value = null
    }

    override fun setUser(u: User?) { user.value = u }

    /** This app is for Parent accounts only; Teacher/Admin must use the web dashboard. */
    private fun requireParent(u: User) {
        if (u.role != "PARENT") throw id.temantumbuh.app.data.api.AppError.Api(
            403, "WRONG_APP", "Akun ini bukan akun orang tua. Gunakan dashboard web untuk Guru/Admin.",
        )
    }
}
