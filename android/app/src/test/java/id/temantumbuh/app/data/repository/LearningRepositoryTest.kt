package id.temantumbuh.app.data.repository

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.LearningApi
import id.temantumbuh.app.data.local.LearningCategoryEntity
import id.temantumbuh.app.data.local.LearningContentEntity
import id.temantumbuh.app.data.local.LearningDao
import id.temantumbuh.app.data.local.toEntity
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.Envelope
import id.temantumbuh.app.domain.model.LearningContent
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.SessionEventRequest
import id.temantumbuh.app.domain.model.StartSessionRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class LearningRepositoryTest {

    private class FakeDao : LearningDao {
        var cats = listOf<LearningCategoryEntity>()
        val contents = mutableMapOf<String, List<LearningContentEntity>>()
        override suspend fun categories() = cats
        override suspend fun replaceCategories(items: List<LearningCategoryEntity>) { cats = items }
        override suspend fun contents(categoryCode: String) = contents[categoryCode].orEmpty()
        override suspend fun replaceContents(categoryCode: String, items: List<LearningContentEntity>) { contents[categoryCode] = items }
    }

    private class FakeApi : LearningApi {
        var failure: Throwable? = null
        var remoteContents = listOf<LearningContent>()
        var remoteCategories = listOf<Category>()
        override suspend fun categories(): Envelope<List<Category>> { failure?.let { throw it }; return Envelope(remoteCategories) }
        override suspend fun contents(category: String): Envelope<List<LearningContent>> { failure?.let { throw it }; return Envelope(remoteContents) }
        override suspend fun startSession(body: StartSessionRequest): Envelope<LearningSession> = error("unused")
        override suspend fun sendEvent(id: String, body: SessionEventRequest): Response<Unit> = error("unused")
        override suspend fun completeSession(id: String): Envelope<LearningSession> = error("unused")
        override suspend fun sessions(page: Int, pageSize: Int): Envelope<List<LearningSession>> = error("unused")
        override suspend fun session(id: String): Envelope<LearningSession> = error("unused")
    }

    private fun content(id: String, order: Int, active: Boolean = true) =
        LearningContent(id = id, categoryCode = "NUMBER", display = id, sortOrder = order, isActive = active)

    @Test
    fun `online fetch filters, sorts and refreshes the cache`() = runTest {
        val api = FakeApi().apply { remoteContents = listOf(content("2", 2), content("1", 1), content("x", 0, active = false)) }
        val dao = FakeDao()
        val result = LearningRepository(api, dao).contents("NUMBER").getOrThrow()
        assertFalse(result.fromCache)
        assertEquals(listOf("1", "2"), result.data.map { it.id })
        assertEquals(listOf("1", "2"), dao.contents["NUMBER"]!!.map { it.id })
    }

    @Test
    fun `offline falls back to cached contents`() = runTest {
        val dao = FakeDao().apply { contents["NUMBER"] = listOf(content("1", 1).toEntity()) }
        val api = FakeApi().apply { failure = IOException("no network") }
        val result = LearningRepository(api, dao).contents("NUMBER").getOrThrow()
        assertTrue(result.fromCache)
        assertEquals(listOf("1"), result.data.map { it.id })
    }

    @Test
    fun `offline categories fall back to cache`() = runTest {
        val cat = Category(id = "c1", type = "LEARNING", code = "NUMBER", name = "Angka", slug = "angka", sortOrder = 1)
        val dao = FakeDao().apply { cats = listOf(cat.toEntity()) }
        val api = FakeApi().apply { failure = IOException("down") }
        val result = LearningRepository(api, dao).categories().getOrThrow()
        assertTrue(result.fromCache)
        assertEquals("Angka", result.data.single().name)
    }

    @Test
    fun `server 5xx falls back to cache`() = runTest {
        val dao = FakeDao().apply { contents["NUMBER"] = listOf(content("1", 1).toEntity()) }
        val api = FakeApi().apply { failure = AppError.Api(503, "HTTP_503", "down") }
        assertTrue(LearningRepository(api, dao).contents("NUMBER").getOrThrow().fromCache)
    }

    @Test
    fun `offline with empty cache returns Offline error`() = runTest {
        val api = FakeApi().apply { failure = IOException("no network") }
        val result = LearningRepository(api, FakeDao()).contents("NUMBER")
        assertTrue(result.exceptionOrNull() is AppError.Offline)
    }

    @Test
    fun `client 4xx does not fall back to cache`() = runTest {
        val dao = FakeDao().apply { contents["NUMBER"] = listOf(content("1", 1).toEntity()) }
        val api = FakeApi().apply { failure = AppError.Api(401, "UNAUTHORIZED", "x") }
        val result = LearningRepository(api, dao).contents("NUMBER")
        assertTrue(result.isFailure)
        assertEquals(401, (result.exceptionOrNull() as AppError.Api).httpStatus)
    }
}
