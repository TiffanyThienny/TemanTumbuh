package id.temantumbuh.app.data.api

import id.temantumbuh.app.data.repository.ConsultationSessionRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * TT-031 contract: consultation session and message JSON (contract/derived/consultation_*, built field-for-field
 * from the Go DTOs in consultation_sessions.go and docs/api/api.md) decoded through the production Retrofit stack
 * and [ConsultationSessionRepository]; request paths and bodies checked.
 */
class ConsultationSessionContractTest {
    private lateinit var server: MockWebServer
    private lateinit var repo: ConsultationSessionRepository

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
            .build()
        repo = ConsultationSessionRepository(retrofit.create(ConsultationSessionApi::class.java))
    }

    @After fun tearDown() = server.shutdown()

    private fun sample(name: String) =
        requireNotNull(javaClass.classLoader!!.getResource("contract/$name.json")) { "missing $name" }.readText(Charsets.UTF_8)

    private fun enqueue(name: String, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(sample(name)))

    private fun taken(): RecordedRequest = server.takeRequest(1, TimeUnit.SECONDS)!!

    @Test fun `start returns created for 201 and joined for 200`() = runBlocking {
        enqueue("derived/consultation_session_active", 201)
        enqueue("derived/consultation_session_active", 200)
        val created = repo.start("b1").getOrThrow()
        assertTrue(created.created)
        assertEquals("ACTIVE", created.session.status)
        assertTrue(created.session.isActive)
        assertNull(created.session.endReason)
        assertNull(created.session.teacherJoinedAt)
        assertEquals("2026-12-01T04:00:00Z", created.session.closesAt)
        val r = taken()
        assertEquals("POST", r.method)
        assertEquals("/api/v1/bookings/b1/sessions", r.path)
        assertFalse(repo.start("b1").getOrThrow().created)
    }

    @Test fun `start conflicts map to their codes`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(409).setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"SESSION_WINDOW_CLOSED","message":"x","details":null}}"""),
        )
        val e = repo.start("b1").exceptionOrNull() as AppError.Api
        assertEquals(409, e.httpStatus)
        assertEquals("SESSION_WINDOW_CLOSED", e.code)
    }

    @Test fun `history list decodes newest first with active and ended sessions`() = runBlocking {
        enqueue("derived/consultation_sessions")
        val list = repo.sessions("b1").getOrThrow()
        assertEquals(listOf("ACTIVE", "ENDED"), list.map { it.status })
        assertEquals("HEARTBEAT_TIMEOUT", list[1].endReason)
        assertEquals("TEACHER", list[0].startedBy)
        assertEquals("/api/v1/bookings/b1/sessions", taken().path)
    }

    @Test fun `messages use the seq cursor and decode int64 seq`() = runBlocking {
        enqueue("derived/consultation_messages")
        val list = repo.messages("s1", afterSeq = 40).getOrThrow()
        assertEquals(listOf(41L, 57L), list.map { it.seq })
        assertEquals("TEACHER", list[1].senderRole)
        assertEquals("/api/v1/consultation-sessions/s1/messages?after_seq=40&limit=100", taken().path)
    }

    @Test fun `send posts the body and decodes the created message`() = runBlocking {
        enqueue("derived/consultation_message_created", 201)
        val m = repo.send("s1", "Terima kasih").getOrThrow()
        assertEquals(58L, m.seq)
        val r = taken()
        assertEquals("/api/v1/consultation-sessions/s1/messages", r.path)
        val body = Json.parseToJsonElement(r.body.readUtf8()).jsonObject
        assertEquals(setOf("body"), body.keys)
        assertEquals("Terima kasih", body.getValue("body").jsonPrimitive.content)
    }

    @Test fun `end sends LEFT_APP and decodes the ended session`() = runBlocking {
        enqueue("derived/consultation_session_ended")
        val s = repo.end("s1", "LEFT_APP").getOrThrow()
        assertEquals("ENDED", s.status)
        assertEquals("LEFT_APP", s.endReason)
        val r = taken()
        assertEquals("/api/v1/consultation-sessions/s1/end", r.path)
        assertEquals("""{"reason":"LEFT_APP"}""", r.body.readUtf8())
    }

    @Test fun `heartbeat on an ended session is 409 SESSION_ENDED`() = runBlocking {
        enqueue("derived/error_409_session_ended", 409)
        val e = repo.heartbeat("s1").exceptionOrNull() as AppError.Api
        assertEquals("SESSION_ENDED", e.code)
        assertEquals("/api/v1/consultation-sessions/s1/heartbeat", taken().path)
    }

    @Test fun `booking fixtures no longer carry meeting_url`() {
        listOf("booking_cancel", "booking_create", "booking_get", "my_bookings", "derived/booking_reviewed").forEach {
            assertFalse("$it still has meeting_url", sample(it).contains("meeting_url"))
        }
    }
}
