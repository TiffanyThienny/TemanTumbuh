package id.temantumbuh.app.data.api

import id.temantumbuh.app.data.repository.ChildProfileRepository
import id.temantumbuh.app.data.repository.toView
import id.temantumbuh.app.domain.model.ChildProfileRequest
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.StartSessionRequest
import id.temantumbuh.app.ui.account.isChildLimitReached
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * TT-030 child-profile contract (ADR 0018). `contract/me_children.json` is WRITTEN FROM THE CONTRACT given in the
 * task (B1 was in progress), not captured from a live backend: re-capture it once `/me/children` is deployed.
 */
class ChildProfileContractTest {
    private lateinit var server: MockWebServer
    private lateinit var api: ChildApi

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ChildApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun sample(name: String) =
        requireNotNull(javaClass.classLoader!!.getResource("contract/$name.json")) { "missing sample $name" }.readText(Charsets.UTF_8)

    private fun enqueue(body: String, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    @Test
    fun `GET me children decodes and maps to views oldest first`() = runBlocking {
        enqueue(sample("me_children"))
        val list = ChildProfileRepository(api).list().getOrThrow()
        val req = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("GET", req.method)
        assertEquals("/api/v1/me/children", req.path)
        assertEquals(listOf("Nara", "Bima"), list.map { it.profile.nickname })
        val nara = list[0]
        assertEquals(2021, nara.profile.birthYear)
        assertEquals(listOf("Mengenal huruf", "Angka"), nara.profile.learningNeeds)
        assertEquals(5, nara.estimatedAge)
        assertFalse(nara.ageNotice)
        // TT-033 (ADR 0018 amended): `locked` stays in the contract but is always false.
        assertFalse(nara.locked)
        assertFalse(list[1].locked)
        assertTrue(nara.profile.createdAtMillis < list[1].profile.createdAtMillis)
    }

    @Test
    fun `POST me children sends nickname birth year and needs and decodes the 201 body`() = runBlocking {
        val one = Json.parseToJsonElement(sample("me_children")).jsonObject["data"]!!.let { (it as kotlinx.serialization.json.JsonArray)[0] }
        enqueue("""{"data":$one}""", 201)
        val created = ChildProfileRepository(api).create("  Nara ", 2021, listOf("Angka")).getOrThrow()
        val req = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("POST", req.method)
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("Nara", body["nickname"]!!.jsonPrimitive.content)
        assertEquals("2021", body["birth_year"]!!.jsonPrimitive.content)
        assertEquals("[\"Angka\"]", body["learning_needs"].toString())
        assertEquals("Nara", created.profile.nickname)
    }

    @Test
    fun `402 CHILD_LIMIT_REACHED is recognised and its details are kept`() = runBlocking {
        enqueue(
            """{"error":{"code":"CHILD_LIMIT_REACHED","message":"Profil anak membutuhkan langganan Premium yang aktif","details":{"limit":0,"requires":"SUBSCRIPTION"}}}""",
            402,
        )
        val e = ChildProfileRepository(api).create("Bima", 2023, emptyList()).exceptionOrNull()
        assertTrue(isChildLimitReached(e))
        val err = e as AppError.Api
        assertEquals(402, err.httpStatus)
        assertEquals("SUBSCRIPTION", err.fieldErrors["requires"])
        assertEquals("0", err.fieldErrors["limit"])
    }

    @Test
    fun `PATCH and DELETE use the profile id`() = runBlocking {
        val one = Json.parseToJsonElement(sample("me_children")).jsonObject["data"]!!.let { (it as kotlinx.serialization.json.JsonArray)[1] }
        enqueue("""{"data":$one}""")
        val updated = ChildProfileRepository(api).update("abc", "Bima", 2023, emptyList()).getOrThrow()
        assertEquals("Bima", updated.profile.nickname)
        assertFalse(updated.locked)
        val patch = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("PATCH", patch.method)
        assertEquals("/api/v1/me/children/abc", patch.path)
        server.enqueue(MockResponse().setResponseCode(204))
        assertTrue(ChildProfileRepository(api).delete("abc").isSuccess)
        val del = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("DELETE", del.method)
        assertEquals("/api/v1/me/children/abc", del.path)
    }

    @Test
    fun `session request sends child_id only when set and the session decodes it`() {
        val withChild = AppJson.encodeToString(StartSessionRequest.serializer(), StartSessionRequest("NUMBER", "c1"))
        assertEquals("c1", Json.parseToJsonElement(withChild).jsonObject["child_id"]!!.jsonPrimitive.content)
        val without = AppJson.encodeToString(StartSessionRequest.serializer(), StartSessionRequest("NUMBER"))
        assertNull(Json.parseToJsonElement(without).jsonObject["child_id"])
        val s = AppJson.decodeFromString(LearningSession.serializer(), """{"id":"s1","started_at":"2026-12-01T02:00:00Z","child_id":"c1"}""")
        assertEquals("c1", s.childId)
        val none = AppJson.decodeFromString(LearningSession.serializer(), """{"id":"s2","started_at":"2026-12-01T02:00:00Z","child_id":null}""")
        assertNull(none.childId)
        // Request body of POST /me/children has exactly the contract fields.
        val body = Json.parseToJsonElement(AppJson.encodeToString(ChildProfileRequest.serializer(), ChildProfileRequest("A", 2022))).jsonObject
        assertEquals(setOf("nickname", "birth_year", "learning_needs"), body.keys)
        assertEquals(0L, AppJson.decodeFromString(id.temantumbuh.app.domain.model.ChildProfileDto.serializer(), """{"id":"x","nickname":"A","birth_year":2022}""").toView().profile.createdAtMillis)
    }
}
