package id.temantumbuh.app.data.auth

import id.temantumbuh.app.data.api.AppJson
import id.temantumbuh.app.domain.model.Envelope
import id.temantumbuh.app.domain.model.RefreshRequest
import id.temantumbuh.app.domain.model.Tokens
import id.temantumbuh.app.domain.model.TokensPayload
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import java.io.IOException

/** Adds `Authorization: Bearer` when a session exists. */
class AuthInterceptor(private val tokenStore: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val token = tokenStore.current()?.accessToken
        if (token == null || req.header(HEADER) != null) return chain.proceed(req)
        return chain.proceed(req.newBuilder().header(HEADER, "Bearer $token").build())
    }

    companion object { const val HEADER = "Authorization" }
}

sealed interface RefreshOutcome {
    data class Success(val tokens: Tokens) : RefreshOutcome
    /** Server rejected the refresh token (revoked/expired/reused). Session must end. */
    data object Rejected : RefreshOutcome
    /** Network failure: keep the session, just fail this request. */
    data object NetworkError : RefreshOutcome
}

fun interface TokenRefresher {
    fun refresh(refreshToken: String): RefreshOutcome
}

/** Calls `POST /api/v1/auth/refresh` with a client that has no authenticator (no recursion). */
class HttpTokenRefresher(private val client: OkHttpClient, private val apiRoot: String) : TokenRefresher {
    override fun refresh(refreshToken: String): RefreshOutcome {
        val body = AppJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(refreshToken))
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(apiRoot.trimEnd('/') + "/auth/refresh").post(body).build()
        return try {
            client.newCall(request).execute().use { resp ->
                when {
                    resp.isSuccessful -> {
                        val text = resp.body?.string().orEmpty()
                        val env = AppJson.decodeFromString(Envelope.serializer(TokensPayload.serializer()), text)
                        RefreshOutcome.Success(env.data.tokens)
                    }
                    resp.code in 400..499 -> RefreshOutcome.Rejected
                    else -> RefreshOutcome.NetworkError
                }
            }
        } catch (e: IOException) {
            RefreshOutcome.NetworkError
        } catch (e: kotlinx.serialization.SerializationException) {
            RefreshOutcome.NetworkError
        }
    }
}

/**
 * On 401 for an authenticated request: refresh once (rotating tokens), retry with the new access token.
 * If the refresh token is rejected, clear the session and notify [onSessionExpired].
 */
class TokenAuthenticator(
    private val tokenStore: TokenStore,
    private val refresher: TokenRefresher,
    private val onSessionExpired: () -> Unit,
) : Authenticator {
    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        val failedAuth = response.request.header(AuthInterceptor.HEADER) ?: return null
        if (priorResponseCount(response) >= 2) return null // already retried once

        synchronized(lock) {
            val current = tokenStore.current() ?: return null
            // Another request already rotated the tokens: just retry with the new one.
            if (failedAuth != "Bearer ${current.accessToken}") {
                return response.request.withBearer(current.accessToken)
            }
            return when (val outcome = refresher.refresh(current.refreshToken)) {
                is RefreshOutcome.Success -> {
                    runBlocking { tokenStore.save(outcome.tokens) }
                    response.request.withBearer(outcome.tokens.accessToken)
                }
                RefreshOutcome.Rejected -> {
                    runBlocking { tokenStore.clear() }
                    onSessionExpired()
                    null
                }
                RefreshOutcome.NetworkError -> null
            }
        }
    }

    private fun Request.withBearer(token: String) =
        newBuilder().header(AuthInterceptor.HEADER, "Bearer $token").build()

    private fun priorResponseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) { count++; prior = prior.priorResponse }
        return count
    }
}
