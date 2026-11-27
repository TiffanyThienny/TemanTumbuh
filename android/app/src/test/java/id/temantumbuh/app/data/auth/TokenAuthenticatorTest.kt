package id.temantumbuh.app.data.auth

import id.temantumbuh.app.domain.model.Tokens
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class TokenAuthenticatorTest {

    private lateinit var server: MockWebServer
    private lateinit var store: InMemoryTokenStore
    private var expiredCalls = 0

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        store = InMemoryTokenStore(Tokens(accessToken = "old-access", refreshToken = "old-refresh"))
        expiredCalls = 0
    }

    @After
    fun tearDown() = server.shutdown()

    private fun client(): OkHttpClient {
        val refreshClient = OkHttpClient()
        val refresher = HttpTokenRefresher(refreshClient, server.url("/api/v1").toString())
        return OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(store))
            .authenticator(TokenAuthenticator(store, refresher) { expiredCalls++ })
            .build()
    }

    private fun get() = client().newCall(Request.Builder().url(server.url("/api/v1/me")).build()).execute()

    private val refreshBody = """{"data":{"tokens":{"access_token":"new-access","refresh_token":"new-refresh","token_type":"Bearer","expires_in":900}}}"""

    @Test
    fun `401 triggers one refresh then retries with new token`() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(200).setBody(refreshBody))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{}}"""))

        get().use { assertEquals(200, it.code) }

        val first = server.takeRequest(1, TimeUnit.SECONDS)!!
        val refresh = server.takeRequest(1, TimeUnit.SECONDS)!!
        val retry = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("Bearer old-access", first.getHeader("Authorization"))
        assertEquals("/api/v1/auth/refresh", refresh.path)
        assertNull(refresh.getHeader("Authorization"))
        assertEquals(true, refresh.body.readUtf8().contains("old-refresh"))
        assertEquals("Bearer new-access", retry.getHeader("Authorization"))
        assertEquals(3, server.requestCount)
        assertEquals("new-access", store.current()?.accessToken)
        assertEquals("new-refresh", store.current()?.refreshToken)
        assertEquals(0, expiredCalls)
    }

    @Test
    fun `rejected refresh clears session, calls logout once, no loop`() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"code":"INVALID_REFRESH_TOKEN","message":"x"}}"""))

        get().use { assertEquals(401, it.code) }

        assertEquals(2, server.requestCount)
        assertNull(store.current())
        assertEquals(1, expiredCalls)
    }

    @Test
    fun `still 401 after refresh does not refresh again`() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(200).setBody(refreshBody))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(200).setBody(refreshBody)) // must never be consumed

        get().use { assertEquals(401, it.code) }

        assertEquals(3, server.requestCount)
        assertEquals(0, expiredCalls)
    }

    @Test
    fun `refresh server error keeps session and fails request`() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(503))

        get().use { assertEquals(401, it.code) }

        assertEquals(2, server.requestCount)
        assertEquals("old-access", store.current()?.accessToken)
        assertEquals(0, expiredCalls)
    }
}
