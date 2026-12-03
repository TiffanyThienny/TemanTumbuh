package id.temantumbuh.app.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import id.temantumbuh.app.data.api.AccountApi
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.AppJson
import id.temantumbuh.app.data.api.AuthApi
import id.temantumbuh.app.data.api.NotificationApi
import id.temantumbuh.app.data.auth.InMemoryTokenStore
import id.temantumbuh.app.data.prefs.PreferencesRepository
import id.temantumbuh.app.data.push.DeviceRegistrar
import id.temantumbuh.app.domain.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/** TT-034: register without tokens, verify-email stores tokens like a login, resend, error decoding. */
class AuthRepositoryVerifyTest {

    private class MemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: StateFlow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    private lateinit var server: MockWebServer
    private lateinit var retrofit: Retrofit
    private val tokens = InMemoryTokenStore()
    private val loggedIn = mutableListOf<User>()
    private val signedIn = mutableListOf<User>()
    private var pickedLanguage: String? = "id"

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @After fun tearDown() = server.shutdown()

    private fun repo() = DefaultAuthRepository(
        retrofit.create(AuthApi::class.java),
        retrofit.create(AccountApi::class.java),
        tokens,
        // No push token: the registrar never calls the API.
        DeviceRegistrar(retrofit.create(NotificationApi::class.java), { null }, PreferencesRepository(MemoryDataStore())),
        onSignedIn = { signedIn += it },
        onLoggedIn = { loggedIn += it },
        registerLanguage = { pickedLanguage },
    )

    private fun user(language: String = "id") =
        """{"id":"u1","name":"Ibu Ani","email":"ibu@example.com","phone":"+6281234567890","role":"PARENT","status":"ACTIVE","language":"$language"}"""

    private val tokensJson = """{"access_token":"a","refresh_token":"r","token_type":"Bearer","expires_in":900}"""

    private fun enqueue(code: Int, body: String) =
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    private fun bodyOf() = Json.parseToJsonElement(server.takeRequest(1, TimeUnit.SECONDS)!!.body.readUtf8()).jsonObject

    @Test fun `register that needs verification stores no token`() = runBlocking {
        enqueue(201, """{"data":{"user":${user()},"verification_required":true}}""")
        val r = repo().registerParent("Ibu Ani", " ibu@example.com ", "Rahasia#2026", "+6281234567890").getOrThrow()
        assertEquals(RegisterResult.VerificationRequired("ibu@example.com"), r)
        assertNull(tokens.current())
        assertTrue(signedIn.isEmpty())
        val sent = bodyOf()
        assertEquals("ibu@example.com", sent["email"]!!.jsonPrimitive.content)
        assertEquals("+6281234567890", sent["phone"]!!.jsonPrimitive.content)
    }

    @Test fun `verify stores the tokens and runs the login hooks`() = runBlocking {
        enqueue(200, """{"data":{"user":${user()},"tokens":$tokensJson}}""")
        val repo = repo()
        val u = repo.verifyEmail(" ibu@example.com ", "123456", "Rahasia#2026").getOrThrow()
        assertEquals("u1", u.id)
        assertEquals("a", tokens.current()?.accessToken)
        assertEquals("r", tokens.current()?.refreshToken)
        assertEquals(listOf("u1"), signedIn.map { it.id })
        assertEquals(listOf("id"), loggedIn.map { it.language })
        assertEquals("u1", repo.currentUser.value?.id)
        val req = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/auth/verify-email", req.path)
        val sent = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("ibu@example.com", sent["email"]!!.jsonPrimitive.content)
        assertEquals("123456", sent["code"]!!.jsonPrimitive.content)
        assertEquals("Rahasia#2026", sent["password"]!!.jsonPrimitive.content)
    }

    @Test fun `the register password is kept in memory for verify and dropped after success`() = runBlocking {
        enqueue(201, """{"data":{"user":${user()},"verification_required":true,"email_sent":true}}""")
        enqueue(200, """{"data":{"user":${user()},"tokens":$tokensJson}}""")
        val repo = repo()
        assertTrue(!repo.hasPendingPassword("ibu@example.com"))
        repo.registerParent("Ibu Ani", "ibu@example.com", "Rahasia#2026", null).getOrThrow()
        assertTrue(repo.hasPendingPassword(" IBU@example.com "))
        assertTrue(!repo.hasPendingPassword("lain@example.com"))
        repo.verifyEmail("ibu@example.com", "123456").getOrThrow()
        server.takeRequest(1, TimeUnit.SECONDS)
        assertEquals("Rahasia#2026", bodyOf()["password"]!!.jsonPrimitive.content)
        assertTrue(!repo.hasPendingPassword("ibu@example.com"))
    }

