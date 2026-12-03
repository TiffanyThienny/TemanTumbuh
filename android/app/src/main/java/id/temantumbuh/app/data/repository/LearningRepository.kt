package id.temantumbuh.app.data.repository

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.LearningApi
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.requireSuccess
import id.temantumbuh.app.data.local.LearningDao
import id.temantumbuh.app.data.local.toEntity
import id.temantumbuh.app.data.local.toModel
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.LearningContent
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.SessionEventRequest
import id.temantumbuh.app.domain.model.StartSessionRequest

/** Data plus whether it came from the offline cache (UI shows an offline banner when true). */
data class Cached<T>(val data: T, val fromCache: Boolean)

class LearningRepository(private val api: LearningApi, private val dao: LearningDao) {

    /** Network first, refresh Room; on offline/server error fall back to Room if it has data. */
    suspend fun categories(): Result<Cached<List<Category>>> =
        networkFirst(
            fetch = { api.categories().data.filter { it.isActive }.sortedBy { it.sortOrder } },
            save = { dao.replaceCategories(it.map(Category::toEntity)) },
            cached = { dao.categories().map { it.toModel() } },
        )

    suspend fun contents(categoryCode: String): Result<Cached<List<LearningContent>>> =
        networkFirst(
            fetch = { api.contents(categoryCode).data.filter { it.isActive }.sortedBy { it.sortOrder } },
            save = { dao.replaceContents(categoryCode, it.map(LearningContent::toEntity)) },
            cached = { dao.contents(categoryCode).map { it.toModel() } },
        )

    /** [childId] (ADR 0018) is validated by the server: owner only (404 otherwise; never locked since TT-033). */
    suspend fun startSession(categoryCode: String, childId: String? = null): Result<LearningSession> =
        apiCall { api.startSession(StartSessionRequest(categoryCode, childId)).data }

    suspend fun sendEvent(sessionId: String, type: String, contentId: String?, categoryCode: String?): Result<Unit> =
        apiCall { api.sendEvent(sessionId, SessionEventRequest(type, contentId, categoryCode)).requireSuccess() }

    suspend fun completeSession(sessionId: String): Result<LearningSession> =
        apiCall { api.completeSession(sessionId).data }

    suspend fun sessions(): Result<List<LearningSession>> = apiCall { api.sessions().data }

    /**
     * Every own session, newest first (TT-030 full history): reads pages of [pageSize] until a short page or
     * `meta.total`, at most [maxPages] pages. The server has no filter parameters; filtering is client-side.
     */
    suspend fun allSessions(pageSize: Int = 50, maxPages: Int = 5): Result<List<LearningSession>> = apiCall {
        val out = mutableListOf<LearningSession>()
        var page = 1
        while (page <= maxPages) {
            val env = api.sessions(page, pageSize)
            out += env.data
            val total = env.meta?.total
            if (env.data.size < pageSize || (total != null && total > 0 && out.size >= total)) break
            page++
        }
        out.distinctBy { it.id }
    }

    suspend fun session(id: String): Result<LearningSession> = apiCall { api.session(id).data }

    private suspend fun <T> networkFirst(
        fetch: suspend () -> List<T>,
        save: suspend (List<T>) -> Unit,
        cached: suspend () -> List<T>,
    ): Result<Cached<List<T>>> {
        val remote = apiCall { fetch() }
        remote.onSuccess { data ->
            runCatching { save(data) }
            return Result.success(Cached(data, fromCache = false))
        }
        val error = remote.exceptionOrNull() as AppError
        val canFallBack = error is AppError.Offline || (error is AppError.Api && error.httpStatus >= 500)
        if (canFallBack) {
            val local = runCatching { cached() }.getOrDefault(emptyList())
            if (local.isNotEmpty()) return Result.success(Cached(local, fromCache = true))
        }
        return Result.failure(error)
    }
}
