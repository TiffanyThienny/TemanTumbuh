package id.temantumbuh.app.data.repository

import id.temantumbuh.app.data.api.AppJson
import id.temantumbuh.app.data.api.CatalogApi
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/** TT-020: the documented `GET /materials` filters are sent with the exact names from docs/api/api.md. */
class CatalogRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repo: CatalogRepository

    private val emptyPage = """{"data":[],"meta":{"page":1,"page_size":20,"total":0}}"""

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
            .build()
        repo = CatalogRepository(retrofit.create(CatalogApi::class.java))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun enqueue() = server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(emptyPage))
    private fun taken(): RecordedRequest = server.takeRequest(1, TimeUnit.SECONDS)!!

    @Test
    fun `all documented filters are sent`() = runBlocking {
        enqueue()
        repo.materials(
            q = "angka", categoryId = "c1", sort = "popular", page = 2,
            teacherId = "t1", subscriptionEligible = true, minPrice = 10_000, maxPrice = 50_000,
        ).getOrThrow()
        val url = taken().requestUrl!!
        assertEquals("/api/v1/materials", url.encodedPath)
        assertEquals("angka", url.queryParameter("q"))
        assertEquals("c1", url.queryParameter("category_id"))
        assertEquals("popular", url.queryParameter("sort"))
        assertEquals("2", url.queryParameter("page"))
        assertEquals("20", url.queryParameter("page_size"))
        assertEquals("t1", url.queryParameter("teacher_id"))
        assertEquals("true", url.queryParameter("subscription_eligible"))
        assertEquals("10000", url.queryParameter("min_price"))
        assertEquals("50000", url.queryParameter("max_price"))
    }

    @Test
    fun `unset filters are not sent`() = runBlocking {
        enqueue()
        val page = repo.materials(q = " ", categoryId = null, sort = "newest", page = 1, minPrice = 0, maxPrice = null).getOrThrow()
        val url = taken().requestUrl!!
        for (name in listOf("q", "category_id", "teacher_id", "subscription_eligible", "min_price", "max_price", "featured")) {
            assertNull("$name must not be sent", url.queryParameter(name))
        }
        assertEquals("newest", url.queryParameter("sort"))
        assertTrue(page.items.isEmpty())
    }

    @Test
    fun `featured home call keeps working`() = runBlocking {
        enqueue()
        repo.materials(null, null, null, 1, featured = true).getOrThrow()
        assertEquals("true", taken().requestUrl!!.queryParameter("featured"))
    }
}