    @Test fun `login of an unverified account keeps the password for verify`() = runBlocking {
        enqueue(403, """{"error":{"code":"EMAIL_NOT_VERIFIED","message":"x","details":null}}""")
        val repo = repo()
        repo.login("ibu@example.com", "Rahasia#2026")
        assertTrue(repo.hasPendingPassword("ibu@example.com"))
    }

    @Test fun `verify without any password fails locally without a request`() = runBlocking {
        val e = repo().verifyEmail("ibu@example.com", "123456").exceptionOrNull() as AppError.Api
        assertEquals("PASSWORD_REQUIRED", e.code)
        assertEquals(0, server.requestCount)
    }

    @Test fun `register sends the app language and passes email_sent`() = runBlocking {
        pickedLanguage = "en"
        enqueue(201, """{"data":{"user":${user("en")},"verification_required":true,"email_sent":false}}""")
        val r = repo().registerParent("Ibu Ani", "ibu@example.com", "Rahasia#2026", null).getOrThrow()
        assertEquals(RegisterResult.VerificationRequired("ibu@example.com", emailSent = false), r)
        val sent = bodyOf()
        assertEquals("en", sent["language"]!!.jsonPrimitive.content)
        assertNull(sent["phone"])
        // No PATCH /me: the language travels with the registration.
        assertEquals(1, server.requestCount)
    }

    @Test fun `verify applies the account language through the login hook without a PATCH`() = runBlocking {
        pickedLanguage = "id"
        enqueue(200, """{"data":{"user":${user("en")},"tokens":$tokensJson}}""")
        val u = repo().verifyEmail("ibu@example.com", "123456", "pw").getOrThrow()
        assertEquals("en", u.language)
        assertEquals(listOf("en"), loggedIn.map { it.language })
        assertEquals(1, server.requestCount)
    }

    @Test fun `a wrong code is decoded with attempts left and stores nothing`() = runBlocking {
        enqueue(422, """{"error":{"code":"INVALID_CODE","message":"Kode salah","details":{"attempts_left":"3"}}}""")
        val e = repo().verifyEmail("ibu@example.com", "000000", "pw").exceptionOrNull() as AppError.Api
        assertEquals("INVALID_CODE", e.code)
        assertEquals("3", e.fieldErrors["attempts_left"])
        assertNull(tokens.current())
        assertTrue(loggedIn.isEmpty())
    }

    @Test fun `an expired code is a 410`() = runBlocking {
        enqueue(410, """{"error":{"code":"CODE_EXPIRED","message":"Kode kedaluwarsa","details":null}}""")
        val e = repo().verifyEmail("ibu@example.com", "000000", "pw").exceptionOrNull() as AppError.Api
        assertEquals(410, e.httpStatus)
        assertEquals("CODE_EXPIRED", e.code)
    }

    @Test fun `resend returns resend_after_seconds of the 202`() = runBlocking {
        enqueue(202, """{"data":{"accepted":true,"resend_after_seconds":60}}""")
        enqueue(202, """{"data":{"accepted":true}}""")
        val repo = repo()
        assertEquals(60, repo.resendVerification(" ibu@example.com ").getOrThrow())
        assertNull(repo.resendVerification("ibu@example.com").getOrThrow())
        val req = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/auth/verify-email/resend", req.path)
        assertEquals("ibu@example.com", Json.parseToJsonElement(req.body.readUtf8()).jsonObject["email"]!!.jsonPrimitive.content)
    }

    @Test fun `resend without SMTP is a 503 EMAIL_NOT_CONFIGURED`() = runBlocking {
        enqueue(503, """{"error":{"code":"EMAIL_NOT_CONFIGURED","message":"Email belum dikonfigurasi","details":null}}""")
        val e = repo().resendVerification("ibu@example.com").exceptionOrNull() as AppError.Api
        assertEquals("EMAIL_NOT_CONFIGURED", e.code)
    }

    @Test fun `login of an unverified account is a 403 EMAIL_NOT_VERIFIED without tokens`() = runBlocking {
        enqueue(403, """{"error":{"code":"EMAIL_NOT_VERIFIED","message":"Email belum diverifikasi","details":null}}""")
        val e = repo().login("ibu@example.com", "Rahasia#2026").exceptionOrNull() as AppError.Api
        assertEquals("EMAIL_NOT_VERIFIED", e.code)
        assertNull(tokens.current())
    }
}
